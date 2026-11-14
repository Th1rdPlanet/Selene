@extends('layouts.app')

@section('title', trans('selene::messages.link_title'))

@section('content')
<div class="row justify-content-center">
    <div class="col-md-6">
        <h1>{{ trans('selene::messages.link_title') }}</h1>

        @if($link)
            <p>{{ trans('selene::messages.linked_as', ['name' => $link->mc_name]) }}</p>
            <form method="POST" action="{{ route('selene.unlink') }}">
                @csrf
                <button type="submit" class="btn btn-danger">{{ trans('selene::messages.unlink') }}</button>
            </form>
        @else
            <p class="text-muted">{{ trans('selene::messages.link_hint') }}</p>
            <form method="POST" action="{{ route('selene.link.submit') }}">
                @csrf

                <div class="mb-3">
                    <label class="form-label" for="mc_name">{{ trans('selene::messages.mc_name') }}</label>
                    <input type="text" class="form-control @error('mc_name') is-invalid @enderror"
                           id="mc_name" name="mc_name" value="{{ old('mc_name') }}" required>
                    @error('mc_name')<span class="invalid-feedback">{{ $message }}</span>@enderror
                </div>

                <div class="mb-3">
                    <label class="form-label" for="mc_password">{{ trans('selene::messages.mc_password') }}</label>
                    <input type="password" class="form-control" id="mc_password" name="mc_password" required>
                </div>

                <div class="mb-3">
                    <label class="form-label" for="code">{{ trans('selene::messages.code_optional') }}</label>
                    <input type="text" class="form-control @error('code') is-invalid @enderror"
                           id="code" name="code" autocomplete="one-time-code">
                    @error('code')<span class="invalid-feedback">{{ $message }}</span>@enderror
                </div>

                <button type="submit" class="btn btn-primary">{{ trans('selene::messages.link_submit') }}</button>
            </form>
        @endif
    </div>
</div>
@endsection
