package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** Draws the messages of the open chat, for C12 Chat and C13 Secret gift chat. */
class ChatMessages {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final String GIFT = "M4 8h16a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1h-16a1 1 0 0 1 -1 -1v-2a1 1 0 0 1 1 -1z "
            + "M12 8l0 13 M19 12v7a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-7 "
            + "M7.5 8a2.5 2.5 0 0 1 0 -5a4.8 8 0 0 1 4.5 5a4.8 8 0 0 1 4.5 -5a2.5 2.5 0 0 1 0 5";

    private final VBox box;
    private final ScrollPane scroll;
    // The line in the middle of an empty chat: loading, or no messages yet
    private final Label note;
    // Most chats load at once, so the loading line waits a little and doesn't blink
    private final PauseTransition slowLoad = new PauseTransition(Duration.millis(300));
    // The last day and sender drawn, so a new message knows if it needs a day line or a name
    private LocalDate lastDay;
    private Integer lastSender;

    ChatMessages(VBox box, ScrollPane scroll, Label note) {
        this.box = box;
        this.scroll = scroll;
        this.note = note;
        slowLoad.setOnFinished(e -> showNote("Loading messages..."));
        // Keep the newest message in view
        box.heightProperty().addListener((o, a, b) -> scroll.setVvalue(1.0));
    }

    void clear() {
        box.getChildren().clear();
        lastDay = null;
        lastSender = null;
        hideNote();
    }

    /** Empties the chat while its history is on the way. */
    void loading() {
        clear();
        slowLoad.playFromStart();
    }

    /** For a chat that loaded with no messages in it. */
    void showEmpty(String text) {
        if (box.getChildren().isEmpty()) {
            showNote(text);
        }
    }

    private void showNote(String text) {
        note.setText(text);
        note.setVisible(true);
    }

    private void hideNote() {
        slowLoad.stop();
        note.setVisible(false);
    }

    void toBottom() {
        Platform.runLater(() -> scroll.setVvalue(1.0));
    }

    /** One message. name and avatar are the sender's, and are not used for my own messages. */
    void add(int from, String name, String avatar, String text, LocalDateTime time) {
        dayLine(time.toLocalDate());
        boolean mine = Session.userId() != null && from == Session.userId();
        boolean firstOfRun = lastSender == null || lastSender != from;
        box.getChildren().add(mine ? myBubble(text, time) : theirBubble(name, avatar, text, time, firstOfRun));
        lastSender = from;
    }

    /** A line from the server in the middle, like "Mona chipped in EGP 420, now 60%". */
    void addSystem(String text, LocalDateTime time) {
        dayLine(time.toLocalDate());
        SVGPath gift = new SVGPath();
        gift.setContent(GIFT);
        gift.getStyleClass().add("ico");
        gift.setScaleX(0.5833);
        gift.setScaleY(0.5833);
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        HBox pill = new HBox(new Group(gift), label);
        pill.getStyleClass().add("system-line");
        pill.setMaxWidth(Region.USE_PREF_SIZE);
        HBox row = new HBox(pill);
        row.setAlignment(Pos.CENTER);
        box.getChildren().add(row);
        lastSender = null;
    }

    private void dayLine(LocalDate day) {
        hideNote();
        if (day.equals(lastDay)) {
            return;
        }
        Label label = new Label(dayText(day));
        label.getStyleClass().add("day-label");
        HBox line = new HBox(label);
        line.setAlignment(Pos.CENTER);
        box.getChildren().add(line);
        lastDay = day;
        lastSender = null;
    }

    private static String dayText(LocalDate day) {
        LocalDate today = LocalDate.now();
        if (day.equals(today)) {
            return "TODAY";
        }
        if (day.equals(today.minusDays(1))) {
            return "YESTERDAY";
        }
        return (day.getYear() == today.getYear() ? DAY : DAY_YEAR).format(day).toUpperCase(Locale.ENGLISH);
    }

    private Node theirBubble(String name, String avatar, String text, LocalDateTime time, boolean firstOfRun) {
        VBox column = new VBox(4);
        if (firstOfRun) {
            Label sender = new Label(ChatList.firstName(name));
            sender.getStyleClass().addAll("small", "xbold");
            column.getChildren().add(sender);
        }
        column.getChildren().addAll(bubble(text, false), timeLabel(time));

        Node left;
        if (firstOfRun) {
            left = ChatList.avatar(32, avatar, name);
        } else {
            Region space = new Region();
            space.setMinWidth(32);
            space.setPrefWidth(32);
            left = space;
        }
        HBox row = new HBox(10, left, column);
        row.setAlignment(Pos.TOP_LEFT);
        return row;
    }

    private Node myBubble(String text, LocalDateTime time) {
        VBox column = new VBox(4, bubble(text, true), timeLabel(time));
        column.setAlignment(Pos.CENTER_RIGHT);
        HBox row = new HBox(column);
        row.setAlignment(Pos.CENTER_RIGHT);
        return row;
    }

    private VBox bubble(String text, boolean mine) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        // About three quarters of the chat width, like the design
        label.maxWidthProperty().bind(scroll.widthProperty().multiply(0.7));
        VBox bubble = new VBox(label);
        bubble.getStyleClass().add("bubble");
        if (mine) {
            bubble.getStyleClass().add("bubble-me");
        }
        bubble.setMaxWidth(Region.USE_PREF_SIZE);
        return bubble;
    }

    private static Label timeLabel(LocalDateTime time) {
        Label label = new Label(HOUR.format(time));
        label.getStyleClass().addAll("muted", "tiny");
        return label;
    }

    static LocalDateTime time(JsonObject m) {
        return LocalDateTime.parse(m.get("time").getAsString());
    }

    /** True when the history has this live message already. */
    static boolean contains(List<JsonObject> history, JsonObject m) {
        for (JsonObject h : history) {
            if (h.get("from").getAsInt() == m.get("from").getAsInt()
                    && h.get("text").getAsString().equals(m.get("text").getAsString())
                    && time(h).equals(time(m))) {
                return true;
            }
        }
        return false;
    }
}
