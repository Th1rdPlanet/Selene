package ru.moonlightproject.dev.selene.api;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * Public Velocity API of Selene. Maintenance has intentionally no command or HTTP entry point.
 * Account methods call the backend over the authenticated RPC channel and complete off the
 * caller thread.
 */
public interface SeleneApi {
    /** Current network-wide maintenance state. */
    MaintenanceState maintenance();

    /** Enables or disables maintenance on every node. */
    CompletionStage<MaintenanceState> setMaintenance(boolean enabled, String reason, String actor);

    /** Whether the player finished Selene authentication on this connection. Fast. */
    boolean isAuthenticated(Player player);

    /** Looks up an account; empty when the name is not registered. */
    CompletionStage<Optional<AccountView>> account(String name);

    /** Forces a new password on the next login. Completes with false if the account is unknown. */
    CompletionStage<Boolean> resetPassword(String name);

    /** Removes TOTP from the account. Completes with false if the account is unknown. */
    CompletionStage<Boolean> resetTotp(String name);

    /** Deletes the account. Completes with false if the account is unknown. */
    CompletionStage<Boolean> deleteAccount(String name);

    /**
     * Parks an authenticated player on the auth server while {@code targetServer} is unavailable.
     * Selene then lets the player onto the auth server without a second login. Returns false
     * when the player is not authenticated or the target is the auth server itself.
     */
    boolean park(Player player, String targetServer);

    /** The server a parked player waits for; empty when the player is not parked. */
    Optional<String> parkedTarget(Player player);

    /** Clears the parked state, for example when the reconnect gives up. */
    void unpark(Player player);

    /** Name of the auth server from the Selene configuration, empty while Selene is not running. */
    Optional<String> authServer();

    /** Every name admitted during maintenance: the proxy list plus each node's Paper whitelist. */
    java.util.Set<String> maintenanceWhitelist();

    /** Names added on the proxy; these are the only ones {@link #setWhitelisted} can change. */
    java.util.Set<String> proxyWhitelist();

    /** Adds or removes a name on the proxy maintenance whitelist; persisted by Selene. */
    boolean setWhitelisted(String name, boolean whitelisted);

    /** Whether maintenance admits only the account's current trusted IP. */
    boolean requireTrustedIp();

    /**
     * Turns the maintenance trusted-IP requirement on or off, saves it to maintenance.yml and pushes
     * the new policy to every node. Returns false when Selene is not running or the file cannot be saved.
     */
    boolean setRequireTrustedIp(boolean required);

    /** Finds the active Selene plugin instance without retaining global state across reloads. */
    static Optional<SeleneApi> find(ProxyServer proxy) {
        return proxy.getPluginManager().getPlugin("selene")
            .flatMap(container -> container.getInstance())
            .filter(SeleneApi.class::isInstance)
            .map(SeleneApi.class::cast);
    }
}
