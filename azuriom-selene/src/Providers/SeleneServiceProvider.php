<?php

namespace Azuriom\Plugin\Selene\Providers;

use Azuriom\Extensions\Plugin\BasePluginServiceProvider;
use Azuriom\Plugin\Selene\Middleware\SyncSelenePassword;
use Azuriom\Plugin\Selene\Selene\Provisioner;
use Illuminate\Auth\Events\PasswordReset;
use Illuminate\Auth\Events\Registered;
use Illuminate\Contracts\Events\Dispatcher;
use Illuminate\Contracts\Http\Kernel as HttpKernel;
use Illuminate\Support\Facades\Log;
use Throwable;

class SeleneServiceProvider extends BasePluginServiceProvider
{
    public function register(): void
    {
        $this->mergeConfigFrom($this->pluginPath('config/selene.php'), 'selene');
    }

    public function boot(): void
    {
        $this->loadMigrations();
        $this->loadViews();
        $this->loadTranslations();

        // Site registration → create the matching game account + link.
        $this->app->make(Dispatcher::class)->listen(Registered::class, function (Registered $event) {
            try {
                app(Provisioner::class)->provisionFromRegistration($event->user, (string) request('password', ''));
            } catch (Throwable $e) {
                Log::warning('selene: registration sync failed for '.$event->user->name, ['error' => $e->getMessage()]);
            }
        });

        // Forgot-password reset → resync the game password for linked users.
        $this->app->make(Dispatcher::class)->listen(PasswordReset::class, function (PasswordReset $event) {
            try {
                app(Provisioner::class)->syncPassword($event->user, (string) request('password', ''));
            } catch (Throwable $e) {
                Log::warning('selene: password reset sync failed for '.$event->user->name, ['error' => $e->getMessage()]);
            }
        });

        // Profile password change → resync the game password for linked users.
        $this->app->make(HttpKernel::class)->pushMiddleware(SyncSelenePassword::class);
    }
}
