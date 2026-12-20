package com.iwish.client.controller;

import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Settings;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/**
 * What C01 Sign in and C02 Register have in common: the server address box at the bottom,
 * connecting before the first request, the password eye, the error line and the
 * banner with Reconnect when the server can't be reached.
 */
public abstract class AuthForm {

    // Same rule as the server (AuthHandler)
    protected static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static String connectedHost;
    private static int connectedPort;

    // The form on screen, so the app can tell it when the connection drops
    private static AuthForm current;

    @FXML protected TextField host;
    @FXML protected TextField port;
    @FXML protected Region dot;
    @FXML protected Label status;
    @FXML protected Label error;
    @FXML protected Button go;
    @FXML private HBox lostBanner;
    @FXML private Label lostText;
    @FXML private Button reconnectButton;
    @FXML protected PasswordField password;
    @FXML protected TextField passwordShown;
    @FXML protected CheckBox showPassword;

    private String goText;

    @FXML
    public void initialize() {
        current = this;
        goText = go.getText();
        // Saved on this PC, the same address is on C01, C02 and C16
        keepAddress(host, port);

        passwordShown.textProperty().bindBidirectional(password.textProperty());
        showPassword.selectedProperty().addListener((o, a, b) -> {
            passwordShown.setVisible(b);
            password.setVisible(!b);
        });

        if (ServerConnection.get().isConnected()) {
            showStatus(true);
        } else {
            testServer(); // quietly, just to color the dot
        }
        setUp();
    }

    /** Anything the screen itself needs after loading. */
    protected void setUp() {
    }

    /** What the big button says while the server is answering. */
    protected abstract String busyText();

    // ---------- the server box ----------

    /** Shows the saved server address and saves it again when the user leaves the box. */
    static void keepAddress(TextField host, TextField port) {
        host.setText(Settings.host());
        port.setText(Settings.port());
        host.focusedProperty().addListener((o, a, focused) -> {
            if (!focused && !windowLeft(host)) {
                Settings.setHost(host.getText());
                host.setText(Settings.host());
            }
        });
        port.focusedProperty().addListener((o, a, focused) -> {
            if (!focused && !windowLeft(port)) {
                Settings.setPort(port.getText());
                port.setText(Settings.port());
            }
        });
    }

    // Closing the app or switching to another one also takes the focus away, but the user isn't done typing
    private static boolean windowLeft(TextField field) {
        return field.getScene() != null && field.getScene().getWindow() != null
                && !field.getScene().getWindow().isFocused();
    }

    @FXML
    protected void testServer() {
        connect(() -> showStatus(true), () -> showStatus(false));
    }

    private void connect(Runnable onConnected, Runnable onFailed) {
        String h = host.getText().strip();
        int p = portNumber();
        if (h.isEmpty() || p < 1) {
            showStatus(false);
            onFailed.run();
            return;
        }
        status.setText("Connecting...");
        status.getStyleClass().setAll("label", "small", "xbold", "muted");
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws IOException {
                connectTo(h, p);
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            Settings.setHost(h); // pressing Enter doesn't leave the box
            Settings.setPort(String.valueOf(p));
            onConnected.run();
        });
        task.setOnFailed(e -> {
            showStatus(false);
            onFailed.run();
        });
        Thread t = new Thread(task, "connect");
        t.setDaemon(true);
        t.start();
    }

    // Connecting blocks for up to 5 s, so this runs on the "connect" thread
    private static synchronized void connectTo(String h, int p) throws IOException {
        ServerConnection conn = ServerConnection.get();
        if (conn.isConnected() && (!h.equals(connectedHost) || p != connectedPort)) {
            conn.close(); // the address was changed, leave the old server
        }
        conn.connect(h, p);
        connectedHost = h;
        connectedPort = p;
    }

    private int portNumber() {
        try {
            return Integer.parseInt(port.getText().strip());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    protected void showStatus(boolean ok) {
        dot.getStyleClass().setAll("status-dot", ok ? "dot-ok" : "dot-bad");
        status.setText(ok ? "Connected" : "Not connected");
        status.getStyleClass().setAll("label", "small", "xbold", ok ? "text-mint" : "text-coral");
        // Back by itself: the banner still says what happened, but there is nothing to reconnect
        reconnectButton.setVisible(!ok);
    }

    // ---------- the banner ----------

    /** Shows why there is no server, with the Reconnect button. Null hides it. */
    private void showBanner(String why) {
        lostText.setText(why);
        reconnectButton.setVisible(true);
        lostBanner.setManaged(why != null);
        lostBanner.setVisible(why != null);
    }

    @FXML
    private void reconnect() {
        reconnectButton.setDisable(true);
        connect(() -> {
            reconnectButton.setDisable(false);
            showStatus(true);
            showBanner(null);
        }, () -> {
            reconnectButton.setDisable(false);
            showBanner("Still can't reach the server. Check the address below.");
        });
    }

    /** Called by the app when the server goes away while this form is open. */
    public static void connectionLost(String why) {
        if (current != null) {
            current.showStatus(false);
            current.clearErrors(); // the banner says it
            current.showBanner(why);
        }
    }

    /** The form on screen right now, or null. */
    public static AuthForm current() {
        return current;
    }

    // ---------- sending ----------

    /** Connects to the address in the box if needed, then sends the request. */
    protected void send(String type, Object data, Consumer<Message> onReply) {
        busy(true);
        connect(() -> {
            showStatus(true);
            showBanner(null);
            ServerConnection.get().send(type, data, reply -> {
                busy(false);
                onReply.accept(reply);
            });
        }, () -> {
            busy(false);
            showBanner("Can't reach the server. Check the address below and try again.");
        });
    }

    private void busy(boolean on) {
        go.setDisable(on);
        go.setText(on ? busyText() : goText);
        host.setDisable(on);
        port.setDisable(on);
    }

    /** The message for codes any request can get. */
    protected static String messageFor(Message reply) {
        String code = reply.getCode() == null ? "" : reply.getCode();
        switch (code) {
            case ServerConnection.NO_CONNECTION:
                return "Lost the connection to the server. Try again.";
            case ServerConnection.TIMEOUT:
                return "The server took too long to answer. Try again.";
            case Protocol.SERVER_ERROR:
                return "Something went wrong on the server. Try again.";
            default:
                return "Something went wrong (" + code + "). Try again.";
        }
    }

    // ---------- errors ----------

    public void showError(String text) {
        error.setText(text);
        error.setManaged(true);
        error.setVisible(true);
    }

    /** Shows the error and outlines the field in red. */
    protected void fieldError(Control field, String text) {
        if (field == password) {
            passwordShown.getStyleClass().add("error");
        }
        field.getStyleClass().add("error");
        field.requestFocus();
        showError(text);
    }

    protected void clearErrors(Control... fields) {
        for (Control f : fields) {
            f.getStyleClass().remove("error");
        }
        password.getStyleClass().remove("error");
        passwordShown.getStyleClass().remove("error");
        error.setText("");
        error.setManaged(false);
        error.setVisible(false);
    }
}
