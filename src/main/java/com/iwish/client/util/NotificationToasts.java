package com.iwish.client.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.controller.ShellController;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.AudioClip;
import javafx.scene.shape.SVGPath;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/**
 * The live side of notifications.
 *
 * One push listener for the whole session: every NOTIFY the server sends shows
 * a toast over whatever screen is open and raises the Alerts badge.
 *
 * Started once from App.start(). Nothing else calls start().
 */
public final class NotificationToasts {

    private static AudioClip chime;

    private static final Duration VISIBLE_FOR = Duration.seconds(4);
    private static final int MAX_ON_SCREEN = 3;
    /** Roughly one toast plus its gap, used to push the older ones up. */
    private static final double TOAST_STEP = 64;

    private static final List<StackPane> LAYERS = new ArrayList<>();

    private static boolean started;
    private static int unread;

    /** The shell we last painted. A new one means a new sign-in, so the count starts over. */
    private static ShellController paintedShell;

    /** The screen that wants to reload when a NOTIFY arrives. Alerts sets this on load. */
    private static Runnable notifyListener;

    private NotificationToasts() {
    }

    /** Registers the push listener. Safe to call more than once. */
    public static void start() {
        if (started) {
            return;
        }
        started = true;
        ServerConnection.get().addPushListener(NotificationToasts::onPush);
    }

    /** Keeps the badge honest when the Alerts screen loads or marks things read. */
    public static void setUnread(int count) {
        unread = Math.max(0, count);
        refreshBadge();
    }

    /** The Alerts screen asks to be reloaded whenever a notification is pushed. */
    public static void setNotifyListener(Runnable listener) {
        notifyListener = listener;
    }

    /**
     * Reads the unread count the server already holds for this session, so the badge is right
     * the moment the user signs in instead of only after they open Alerts.
     */
    public static void syncFromServer() {
        ServerConnection.get().send(Protocol.GET_NOTIFICATIONS, new JsonObject(), reply -> {
            if (reply == null || reply.isError()) {
                return;
            }
            JsonArray array = reply.getData().getAsJsonArray("notifications");
            int count = 0;
            if (array != null) {
                for (JsonElement element : array) {
                    if (element.isJsonObject() && !booleanOf(element.getAsJsonObject(), "read", false)) {
                        count++;
                    }
                }
            }
            setUnread(count);
        });
    }

    private static void onPush(Message push) {
        if (push == null || !Protocol.NOTIFY.equals(push.getType())) {
            return;
        }
        JsonObject data = push.getData();
        String type = textOf(data, "type", "");
        String message = textOf(data, "message", "");

        unread++;
        refreshBadge();
        show(titleFor(type), message);
        playSound();

        // Alerts is open somewhere: it reloads so the new row appears without leaving the screen.
        if (notifyListener != null) {
            notifyListener.run();
        }
    }

    /** A short chime, unless it is turned off in Profile (saved on this PC). */
    private static void playSound() {
        if (!Settings.soundOnAlerts()) {
            return;
        }
        try {
            if (chime == null) {
                chime = new AudioClip(NotificationToasts.class.getResource("/sounds/alert.wav").toExternalForm());
            }
            chime.play();
        } catch (RuntimeException noAudio) {
            // no sound card or no media support: the toast is enough
        }
    }

    private static void refreshBadge() {
        ShellController shell = Navigator.shell();
        if (shell == null) {
            return;
        }
        if (shell != paintedShell) {
            // A new shell is a new sign-in, so the previous user's count does not carry over.
            paintedShell = shell;
            unread = 0;
            syncFromServer();
        }
        shell.setBadge(Screen.C14_ALERTS, unread);
    }

    // ------------------------------------------------------------------ toast

    private static void show(String title, String message) {
        Pane root = currentRoot();
        if (root == null) {
            return;
        }

        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-family: 'Manrope ExtraBold';");

        Label messageLabel = new Label(message);
        messageLabel.setWrapText(true);
        messageLabel.setMaxWidth(320);

        SVGPath icon = new SVGPath();
        icon.setContent("M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9M13.7 21a2 2 0 0 1-3.4 0");
        icon.getStyleClass().addAll("ico", "i18");

        HBox toast = new HBox(10, icon, new VBox(2, titleLabel, messageLabel));
        toast.getStyleClass().add("toast");
        toast.setAlignment(Pos.CENTER_LEFT);
        toast.setMaxWidth(360.0);
        toast.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane layer = new StackPane(toast);
        layer.setPickOnBounds(false);
        layer.setMouseTransparent(true);
        StackPane.setAlignment(toast, Pos.BOTTOM_CENTER);
        StackPane.setMargin(toast, new Insets(0, 0, 28, 0));

        root.getChildren().add(layer);
        LAYERS.add(layer);

        while (LAYERS.size() > MAX_ON_SCREEN) {
            remove(LAYERS.remove(0));
        }
        // Laid out once so the stacking can measure how tall this toast actually is.
        root.applyCss();
        root.layout();
        restack();

        PauseTransition wait = new PauseTransition(VISIBLE_FOR);
        wait.setOnFinished(event -> {
            LAYERS.remove(layer);
            remove(layer);
            restack();
        });
        wait.play();
    }

    /**
     * Stacks the toasts that are showing so they never land on top of each other: the newest sits
     * lowest, and the ones still on screen are pushed up by its height.
     */
    private static void restack() {
        double offset = 28;
        for (int i = LAYERS.size() - 1; i >= 0; i--) {
            StackPane layer = LAYERS.get(i);
            if (layer.getChildren().isEmpty()) {
                continue;
            }
            Region toast = (Region) layer.getChildren().get(0);
            StackPane.setMargin(toast, new Insets(0, 0, offset, 0));

            // The toast is as tall as its message, so a three line one needs more room than a one line one.
            double height = toast.getBoundsInParent().getHeight();
            if (height <= 0) {
                height = toast.prefHeight(toast.getWidth() > 0 ? toast.getWidth() : 360);
            }
            offset += (height > 0 ? height : TOAST_STEP) + 10;
        }
    }

    private static void remove(StackPane layer) {
        Node parent = layer.getParent();
        if (parent instanceof Pane) {
            ((Pane) parent).getChildren().remove(layer);
        }
    }

    /** The root of the window the user is actually looking at. */
    private static Pane currentRoot() {
        for (Window window : Window.getWindows()) {
            if (window.isShowing() && window.getScene() != null
                    && window.getScene().getRoot() instanceof Pane) {
                return (Pane) window.getScene().getRoot();
            }
        }
        return null;
    }

    private static String textOf(JsonObject data, String field, String fallback) {
        if (data == null || !data.has(field) || data.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return data.get(field).getAsString();
        } catch (RuntimeException notAString) {
            return fallback;
        }
    }

    private static boolean booleanOf(JsonObject json, String field, boolean fallback) {
        if (json == null || !json.has(field) || json.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return json.get(field).getAsBoolean();
        } catch (RuntimeException notABoolean) {
            return fallback;
        }
    }

    private static String titleFor(String type) {
        switch (type) {
            case "GIFT_COMPLETE":
                return "Gift complete";
            case "GIFT_READY":
                return "Your wish came true";
            case "PROGRESS":
                return "Progress";
            case "PRICE_CHANGED":
                return "Price changed";
            case "FRIEND_REQUEST":
                return "New friend request";
            case "REQUEST_ACCEPTED":
                return "Request accepted";
            default:
                return "Notification";
        }
    }
}
