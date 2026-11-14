<?php

namespace Azuriom\Plugin\Selene\Controllers;

use Azuriom\Http\Controllers\Controller;
use Azuriom\Plugin\Selene\Selene\Provisioner;
use Azuriom\Plugin\Selene\Selene\SeleneRepository;
use Azuriom\Plugin\Selene\Selene\TotpService;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Auth;
use Illuminate\Validation\ValidationException;
use Throwable;

class GameLoginController extends Controller
{
    public function __construct(
        private readonly SeleneRepository $selene,
        private readonly TotpService $totp,
        private readonly Provisioner $provisioner,
    ) {
    }

    public function showForm(Request $request)
    {
        if ($request->user()) {
            return redirect()->route('home');
        }

        return view('selene::auth.login');
    }

    /**
     * Verify game credentials → if the account has Selene TOTP, stash the
     * pending login and ask for the code; otherwise provision + sign in.
     */
    public function login(Request $request)
    {
        $request->validate([
            'mc_name' => ['required', 'string', 'max:16'],
            'mc_password' => ['required', 'string'],
        ]);

        $account = $this->selene->account($request->input('mc_name'));
        $password = $request->input('mc_password');

        if ($account === null || $account['password_hash'] === ''
            || ! $this->selene->hashIsArgon2($account['password_hash'])
            || ! password_verify($password, $account['password_hash'])) {
            throw ValidationException::withMessages([
                'mc_name' => trans('selene::messages.invalid_credentials'),
            ]);
        }

        if ($this->selene->totp($request->input('mc_name')) !== null) {
            $request->session()->put('selene.pending', [
                'mc_name' => $request->input('mc_name'),
                'remember' => $request->boolean('remember'),
            ]);

            return redirect()->route('selene.login.totp');
        }

        return $this->signIn($request, $request->input('mc_name'), $request->boolean('remember'));
    }

    public function showTotpForm(Request $request)
    {
        if (! $request->session()->has('selene.pending')) {
            return redirect()->route('selene.login');
        }

        return view('selene::auth.totp');
    }

    public function verifyTotp(Request $request)
    {
        $pending = $request->session()->pull('selene.pending');
        if ($pending === null) {
            return redirect()->route('selene.login');
        }

        $request->validate(['code' => ['required', 'string', 'max:32']]);
        $code = trim($request->input('code'));
        $totp = $this->selene->totp($pending['mc_name']);

        if ($totp === null || (int) $totp['encryption_version'] !== 1) {
            return redirect()->route('selene.login');
        }

        try {
            if (preg_match('/^\d{6}$/', $code)) {
                $secret = $this->totp->unseal($totp['nonce'], $totp['ciphertext']);
                $step = $this->totp->verifyCode($secret, $code, (int) $totp['last_step']);

                if ($step < 0 || ! $this->selene->acceptTotpStep($pending['mc_name'], $step)) {
                    throw ValidationException::withMessages(['code' => trans('selene::messages.invalid_totp')]);
                }
            } elseif (! $this->selene->consumeRecovery($pending['mc_name'], $this->totp->recoveryHash($code))) {
                throw ValidationException::withMessages(['code' => trans('selene::messages.invalid_recovery')]);
            }
        } catch (ValidationException $e) {
            // Put the pending login back so the user can retry the code.
            $request->session()->put('selene.pending', $pending);
            throw $e;
        } catch (Throwable $e) {
            report($e);

            return redirect()->route('selene.login');
        }

        return $this->signIn($request, $pending['mc_name'], $pending['remember']);
    }

    private function signIn(Request $request, string $mcName, bool $remember)
    {
        $user = $this->provisioner->provision($mcName);

        Auth::login($user, $remember);
        $request->session()->regenerate();

        return redirect()->intended(route('profile.index'));
    }
}
