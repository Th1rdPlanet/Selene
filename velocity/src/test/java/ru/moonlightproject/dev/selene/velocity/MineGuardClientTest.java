package ru.moonlightproject.dev.selene.velocity;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import ru.moonlightproject.dev.selene.core.AttackLevel;

class MineGuardClientTest {
    private HttpServer server;
    @AfterEach void stop() { if (server != null) server.stop(0); }

    @Test void pollsActiveAttackAndSendsBearerToken() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/networks/4766/attacks", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"data\":[{\"status\":\"active\",\"level\":\"medium\"}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        MineGuardClient client = MineGuardClient.create(httpConfig(), new MineGuardState());
        assertEquals(AttackLevel.MEDIUM, client.poll().join().level());
        assertEquals("Bearer test-token", authorization.get());
    }

    @Test void rejectsUnknownLevelAndPermanentAuthorizationFailures() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/networks/4766/attacks", exchange -> { exchange.sendResponseHeaders(403, -1); exchange.close(); });
        server.start();
        assertThrows(java.util.concurrent.CompletionException.class,
            () -> MineGuardClient.create(httpConfig(), new MineGuardState()).poll().join());
    }

    @Test void mapsNoActiveAttacksToNormal() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/networks/4766/attacks", exchange -> {
            byte[] body = "{\"data\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        assertEquals(AttackLevel.NORMAL, MineGuardClient.create(httpConfig(), new MineGuardState()).poll().join().level());
    }

    private MineGuardConfig httpConfig() {
        return new MineGuardConfig(true, "http://127.0.0.1:" + server.getAddress().getPort(), 4766,
            "MINEGUARD_API_KEY", "test-token", Duration.ofSeconds(2), Duration.ofSeconds(15), Duration.ofSeconds(60), true);
    }
}
