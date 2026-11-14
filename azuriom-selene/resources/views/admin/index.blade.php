@extends('admin.layouts.admin')

@section('title', 'Selene Bridge')

@section('content')
<div class="card shadow mb-4">
    <div class="card-body">
        <h2 class="card-title">Selene Bridge</h2>

        <p>Database: {{ $connected ? 'connected' : 'UNREACHABLE — check SELENE_DB_* env vars' }}</p>
        <p>TOTP key: {{ $keyConfigured ? 'configured' : 'MISSING — set SELENE_TOTP_MASTER_KEY' }}</p>
        @if($stats)
            <p>Linked accounts: {{ $stats['links'] }}</p>
        @endif

        <h3>Configuration</h3>
        <pre>SELENE_DB_HOST=172.18.0.1
SELENE_DB_PORT=3306
SELENE_DB_NAME=s1_selene
SELENE_DB_USER=&lt;least-privilege user&gt;
SELENE_DB_PASSWORD=&lt;password&gt;
SELENE_TOTP_MASTER_KEY=&lt;base64, same as backend&gt;</pre>
    </div>
</div>
@endsection
