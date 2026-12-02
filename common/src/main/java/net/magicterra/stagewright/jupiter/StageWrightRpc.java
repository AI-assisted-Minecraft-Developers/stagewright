package net.magicterra.stagewright.jupiter;

import static java.net.HttpURLConnection.HTTP_UNAUTHORIZED;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Synchronous bare-RPC client over a plain {@link WebSocket} (path {@code /rpc}).
 *
 * <p>Wire format is the driver's JSON-RPC 2.0 envelope (the request's {@code jsonrpc} member is optional to the driver,
 * so it is not sent):
 *
 * <pre>
 *   request:  {"id":N,"method":"mc.x.y","params":{…}}
 *   success:  {"id":N,"result":…}
 *   error:    {"id":N,"error":{"code":int,"message":"…","data":{code,message,issues,execution}}}
 * </pre>
 *
 * <p><b>Concurrency contract:</b> this client is designed for a <i>serial lease</i> — one test thread issuing one call
 * at a time (there is one connection per JVM, held by {@link ClientConnection}). It is thread-safe enough for that: ids
 * come from an {@link AtomicLong} and the in-flight table is a {@link ConcurrentHashMap}, so the websocket reader
 * thread can complete a call issued by the test thread. It does NOT guarantee ordering or fairness under genuinely
 * concurrent callers; do not share one instance across parallel calls.
 */
public final class StageWrightRpc implements AutoCloseable {
    private static final Gson GSON = new Gson();

    /** How long {@link #close} lets the close handshake and anything in flight finish. */
    private static final Duration CLOSE_GRACE = Duration.ofSeconds(2);

    private static final String CODE = "code";

    /** Where a WorldDriver game writes its RPC port, in its working directory. */
    static final String PORT_FILE = "worlddriver-rpc.port";

    /** Where a WorldDriver game writes the token its RPC and MCP servers ask for, beside its port files. */
    static final String TOKEN_FILE = "worlddriver.token";

    private final HttpClient httpClient;

    private final WebSocket webSocket;

    private final AtomicLong ids = new AtomicLong(0);

    private final Map<Long, CompletableFuture<JsonObject>> pending = new ConcurrentHashMap<>();

    private final Reader reader;

    private CompletableFuture<?> lastSend = CompletableFuture.completedFuture(null);

    StageWrightRpc(HttpClient httpClient, WebSocket webSocket, Reader reader) {
        this.httpClient = httpClient;
        this.webSocket = webSocket;
        this.reader = reader;
        reader.bind(pending);
    }

    /**
     * Connect to the WorldDriver whose working directory is {@code dir}: on the port it wrote to {@value #PORT_FILE}
     * there, with the token it wrote to {@value #TOKEN_FILE} beside it, or with none where it wrote no token file, as a
     * WorldDriver older than the token does not. Throws {@link IOException} if either file cannot be read.
     */
    static StageWrightRpc connectTo(Path dir, long connectTimeoutMs) throws IOException {
        // The port first: WorldDriver writes its token before it listens, so a port that answers had its token written.
        // A port file an earlier launch left can be read sooner than that; a handshake refused then is retried.
        String port = Files.readString(dir.resolve(PORT_FILE)).trim();
        return connect("ws://127.0.0.1:" + port + "/rpc", token(dir), connectTimeoutMs);
    }

    /** Whether {@code e} is a handshake the server refused as unauthorized: a missing or wrong token. */
    static boolean refusedUnauthorized(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof WebSocketHandshakeException h && h.getResponse().statusCode() == HTTP_UNAUTHORIZED) {
                return true;
            }
        }
        return false;
    }

    /** The token WorldDriver wrote in {@code dir}, or null where it wrote none. */
    static String token(Path dir) throws IOException {
        try {
            String token = Files.readString(dir.resolve(TOKEN_FILE)).trim();
            return token.isEmpty() ? null : token;
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    /**
     * Connect to {@code wsUri} (e.g. {@code ws://127.0.0.1:39801/rpc}), completing the websocket handshake before
     * returning. Throws {@link StageWrightTransportException} if the connection cannot be established within
     * {@code connectTimeoutMs}.
     */
    public static StageWrightRpc connect(String wsUri, long connectTimeoutMs) {
        return connect(wsUri, null, connectTimeoutMs);
    }

    /**
     * As {@link #connect(String, long)}, sending {@code token} as {@code Authorization: Bearer <token>} on the
     * handshake when it is not null.
     */
    // The client is shut down here on any failed attempt and otherwise owned by the returned rpc.
    @SuppressWarnings("PMD.CloseResource")
    public static StageWrightRpc connect(String wsUri, String token, long connectTimeoutMs) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        Reader reader = new Reader();
        boolean connected = false;
        try {
            WebSocket.Builder builder =
                    client.newWebSocketBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            WebSocket ws = builder.buildAsync(URI.create(wsUri), reader).get(connectTimeoutMs, TimeUnit.MILLISECONDS);
            StageWrightRpc rpc = new StageWrightRpc(client, ws, reader);
            connected = true;
            return rpc;
        } catch (TimeoutException e) {
            throw new StageWrightTransportException(
                    "<connect>", "websocket handshake to " + wsUri + " timed out after " + connectTimeoutMs + "ms", e);
        } catch (ExecutionException e) {
            throw new StageWrightTransportException(
                    "<connect>", "websocket handshake to " + wsUri + " failed: " + e.getCause(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StageWrightTransportException("<connect>", "interrupted while connecting to " + wsUri, e);
        } finally {
            // Otherwise each failed attempt keeps a selector thread until the client is collected,
            // and attach retries many times. shutdownNow, as close waits out a handshake in flight.
            if (!connected) {
                client.shutdownNow();
            }
        }
    }

    /**
     * Issue one request and block at most {@code timeoutMs} for its reply. Throws the refusal as
     * {@link StageWrightRpcException}, a broken socket, an interrupt or a request that could not be sent within
     * {@code timeoutMs} as {@link StageWrightTransportException}, and a request sent but unanswered as
     * {@link StageWrightTimeoutException}.
     */
    public JsonObject call(String method, JsonObject params, long timeoutMs) {
        return resultOf(method, envelope(method, params, timeoutMs));
    }

    /**
     * {@link #call}, answering the reply envelope as it came, {@code error} or {@code result}, for a caller that
     * rebuilds the error itself. Throws as {@link #call} does for everything but a refusal.
     */
    public JsonObject envelope(String method, JsonObject params, long timeoutMs) {
        long id = ids.incrementAndGet();
        CompletableFuture<JsonObject> fut = new CompletableFuture<>();
        pending.put(id, fut);
        CompletableFuture<WebSocket> send = null;
        try {
            String payload = escapeSurrogates(GSON.toJson(encodeRequest(id, method, params)));
            // A send on a socket whose output already closed fails here even before the reader sees
            // the close; ignored, the call would wait out its timeout and read as a wedged server.
            send = sendAfterTheLast(payload, () -> pending.containsKey(id));
            send.whenComplete((ws, failed) -> {
                if (failed != null) {
                    fut.completeExceptionally(failed);
                }
            });
            // Read after the put: a close that failAll drained before this call registered would
            // otherwise leave it waiting for an answer from a socket that has gone.
            Throwable gone = reader.closedBy();
            if (gone != null) {
                fut.completeExceptionally(gone);
            }
            return fut.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // Not sent in all that time: the server has stopped reading the socket, and every call after
            // this one would queue behind it and wait out its own timeout without reaching the server.
            if (send != null && !send.isDone()) {
                throw new StageWrightTransportException(
                        method,
                        "the request could not be sent within " + timeoutMs
                                + "ms: the server has stopped reading the socket",
                        e);
            }
            throw new StageWrightTimeoutException("RPC call " + method + " timed out after " + timeoutMs + "ms", e);
        } catch (ExecutionException e) {
            throw new StageWrightTransportException(method, "transport error: " + e.getCause(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StageWrightTransportException(method, "interrupted while awaiting reply", e);
        } finally {
            pending.remove(id);
        }
    }

    /**
     * Send {@code payload} after the send before it, unless its call has given up by then: the socket refuses a send
     * while one is unfinished, a reply can beat its own request's send, and a request sent after its call gave up would
     * act on whatever scene is running by then.
     */
    private synchronized CompletableFuture<WebSocket> sendAfterTheLast(String payload, BooleanSupplier wanted) {
        CompletableFuture<WebSocket> sent = lastSend.handle((ws, failed) -> null)
                .thenCompose(ignored -> wanted.getAsBoolean()
                        ? webSocket.sendText(payload, true)
                        : CompletableFuture.completedFuture(webSocket));
        lastSend = sent;
        return sent;
    }

    /**
     * {@code json} with every surrogate as a JSON unicode escape: raw, half a pair makes the socket fail the send with
     * the IOException of a broken connection; escaped, any string decodes to what was passed. Only a JSON string can
     * hold one, and there the escape is valid.
     */
    static String escapeSurrogates(String json) {
        StringBuilder out = null;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (Character.isSurrogate(c)) {
                if (out == null) {
                    out = new StringBuilder(json.length() + 16).append(json, 0, i);
                }
                out.append("\\u").append(Integer.toHexString(c));
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? json : out.toString();
    }

    @Override
    public void close() {
        // The reader's own drain: a call made after this sees closedBy and fails at once, and one
        // registering meanwhile is either drained here or sees closedBy.
        reader.failAll(new IllegalStateException("rpc closed"));
        try {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
        } catch (RuntimeException ignored) {
            // best-effort close
        }
        // Not httpClient.close(): it waits for every send in flight, and one queued to a server that
        // stopped reading never finishes, so the caller would hang with it.
        httpClient.shutdown();
        try {
            if (!httpClient.awaitTermination(CLOSE_GRACE)) {
                httpClient.shutdownNow();
            }
        } catch (InterruptedException e) {
            httpClient.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- codec ----
    // Pure functions, split from transport so SelfTest can round-trip the wire
    // format without opening a socket.

    /**
     * The three helpers below are the hand-rolled envelope itself — {@code {id, method, params}} out, {@code {id,
     * result|error}} back, with notifications distinguished by the ABSENCE of an "id" key rather than by its value.
     * They are public because that envelope is the contract two independent clients already speak (this one and
     * {@code scripts/rpc.py}), so encoding it is a legitimate thing to ask this class for, and because the tests that
     * pin the format must be able to reach it from wherever they live.
     */
    public static JsonObject encodeRequest(long id, String method, JsonObject params) {
        JsonObject req = new JsonObject();
        req.addProperty("id", id);
        req.addProperty("method", method);
        req.add("params", params != null ? params : new JsonObject());
        return req;
    }

    /** Parse a reply envelope from its JSON text. */
    public static JsonObject decodeEnvelope(String text) {
        JsonElement e = JsonParser.parseString(text);
        if (e == null || !e.isJsonObject()) {
            throw new StageWrightRpcException("<decode>", "reply is not a JSON object: " + text);
        }
        return e.getAsJsonObject();
    }

    /**
     * Interpret a reply envelope: an {@code error} member (non-null) throws {@link StageWrightRpcException} carrying
     * {@link #describeError} of it; otherwise the {@code result} is returned as a {@link JsonObject}. A non-object /
     * absent result is wrapped as {@code {"result": <value>}} so the frozen {@code JsonObject} return type holds for
     * methods that reply with a bare primitive or array.
     */
    public static JsonObject resultOf(String method, JsonObject envelope) {
        JsonElement err = envelope.get("error");
        if (err != null && !err.isJsonNull()) {
            throw new StageWrightRpcException(method, describeError(err));
        }
        JsonElement result = envelope.get("result");
        if (result != null && result.isJsonObject()) {
            return result.getAsJsonObject();
        }
        JsonObject wrapped = new JsonObject();
        wrapped.add("result", result != null ? result : com.google.gson.JsonNull.INSTANCE);
        return wrapped;
    }

    /**
     * One readable line for an envelope's {@code error}: {@code message [api code] at /path: issue; …} from a
     * {@code {code, message, data:{code, issues}}} object, the string itself from a bare string (an older driver), and
     * the raw JSON from anything else. A test reads this line, never a parse of it.
     */
    public static String describeError(JsonElement err) {
        if (err.isJsonPrimitive()) {
            return err.getAsString();
        }
        if (!err.isJsonObject()) {
            return err.toString();
        }
        JsonObject e = err.getAsJsonObject();
        StringBuilder out = new StringBuilder(stringOr(e.get("message"), e.toString()));
        JsonElement dataEl = e.get("data");
        JsonObject data = dataEl != null && dataEl.isJsonObject() ? dataEl.getAsJsonObject() : null;
        String apiCode = data == null ? null : stringOr(data.get(CODE), null);
        if (apiCode != null) {
            out.append(" [").append(apiCode).append(']');
        } else if (e.get(CODE) != null && e.get(CODE).isJsonPrimitive()) {
            out.append(" [").append(e.get(CODE).getAsString()).append(']');
        }
        JsonElement issues = data == null ? null : data.get("issues");
        if (issues != null && issues.isJsonArray() && !issues.getAsJsonArray().isEmpty()) {
            out.append(':');
            String sep = " ";
            for (JsonElement i : issues.getAsJsonArray()) {
                out.append(sep);
                sep = "; ";
                if (!i.isJsonObject()) {
                    out.append(i);
                    continue;
                }
                JsonObject issue = i.getAsJsonObject();
                String path = stringOr(issue.get("path"), "");
                out.append(path.isEmpty() ? "/" : path).append(' ').append(stringOr(issue.get(CODE), "?"));
                String msg = stringOr(issue.get("message"), "");
                if (!msg.isEmpty()) {
                    out.append(" (").append(msg).append(')');
                }
            }
        }
        return out.toString();
    }

    private static String stringOr(JsonElement el, String fallback) {
        return el != null && el.isJsonPrimitive() ? el.getAsString() : fallback;
    }

    // -------------------------------------------------------------- reader -----

    /** Accumulates (possibly fragmented) text frames and completes pending futures. */
    static final class Reader implements WebSocket.Listener {
        // Accumulates fragments across frames, so it has to outlive any single onText callback.
        @SuppressWarnings("PMD.AvoidStringBufferField")
        private final StringBuilder buf = new StringBuilder();

        private volatile Map<Long, CompletableFuture<JsonObject>> pending;

        private volatile Throwable closedBy;

        void bind(Map<Long, CompletableFuture<JsonObject>> pending) {
            this.pending = pending;
        }

        Throwable closedBy() {
            return closedBy;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buf.append(data);
            if (last) {
                String msg = buf.toString();
                buf.setLength(0);
                dispatch(msg);
            }
            webSocket.request(1);
            return null;
        }

        private void dispatch(String msg) {
            if (pending == null) {
                return; // reply before bind() (should not happen: handshake completes first)
            }
            JsonObject env;
            try {
                env = decodeEnvelope(msg);
            } catch (RuntimeException e) {
                return; // ignore un-parseable frames (event push, keepalive, …)
            }
            JsonElement idEl = env.get("id");
            if (idEl == null || idEl.isJsonNull()) {
                return; // notification / event push — no correlation id, ignore
            }
            long id;
            try {
                id = idEl.getAsLong();
            } catch (RuntimeException e) {
                return;
            }
            CompletableFuture<JsonObject> fut = pending.remove(id);
            if (fut != null) {
                fut.complete(env);
            }
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            failAll(error);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            failAll(new IllegalStateException("websocket closed: " + statusCode + " " + reason));
            return null;
        }

        private void failAll(Throwable cause) {
            // Recorded before the drain, and drained by remove, so a call registering meanwhile is
            // either drained here or sees closedBy; clear() could drop it unfailed.
            closedBy = cause;
            if (pending == null) {
                return;
            }
            for (Long id : pending.keySet()) {
                CompletableFuture<JsonObject> f = pending.remove(id);
                if (f != null) {
                    f.completeExceptionally(cause);
                }
            }
        }
    }
}
