<?php

return [
    // Read-only access to the Selene backend database (MariaDB on the
    // pterodactyl node). A dedicated least-privilege user is expected.
    'db' => [
        'host' => env('SELENE_DB_HOST', '172.18.0.1'),
        'port' => env('SELENE_DB_PORT', 3306),
        'name' => env('SELENE_DB_NAME', 's1_selene'),
        'user' => env('SELENE_DB_USER', 'azuriom_selene'),
        'password' => env('SELENE_DB_PASSWORD', ''),
    ],

    // Base64 32 bytes — must equal SELENE_TOTP_MASTER_KEY of the backend.
    'totp_key' => env('SELENE_TOTP_MASTER_KEY', ''),

    // TOTP parameters — keep in sync with backend/config.toml [totp].
    'totp' => [
        'period' => env('SELENE_TOTP_PERIOD', 30),
        'window' => env('SELENE_TOTP_WINDOW', 1),
    ],

    // Argon2id parameters — keep in sync with backend policy.password_lanes.
    'argon2' => [
        'memory_cost' => 19456,
        'time_cost' => 2,
        'threads' => 4,
    ],
];
