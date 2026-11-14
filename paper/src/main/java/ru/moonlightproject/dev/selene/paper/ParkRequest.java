package ru.moonlightproject.dev.selene.paper;

import java.util.Arrays;

/**
 * Proxy notice that an already authenticated player was parked on the auth server because the
 * gameplay server is unavailable. The proxy drops client messages on this channel, so only
 * Velocity can send it, and the auth server shows no login flow to a parked player.
 */
final class ParkRequest {
    static final byte[] MAGIC = {'S', 'P', 'A', 'R', 'K'};

    private ParkRequest() { }

    static boolean matches(byte[] payload) {
        return payload != null && Arrays.equals(payload, MAGIC);
    }
}
