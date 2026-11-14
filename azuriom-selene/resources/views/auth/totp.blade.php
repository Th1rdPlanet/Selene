@extends('layouts.app')

@section('title', trans('selene::messages.totp_title'))

@section('content')
<div class="row justify-content-center">
    <div class="col-md-6">
        <h1>{{ trans('selene::messages.totp_title') }}</h1>
        <p class="text-muted">{{ trans('selene::messages.totp_hint') }}</p>

        <form method="POST" action="{{ route('selene.login.totp.verify') }}">
            @csrf

            <div class="mb-3">
                <label class="form-label" for="code">{{ trans('selene::messages.code') }}</label>
                <input type="text" class="form-control @error('code') is-invalid @enderror"
                       id="code" name="code" autocomplete="one-time-code" required autofocus>
                @error('code')<span class="invalid-feedback">{{ $message }}</span>@enderror
            </div>

            <button type="submit" class="btn btn-primary">{{ trans('selene::messages.totp_submit') }}</button>
        </form>
    </div>
</div>
@endsection
