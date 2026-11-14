<?php

namespace Azuriom\Plugin\Selene\Middleware;

use Azuriom\Plugin\Selene\Selene\Provisioner;
use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Log;
use Symfony\Component\HttpFoundation\Response;
use Throwable;

/**
 * After a successful profile password change, mirrors the new password into
 * the linked Selene account. Runs after the response so a failed validation
 * never touches the game account.
 */
class SyncSelenePassword
{
    public function handle(Request $request, Closure $next): Response
    {
        $response = $next($request);

        try {
            if ($request->isMethod('POST') && $request->routeIs('profile.password')
                && ! $request->session()->has('errors')) {
                app(Provisioner::class)->syncPassword($request->user(), (string) $request->input('password', ''));
            }
        } catch (Throwable $e) {
            Log::warning('selene: profile password sync failed', ['error' => $e->getMessage()]);
        }

        return $response;
    }
}
