#!/bin/sh
set -eu

cd /home/container

if [ -z "${STARTUP:-}" ]; then
    echo "Pterodactyl STARTUP is required" >&2
    exit 64
fi

printf 'container@pterodactyl~ %s\n' "$STARTUP"
exec /bin/sh -c "$STARTUP"
