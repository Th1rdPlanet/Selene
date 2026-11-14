<?php

namespace Azuriom\Plugin\Selene\Selene;

use Azuriom\Models\User;
use Azuriom\Plugin\Selene\Models\SeleneLink;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Str;

/**
 * Maps Selene game accounts to Azuriom users and keeps passwords in sync.
 * mc_name in selene_links is stored lowercase, matching selene_accounts.name.
 */
class Provisioner
{
    public const NAME_PATTERN = '/^[A-Za-z0-9_]{3,16}$/';

    public function __construct(private readonly SeleneRepository $selene)
    {
    }

    /** Resolve an authenticated game account to a site user (link → same-name → create). */
    public function provision(string $mcName): User
    {
        $canonical = strtolower($mcName);

        $link = SeleneLink::where('mc_name', $canonical)->first();
        if ($link !== null) {
            return $link->user;
        }

        $user = User::whereRaw('LOWER(name) = ?', [$canonical])->first();
        if ($user !== null) {
            // Existing site account with the same name: link on proof of the
            // game password — the caller already verified it.
            SeleneLink::create(['user_id' => $user->id, 'mc_name' => $canonical]);

            return $user;
        }

        $user = new User;
        $user->name = $mcName;
        $user->email = null;
        $user->password = Hash::make(Str::random(32));
        $user->role_id = 1;
        $user->game_id = null;
        $user->save();

        SeleneLink::create(['user_id' => $user->id, 'mc_name' => $canonical]);

        return $user;
    }

    /**
     * Site-side registration: when the site name is a valid MC name and no
     * game account exists yet, create it so the same credentials work in-game.
     * An existing game account is NEVER linked here — that would let anyone
     * claim a player's account by registering their nick on the site; such
     * links require proof of the game password via the link page.
     */
    public function provisionFromRegistration(User $user, string $plainPassword): void
    {
        if ($plainPassword === '' || ! preg_match(self::NAME_PATTERN, $user->name)) {
            return;
        }

        $canonical = strtolower($user->name);
        if ($this->selene->account($canonical) !== null || SeleneLink::where('mc_name', $canonical)->exists()) {
            return;
        }

        if ($this->selene->insertPasswordIfAbsent($canonical, $this->argon2($plainPassword))) {
            SeleneLink::create(['user_id' => $user->id, 'mc_name' => $canonical]);
        }
    }

    /** Resync the game password for a linked user after a site-side change. */
    public function syncPassword(User $user, string $plainPassword): void
    {
        if ($plainPassword === '') {
            return;
        }

        $link = SeleneLink::where('user_id', $user->id)->first();
        if ($link !== null) {
            $this->selene->updatePassword($link->mc_name, $this->argon2($plainPassword));
        }
    }

    public function linkFor(User $user): ?SeleneLink
    {
        return SeleneLink::where('user_id', $user->id)->first();
    }

    public function argon2(string $plainPassword): string
    {
        return password_hash($plainPassword, PASSWORD_ARGON2ID, config('selene.argon2'));
    }
}
