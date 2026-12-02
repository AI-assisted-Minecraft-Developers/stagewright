package net.magicterra.stagewright.jupiter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StageWrightRpcTokenTest {

    private static final long CONNECT_MS = 5_000;

    @TempDir
    Path dir;

    /** Each handshake's Authorization header, null where it sent none. */
    private final List<String> authorizations = new ArrayList<>();

    private HttpServer server;

    /** Stands for a WorldDriver that refuses every upgrade, as one does a wrong token: only the handshake is seen. */
    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/rpc", exchange -> {
            synchronized (authorizations) {
                authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            }
            exchange.getResponseHeaders().add("WWW-Authenticate", "Bearer");
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        server.start();
        Files.writeString(
                dir.resolve(StageWrightRpc.PORT_FILE), server.getAddress().getPort() + "\n");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void theTokenBesideThePortFileGoesOnTheHandshake() throws IOException {
        Files.writeString(dir.resolve(StageWrightRpc.TOKEN_FILE), "s3cret\n");
        StageWrightTransportException refused =
                assertThrows(StageWrightTransportException.class, () -> StageWrightRpc.connectTo(dir, CONNECT_MS));
        assertEquals(List.of("Bearer s3cret"), authorizations);
        assertTrue(StageWrightRpc.refusedUnauthorized(refused), "a 401 reads as a refused token");
        assertFalse(
                StageWrightRpc.refusedUnauthorized(new StageWrightTransportException("<connect>", "timed out")),
                "a handshake that timed out is not a refusal");
    }

    @Test
    void aWorldDriverThatWroteNoTokenIsAskedWithoutOne() {
        assertThrows(StageWrightTransportException.class, () -> StageWrightRpc.connectTo(dir, CONNECT_MS));
        assertEquals(1, authorizations.size());
        assertNull(authorizations.get(0));
    }

    @Test
    void anEmptyTokenFileIsNoToken() throws IOException {
        Files.writeString(dir.resolve(StageWrightRpc.TOKEN_FILE), "");
        assertNull(StageWrightRpc.token(dir));
    }
}
