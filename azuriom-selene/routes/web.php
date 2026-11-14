<?php

use Azuriom\Plugin\Selene\Controllers\GameLoginController;
use Azuriom\Plugin\Selene\Controllers\LinkController;
use Illuminate\Support\Facades\Route;

Route::middleware('guest')->group(function () {
    Route::get('/login', [GameLoginController::class, 'showForm'])->name('login');
    Route::post('/login', [GameLoginController::class, 'login'])->name('login.submit')->middleware('throttle:10,1');
    Route::get('/login/totp', [GameLoginController::class, 'showTotpForm'])->name('login.totp');
    Route::post('/login/totp', [GameLoginController::class, 'verifyTotp'])->name('login.totp.verify')->middleware('throttle:10,1');
});

Route::middleware('auth')->group(function () {
    Route::get('/link', [LinkController::class, 'showForm'])->name('link');
    Route::post('/link', [LinkController::class, 'link'])->name('link.submit');
    Route::post('/unlink', [LinkController::class, 'unlink'])->name('unlink');
});
