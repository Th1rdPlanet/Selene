<?php

namespace Azuriom\Plugin\Selene\Controllers;

use Azuriom\Http\Controllers\Controller;
use Azuriom\Plugin\Selene\Models\SeleneLink;
use Azuriom\Plugin\Selene\Selene\Provisioner;
use Azuriom\Plugin\Selene\Selene\SeleneRepository;
use Azuriom\Plugin\Selene\Selene\TotpService;
use Illuminate\Http\Request;
use Illuminate\Validation\ValidationException;

class LinkController extends Controller
{
    public function __construct(
        private readonly SeleneRepository $selene,
        private readonly TotpService $totp,
        private readonly Provisioner $provisioner,
    ) {
    }

    public function showForm(Request $request)
    {
        return view('selene::auth.link', [
            'link' => $this->provisioner->linkFor($request->user()),
        ]);
    }

    /**
     * Link the current site account to a game account, proven by the game
     * password (+ TOTP code or recovery code when enabled).
     */
    public function link(Request $request)
    {
        $user = $request->user();
        abort_if($this->provisioner->linkFor($user) !== null, 403);

        $request->validate([
            'mc_name' => ['required', 'string', 'max:16'],
            'mc_password' => ['required', 'string'],
            'code' => ['nullable', 'string', 'max:32'],
        ]);

        $mcName = $request->input('mc_name');
        $account = $this->selene->account($mcName);

        if ($account === null || ! password_verify($request->input('mc_password'), $account['password_hash'])) {
            throw ValidationException::withMessages([
                'mc_name' => trans('selene::messages.invalid_credentials'),
            ]);
        }

        if (SeleneLink::where('mc_name', strtolower($mcName))->exists()) {
            throw ValidationException::withMessages([
                'mc_name' => trans('selene::messages.already_linked'),
            ]);
        }

        $totp = $this->selene->totp($mcName);
        if ($totp !== null) {
            $code = trim((string) $request->input('code', ''));
            $ok = false;

            if (preg_match('/^\d{6}$/', $code)) {
                $secret = $this->totp->unseal($totp['nonce'], $totp['ciphertext']);
                $step = $this->totp->verifyCode($secret, $code, (int) $totp['last_step']);
                $ok = $step >= 0 && $this->selene->acceptTotpStep($mcName, $step);
            } elseif ($code !== '') {
                $ok = $this->selene->consumeRecovery($mcName, $this->totp->recoveryHash($code));
            }

            if (! $ok) {
                throw ValidationException::withMessages(['code' => trans('selene::messages.invalid_totp')]);
            }
        }

        SeleneLink::create(['user_id' => $user->id, 'mc_name' => strtolower($mcName)]);

        return redirect()->route('selene.link')->with('success', trans('selene::messages.link_done'));
    }

    public function unlink(Request $request)
    {
        SeleneLink::where('user_id', $request->user()->id)->delete();

        return redirect()->route('selene.link')->with('success', trans('selene::messages.unlink_done'));
    }
}
