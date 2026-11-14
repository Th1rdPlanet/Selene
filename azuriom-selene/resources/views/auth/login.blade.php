@extends('layouts.app')

@section('title', trans('selene::messages.login_title'))

@section('content')
<div class="row justify-content-center">
    <div class="col-md-6">
        <h1>{{ trans('selene::messages.login_title') }}</h1>
        <p class="text-muted">{{ trans('selene::messages.login_hint') }}</p>

        <form method="POST" action="{{ route('selene.login.submit') }}">
            @csrf

            <div class="mb-3">
                <label class="form-label" for="mc_name">{{ trans('selene::messages.mc_name') }}</label>
                <input type="text" class="form-control @error('mc_name') is-invalid @enderror"
                       id="mc_name" name="mc_name" value="{{ old('mc_name') }}" required autofocus>
                @error('mc_name')<span class="invalid-feedback">{{ $message }}</span>@enderror
            </div>

            <div class="mb-3">
                <label class="form-label" for="mc_password">{{ trans('selene::messages.mc_password') }}</label>
                <input type="password" class="form-control @error('mc_password') is-invalid @enderror"
                       id="mc_password" name="mc_password" required>
                @error('mc_password')<span class="invalid-feedback">{{ $message }}</span>@enderror
            </div>

            <div class="mb-3 form-check">
                <input type="checkbox" class="form-check-input" id="remember" name="remember">
                <label class="form-check-label" for="remember">{{ trans('Remember me') }}</label>
            </div>

            <button type="submit" class="btn btn-primary">{{ trans('selene::messages.login_submit') }}</button>
        </form>
    </div>
</div>
@endsection
