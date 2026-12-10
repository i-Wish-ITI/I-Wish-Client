package com.iwish.client.net;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javafx.application.Platform;

/**
 * The only class that touches the socket. Every screen talks to the server through it:
 *
 *   ServerConnection.get().send(Protocol.LOGIN, data, reply -> {
 *       if (reply.isOk()) { ... } else { show(reply.getCode()); }
 *   });
 *
 * The reply always comes back on the JavaFX thread, so the callback can update the screen.
 * Pushes (NOTIFY, CHAT_MESSAGE, ...) go to the listeners added with addPushListener.
 */
public class ServerConnection {

    // Not from the server: the client makes these itself when the server can't answer
    public static final String NO_CONNECTION = "NO_CONNECTION";
    public static final String TIMEOUT = "TIMEOUT";

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int REPLY_TIMEOUT_MS = 15_000;

    private static final ServerConnection INSTANCE = new ServerConnection(Platform::runLater);

    public static ServerConnection get() {
        return INSTANCE;
    }

    private final Executor fxThread;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, CompletableFuture<Message>> waiting = new ConcurrentHashMap<>();
    private final List<Consumer<Message>> pushListeners = new CopyOnWriteArrayList<>();

    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile ScheduledExecutorService pinger;
    private volatile Runnable onDisconnect;

    // fxThread is Platform::runLater in the app; the tests pass their own
    ServerConnection(Executor fxThread) {
        this.fxThread = fxThread;
    }

    // ---------- connect / close ----------

    // Blocks for up to 5 s, so call it from a background thread (a Task), not from a button handler
    public synchronized void connect(String host, int port) throws IOException {
        if (isConnected()) {
            return;
        }
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            // The server answers our PING every 10 s, so 30 s of silence means it is gone
            s.setSoTimeout(Protocol.TIMEOUT_MS);
            out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            socket = s;

            Thread reader = new Thread(() -> readLoop(s, in), "server-reader");
            reader.setDaemon(true);
            reader.start();

            pinger = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "server-ping");
                t.setDaemon(true);
                return t;
            });
            pinger.scheduleAtFixedRate(() -> request(Protocol.PING, null),
                    Protocol.PING_EVERY_MS, Protocol.PING_EVERY_MS, TimeUnit.MILLISECONDS);
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    public void connect(String host) throws IOException {
        connect(host, Protocol.PORT);
    }

    public boolean isConnected() {
        Socket s = socket;
        return s != null && !s.isClosed();
    }

    // Closing on purpose (sign out, app closing): onDisconnect is not called
    public void close() {
        lost(socket, false);
    }

    // ---------- sending ----------

    // The normal way: the callback runs once on the JavaFX thread with OK, ERROR,
    // or ERROR NO_CONNECTION / TIMEOUT if the server did not answer
    public void send(String type, Object data, Consumer<Message> onReply) {
        request(type, data).thenAccept(reply -> fxThread.execute(() -> onReply.accept(reply)));
    }

    // For code that is already on a background thread: call .get() or .join() on it
    public CompletableFuture<Message> request(String type, Object data) {
        int id = nextId.getAndIncrement();
        CompletableFuture<Message> reply = new CompletableFuture<>();
        PrintWriter writer = out;
        if (writer == null || !isConnected()) {
            reply.complete(Message.error(id, NO_CONNECTION));
            return reply;
        }
        waiting.put(id, reply);
        reply.completeOnTimeout(Message.error(id, TIMEOUT), REPLY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
             .whenComplete((m, e) -> waiting.remove(id));

        String line = Message.request(type, id, data).toLine();
        synchronized (this) { // one line at a time, the ping thread writes too
            writer.println(line);
            if (writer.checkError()) {
                reply.complete(Message.error(id, NO_CONNECTION));
            }
        }
        return reply;
    }

    // ---------- pushes and disconnects ----------

    // Called on the JavaFX thread for every push. Check message.getType()
    public void addPushListener(Consumer<Message> listener) {
        pushListeners.add(listener);
    }

    public void removePushListener(Consumer<Message> listener) {
        pushListeners.remove(listener);
    }

    // Called on the JavaFX thread when the connection drops (server stopped, network lost)
    public void setOnDisconnect(Runnable onDisconnect) {
        this.onDisconnect = onDisconnect;
    }

    // ---------- the reader thread ----------

    private void readLoop(Socket s, BufferedReader in) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                handle(line);
            }
        } catch (IOException e) {
            // closed, timed out or network error: all the same for us
        }
        lost(s, true);
    }

    private void handle(String line) {
        Message m;
        try {
            m = Message.fromLine(line);
        } catch (RuntimeException e) {
            System.err.println("Bad line from server: " + line);
            return;
        }
        if (m.isPush()) {
            fxThread.execute(() -> {
                for (Consumer<Message> listener : pushListeners) {
                    listener.accept(m);
                }
            });
        } else if (m.getId() != null) {
            CompletableFuture<Message> reply = waiting.get(m.getId());
            if (reply != null) {
                reply.complete(m);
            }
        }
    }

    // Runs once per socket, from close() or from the reader thread
    private void lost(Socket s, boolean tellScreen) {
        synchronized (this) {
            if (s == null || s != socket) {
                return; // already handled, or an old socket
            }
            socket = null;
            out = null;
            if (pinger != null) {
                pinger.shutdownNow();
                pinger = null;
            }
        }
        try {
            s.close();
        } catch (IOException ignored) {
        }
        // Nobody will answer the requests still waiting
        for (Map.Entry<Integer, CompletableFuture<Message>> e : waiting.entrySet()) {
            e.getValue().complete(Message.error(e.getKey(), NO_CONNECTION));
        }
        Runnable callback = onDisconnect;
        if (tellScreen && callback != null) {
            fxThread.execute(callback);
        }
    }
}
