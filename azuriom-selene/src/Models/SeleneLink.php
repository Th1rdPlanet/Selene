<?php

namespace Azuriom\Plugin\Selene\Models;

use Azuriom\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class SeleneLink extends Model
{
    protected $fillable = ['user_id', 'mc_name'];

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }
}
