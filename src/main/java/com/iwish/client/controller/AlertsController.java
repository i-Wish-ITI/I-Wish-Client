package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.GiftVideo;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.NotificationToasts;
import com.iwish.client.util.Screen;
import javafx.fxml.FXML;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * C14 Alerts.
 *
 * Asks the server for the signed-in user's notifications, groups them into
 * today and earlier, and marks them read one by one or all at once.
 *
 * The rows in C14_Alerts.fxml are a preview for Scene Builder only: they are
 * cleared on load and rebuilt here from what the server returns.
 */
public class AlertsController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM");
    private static boolean opened = false;

    @FXML private VBox noticeList;
    @FXML private VBox earlierList;
    @FXML private Label earlierLabel;
    @FXML private Label emptyLabel;
    @FXML private Button markAllReadButton;
    @FXML private HBox fundedHero;
    @FXML private HBox heroAvatars;
    @FXML private Label heroTitle;
    @FXML private Label heroSubtitle;
    @FXML private Button watchVideoButton;
    @FXML private Button seeMyWishesButton;

    private final List<Notice> notices = new ArrayList<>();

    /** True once a row sends us to the video, so the alerts subtitle is not painted again. */
    private boolean showingVideo;

    @FXML
    private void initialize() {
        noticeList.getChildren().clear();
        earlierList.getChildren().clear();
        earlierLabel.setVisible(false);
        earlierLabel.setManaged(false);
        fundedHero.setVisible(false);
        fundedHero.setManaged(false);
        // A notification that arrives while this screen is open reloads it.
        NotificationToasts.setNotifyListener(this::loadNotifications);
        loadNotifications();
        if (!opened) { opened = true; javafx.application.Platform.runLater(() -> GiftVideo.open(1, null)); }
    }

    // ---------------------------------------------------------------- loading

    private void loadNotifications() {
        ServerConnection.get().send(Protocol.GET_NOTIFICATIONS, new JsonObject(), this::onNotifications);
    }

    private void onNotifications(Message reply) {
        notices.clear();
        noticeList.getChildren().clear();
        earlierList.getChildren().clear();

        if (reply == null) {
            showEmpty("No answer from the server.");
        } else if (reply.isError()) {
            showEmpty("Could not load your notifications (" + reply.getCode() + ").");
        } else {
            buildRows(reply.getData().getAsJsonArray("notifications"));
        }

        refreshUnreadCount();
        loadFundedWish();
    }

    private void buildRows(JsonArray array) {
        if (array == null || array.isEmpty()) {
            showEmpty("No notifications yet.");
            return;
        }

        LocalDate today = LocalDate.now();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                continue;
            }
            Notice notice = read(element.getAsJsonObject());
            notices.add(notice);
            if (notice.time != null && notice.time.toLocalDate().equals(today)) {
                noticeList.getChildren().add(notice.row);
            } else {
                earlierList.getChildren().add(notice.row);
            }
        }

        boolean hasEarlier = !earlierList.getChildren().isEmpty();
        earlierLabel.setVisible(hasEarlier);
        earlierLabel.setManaged(hasEarlier);
        emptyLabel.setVisible(false);
        emptyLabel.setManaged(false);
    }

    /** Builds one row and the model behind it. */
    private Notice read(JsonObject json) {
        int id = intOf(json, "id", 0);
        String type = textOf(json, "type", "");
        String message = textOf(json, "message", "");
        boolean read = booleanOf(json, "read", false);
        LocalDateTime time = timeOf(json, "time");

        Notice notice = new Notice(id, type, message, time, read, intOf(json, "wish_id", 0));

        StackPane tile = new StackPane();
        tile.getStyleClass().addAll("tile", "tile-44", styleForTile(type));
        SVGPath icon = new SVGPath();
        icon.setContent(iconFor(type));
        icon.getStyleClass().addAll("ico", "i22", strokeFor(type));
        tile.getChildren().add(icon);

        Label title = new Label(titleFor(type));
        title.getStyleClass().add("h3");

        Label body = new Label(message);
        body.getStyleClass().add("muted");
        body.setStyle("-fx-font-size: 13px;");
        body.setWrapText(true);

        VBox texts = new VBox(3, title, body);
        HBox.setHgrow(texts, javafx.scene.layout.Priority.ALWAYS);

        Label when = new Label(labelFor(time));
        when.getStyleClass().addAll("tiny", "muted");

        Region dot = new Region();
        dot.getStyleClass().add("unread-dot");
        dot.setVisible(!read);
        dot.setManaged(!read);

        VBox right = new VBox(7, when, dot);
        right.setAlignment(javafx.geometry.Pos.TOP_RIGHT);

        HBox row;
        if ("FRIEND_REQUEST".equals(type)) {
            HBox actions = new HBox(8, acceptButton(), declineButton(), openButton());
            actions.setAlignment(javafx.geometry.Pos.CENTER);
            row = new HBox(tile, texts, actions, right);
        } else {
            row = new HBox(tile, texts, right);
        }
        row.getStyleClass().add("notice-row");
        row.setCursor(Cursor.HAND);
        row.setOnMouseClicked(event -> onRowClicked(notice));

        notice.row = row;
        notice.dot = dot;
        return notice;
    }

    /**
     * The three buttons the friend-request row shows in the design.
     *
     * They stay disabled until the friend requests handler is registered on the
     * server: the notification only carries the sender's name, not their id, so
     * there is nothing to send ACCEPT_REQUEST with yet. Once that handler is on
     * develop these read the request id from GET_REQUESTS and become live.
     */
    private static Button acceptButton() {
        return pendingButton("Accept", "btn-mint, btn-sm");
    }

    private static Button declineButton() {
        return pendingButton("Decline", "btn-ghost, btn-sm");
    }

    private static Button openButton() {
        return pendingButton("Open", "btn-gold, btn-sm");
    }

    private static Button pendingButton(String text, String styleClasses) {
        Button button = new Button(text);
        for (String styleClass : styleClasses.split(",\\s*")) {
            button.getStyleClass().add(styleClass);
        }
        button.setDisable(true);
        button.setTooltip(new Tooltip("Available once friend requests are wired"));
        return button;
    }

    /**
     * The owner's gift notice is the only one that leads somewhere: it opens the
     * congratulations screen. Every other row just marks itself read.
     */
    private void onRowClicked(Notice notice) {
        markRead(notice);
        if ("GIFT_READY".equals(notice.type)) {
            // The screen is about to change, so the alerts subtitle stops belonging to us.
            showingVideo = true;
            if (Navigator.shell() != null) {
                Navigator.shell().setSubtitle("");
            }
            GiftVideo.open(notice.wishId, null);
        }
    }

    // ------------------------------------------------------- funded banner

    /**
     * The green banner shows the most recent wish of hers that got funded. The
     * notice tells us which wish, GET_COMPLETION tells us what is in it.
     */
    private void loadFundedWish() {
        Notice newest = null;
        for (Notice notice : notices) {
            if ("GIFT_READY".equals(notice.type) && notice.wishId > 0) {
                newest = notice;
                break;
            }
        }
        if (newest == null) {
            hideHero();
            return;
        }

        int wishId = newest.wishId;
        JsonObject body = new JsonObject();
        body.addProperty("wish_id", wishId);
        ServerConnection.get().send(Protocol.GET_COMPLETION, body, reply -> onCompletion(wishId, reply));
    }

    private void onCompletion(int wishId, Message reply) {
        if (reply == null || reply.isError()) {
            hideHero();
            return;
        }

        JsonObject data = reply.getData();
        JsonObject item = data.getAsJsonObject("item");
        if (item == null) {
            hideHero();
            return;
        }

        String name = textOf(item, "name", "Your wish");
        String videoKey = textOf(data, "video_key", null);

        List<String> names = new ArrayList<>();
        JsonArray contributors = data.getAsJsonArray("contributors");
        if (contributors != null) {
            for (JsonElement element : contributors) {
                if (element.isJsonObject()) {
                    names.add(textOf(element.getAsJsonObject(), "full_name", "A friend"));
                }
            }
        }

        showHero(wishId, name, names, videoKey);
    }

    /** Fills the banner and wires its two buttons. */
    private void showHero(int wishId, String name, List<String> names, String videoKey) {
        // A long item name has to wrap, otherwise it pushes the two buttons off the card.
        heroTitle.setWrapText(true);
        heroSubtitle.setWrapText(true);
        heroTitle.setText(name + " is fully funded!");
        heroSubtitle.setText(sentenceFor(names));
        buildAvatars(names);

        watchVideoButton.setOnAction(event -> GiftVideo.open(wishId, videoKey));
        seeMyWishesButton.setOnAction(event -> Navigator.show(Screen.C07_MYWISHES));

        fundedHero.setVisible(true);
        fundedHero.setManaged(true);
    }

    private void hideHero() {
        fundedHero.setVisible(false);
        fundedHero.setManaged(false);
    }

    /** "Sara, Omar and Mona bought it for you." */
    private static String sentenceFor(List<String> names) {
        if (names.isEmpty()) {
            return "Your friends bought it for you.";
        }
        if (names.size() == 1) {
            return names.get(0) + " bought it for you.";
        }
        String head = String.join(", ", names.subList(0, names.size() - 1));
        return head + " and " + names.get(names.size() - 1) + " bought it for you.";
    }

    /** Up to three initials, the way the design stacks them. */
    private void buildAvatars(List<String> names) {
        heroAvatars.getChildren().clear();
        for (int i = 0; i < names.size() && i < 3; i++) {
            String name = names.get(i).trim();
            if (name.isEmpty()) {
                continue;
            }
            StackPane avatar = new StackPane();
            avatar.getStyleClass().add("avatar-ring");

            Circle circle = new Circle(11.0);
            circle.setFill(avatarColour(i));

            Label initial = new Label(name.substring(0, 1).toUpperCase());
            initial.getStyleClass().add("avatar-initial");
            initial.setStyle("-fx-font-size: 10px;" + (i == 2 ? " -fx-text-fill: #1E1B3A;" : ""));

            avatar.getChildren().addAll(circle, initial);
            heroAvatars.getChildren().add(avatar);
        }
    }

    private static javafx.scene.paint.Color avatarColour(int index) {
        switch (index) {
            case 0:
                return javafx.scene.paint.Color.web("#7C6BD6");
            case 1:
                return javafx.scene.paint.Color.web("#2E9E7E");
            default:
                return javafx.scene.paint.Color.web("#FFC145");
        }
    }

    // ------------------------------------------------------------ mark as read

    private void markRead(Notice notice) {
        if (notice.read) {
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("notification_id", notice.id);
        ServerConnection.get().send(Protocol.MARK_READ, body, reply -> {
            if (reply != null && reply.isOk()) {
                applyRead(notice);
            }
        });
    }

    @FXML
    private void onMarkAllRead() {
        JsonObject body = new JsonObject();
        body.addProperty("all", true);
        markAllReadButton.setDisable(true);
        ServerConnection.get().send(Protocol.MARK_READ, body, reply -> {
            markAllReadButton.setDisable(false);
            if (reply != null && reply.isOk()) {
                for (Notice notice : notices) {
                    applyRead(notice);
                }
            }
        });
    }

    private void applyRead(Notice notice) {
        notice.read = true;
        if (notice.dot != null) {
            notice.dot.setVisible(false);
            notice.dot.setManaged(false);
        }
        refreshUnreadCount();
    }

    private void refreshUnreadCount() {
        int unread = 0;
        for (Notice notice : notices) {
            if (!notice.read) {
                unread++;
            }
        }
        ShellController shell = Navigator.shell();
        if (shell != null && !showingVideo) {
            shell.setSubtitle(unread == 0 ? "You are all caught up" : unread + " unread");
        }
        NotificationToasts.setUnread(unread);
    }

    private void showEmpty(String text) {
        emptyLabel.setText(text);
        emptyLabel.setVisible(true);
        emptyLabel.setManaged(true);
        earlierLabel.setVisible(false);
        earlierLabel.setManaged(false);
    }

    // ------------------------------------------------------------------ types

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

    private static String styleForTile(String type) {
        switch (type) {
            case "GIFT_COMPLETE":
            case "GIFT_READY":
            case "PRICE_CHANGED":
                return "tile-gold";
            case "PROGRESS":
            case "REQUEST_ACCEPTED":
                return "tile-mint";
            case "FRIEND_REQUEST":
                return "tile-lilac";
            default:
                return "tile-gold";
        }
    }

    private static String strokeFor(String type) {
        switch (type) {
            case "PROGRESS":
            case "REQUEST_ACCEPTED":
                return "mint-ico";
            case "FRIEND_REQUEST":
                return "lilac-ico";
            default:
                return "gold-ico";
        }
    }

    private static String iconFor(String type) {
        switch (type) {
            case "GIFT_COMPLETE":
            case "GIFT_READY":
                return "M20 12v9H4v-9M2 7h20v5H2zM12 22V7M12 7H7.5a2.5 2.5 0 0 1 0-5C11 2 12 7 12 7zM12 7h4.5a2.5 2.5 0 0 0 0-5C13 2 12 7 12 7z";
            case "PROGRESS":
                return "M22 7l-8.5 8.5-5-5L2 17M16 7h6v6";
            case "PRICE_CHANGED":
                return "M20.6 13.4l-7.2 7.2a2 2 0 0 1-2.8 0L2 12V2h10l8.6 8.6a2 2 0 0 1 0 2.8z";
            case "FRIEND_REQUEST":
                return "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z";
            case "REQUEST_ACCEPTED":
                return "M20 6L9 17l-5-5";
            default:
                return "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 8v5M12 16h.01";
        }
    }

    // ------------------------------------------------------------------ values

    private static String labelFor(LocalDateTime time) {
        if (time == null) {
            return "";
        }
        LocalDate day = time.toLocalDate();
        if (day.equals(LocalDate.now())) {
            return time.format(TIME);
        }
        if (day.equals(LocalDate.now().minusDays(1))) {
            return "Yesterday";
        }
        return time.format(DAY);
    }

    private static LocalDateTime timeOf(JsonObject json, String field) {
        String raw = textOf(json, field, "");
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw);
        } catch (DateTimeParseException notATime) {
            return null;
        }
    }

    private static String textOf(JsonObject json, String field, String fallback) {
        if (json == null || !json.has(field) || json.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return json.get(field).getAsString();
        } catch (RuntimeException notAString) {
            return fallback;
        }
    }

    private static int intOf(JsonObject json, String field, int fallback) {
        if (json == null || !json.has(field) || json.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return json.get(field).getAsInt();
        } catch (RuntimeException notANumber) {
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

    /** One notification, plus the pieces of its row we have to change later. */
    private static final class Notice {
        private final int id;
        private final String type;
        private final String message;
        private final LocalDateTime time;
        private final int wishId;
        private boolean read;
        private HBox row;
        private Region dot;

        private Notice(int id, String type, String message, LocalDateTime time, boolean read, int wishId) {
            this.id = id;
            this.type = type;
            this.message = message;
            this.time = time;
            this.read = read;
            this.wishId = wishId;
        }
    }
}
