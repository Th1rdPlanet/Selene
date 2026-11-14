<?php

namespace Azuriom\Plugin\Selene\Controllers\Admin;

use Azuriom\Http\Controllers\Controller;
use Azuriom\Plugin\Selene\Models\SeleneLink;
use Azuriom\Plugin\Selene\Selene\SeleneRepository;
use Throwable;

class SettingsController extends Controller
{
    public function index(SeleneRepository $selene)
    {
        $stats = null;
        if ($selene->ping()) {
            try {
                $stats = [
                    'links' => SeleneLink::count(),
                ];
            } catch (Throwable) {
                $stats = ['links' => '?'];
            }
        }

        return view('selene::admin.index', [
            'connected' => $selene->ping(),
            'keyConfigured' => strlen((string) config('selene.totp_key')) > 0,
            'stats' => $stats,
        ]);
    }
}
