package com.iwish.client.controller;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

/**
 * C12 Chat. The friends list comes from GET_CHATS and each chat from GET_CHAT_HISTORY,
 * so the client keeps nothing. Live messages (CHAT_MESSAGE) come through the shell.
 */
public class ChatController {

    static final int MAX_TEXT = 500;

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    @FXML private VBox threadList;
    @FXML private VBox noFriends;
    @FXML private Label noFriendsTitle;
    @FXML private Label noFriendsText;
    @FXML private Button findFriendsButton;
    @FXML private VBox pickFriend;
    @FXML private VBox chatBox;
    @FXML private StackPane friendAvatar;
    @FXML private Label friendName;
    @FXML private Region onlineDot;
    @FXML private Label onlineText;
    @FXML private ScrollPane messagesScroll;
    @FXML private VBox messages;
    @FXML private Label sendError;
    @FXML private TextField input;
    @FXML private Button sendButton;

    // Set by open(friendId) just before C12 loads, read once in initialize
    private static Integer openNext;

    /** One row of the friends list. */
    static class Chat {
        int friendId;
        String name;
        String avatar;
        boolean online;
        Integer lastFrom;
        String lastText;
        LocalDateTime lastTime;
    }

    private final List<Chat> chats = new ArrayList<>();
    // False until GET_CHATS answers: live messages wait in early until then
    private boolean listLoaded;
    private final List<JsonObject> early = new ArrayList<>();
    // The same object is given to the shell, so a reply can tell if this page is still on screen
    private final Consumer<JsonObject> pushHandler = this::onChatMessage;
    private Chat selected;
    private boolean loadingHistory;
    private boolean sending;
    // Live messages for the open chat that came while its history was still on the way
    private final List<JsonObject> waiting = new ArrayList<>();
    // The last day and sender drawn, so a new message knows if it needs a day line or a name
    private LocalDate lastDay;
    private Integer lastSender;

    /** Opens C12 on the chat with this friend. For C04 Friends and C10 Friend's wishes. */
    public static void open(int friendId) {
        openNext = friendId;
        Navigator.show(Screen.C12_CHAT);
    }

    @FXML
    private void initialize() {
        Integer wanted = openNext;
        openNext = null;

        // The shell gives this page every CHAT_MESSAGE while it is on screen
        ShellController shell = Navigator.shell();
        if (shell != null) {
            shell.setChatPage(pushHandler);
        }

        input.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= MAX_TEXT ? change : null));
        sendButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> input.getText().isBlank(), input.textProperty()));
        // Keep the newest message in view
        messages.heightProperty().addListener((o, a, b) -> messagesScroll.setVvalue(1.0));

        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (!onScreen()) {
                return;
            }
            if (!reply.isOk()) {
                showNoFriends("Can't load your chats", "Check the connection and open Chats again.", false);
                return;
            }
            fillList(reply);
            Chat first = find(wanted);
            // With no friend asked for, open the newest chat (the list is newest first)
            if (first == null && wanted == null && !chats.isEmpty() && chats.get(0).lastTime != null) {
                first = chats.get(0);
            }
            if (first != null) {
                select(first);
            } else {
                renderList();
            }
            listLoaded = true;
            for (JsonObject m : early) {
                onChatMessage(m);
            }
            early.clear();
        });
    }

    /** True while this page is the one on screen. Replies for a page that was left do nothing. */
    private boolean onScreen() {
        ShellController shell = Navigator.shell();
        return shell != null && shell.isChatPage(pushHandler);
    }

    private void fillList(Message reply) {
        chats.clear();
        for (JsonElement e : reply.getData().getAsJsonArray("chats")) {
            chats.add(chatFrom(e.getAsJsonObject()));
        }
        show(noFriends, false);
        if (chats.isEmpty()) {
            showNoFriends("No friends to chat with yet", "When a friend accepts your request, you can chat here.", true);
        }
    }

    private Chat find(Integer friendId) {
        for (Chat c : chats) {
            if (friendId != null && c.friendId == friendId) {
                return c;
            }
        }
        return null;
    }

    private static Chat chatFrom(JsonObject o) {
        Chat c = new Chat();
        c.friendId = o.get("friend_id").getAsInt();
        c.name = o.get("full_name").getAsString();
        c.avatar = o.has("avatar") ? o.get("avatar").getAsString() : null;
        c.online = o.has("online") && o.get("online").getAsBoolean();
        if (o.has("last_time")) {
            c.lastFrom = o.get("last_from").getAsInt();
            c.lastText = o.get("last_text").getAsString();
            c.lastTime = LocalDateTime.parse(o.get("last_time").getAsString());
        }
        return c;
    }

    private void showNoFriends(String title, String text, boolean button) {
        noFriendsTitle.setText(title);
        noFriendsText.setText(text);
        show(findFriendsButton, button);
        show(noFriends, true);
    }

    // ---------- the friends list ----------

    private void renderList() {
        List<Node> rows = new ArrayList<>();
        for (Chat c : chats) {
            rows.add(row(c));
        }
        threadList.getChildren().setAll(rows);
    }

    private HBox row(Chat c) {
        HBox row = new HBox();
        row.getStyleClass().add("list-row");
        if (c == selected) {
            row.getStyleClass().add("selected");
        }
        row.setFocusTraversable(true);
        row.setOnMouseClicked(e -> select(c));
        row.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                select(c);
            }
        });

        Label name = new Label(c.name);
        name.getStyleClass().add("bold");
        name.setMinWidth(0);
        Label preview = new Label(preview(c));
        preview.getStyleClass().addAll("muted", "small");
        preview.setMinWidth(0);
        VBox texts = new VBox(2, name, preview);
        texts.setMinWidth(0);
        HBox.setHgrow(texts, Priority.ALWAYS);

        Label time = new Label(c.lastTime == null ? "" : listTime(c.lastTime));
        time.getStyleClass().addAll("muted", "tiny");
        time.setMinWidth(Region.USE_PREF_SIZE);
        VBox side = new VBox(6, time);
        side.setAlignment(Pos.TOP_RIGHT);
        side.setMinWidth(Region.USE_PREF_SIZE);
        int unread = unread(c.friendId);
        if (unread > 0) {
            Label count = new Label(unread > 99 ? "99+" : String.valueOf(unread));
            count.getStyleClass().add("badge-text");
            StackPane badge = new StackPane(count);
            badge.getStyleClass().add("badge");
            badge.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            side.getChildren().add(badge);
        }

        row.getChildren().addAll(avatar(42, c.avatar, c.name), texts, side);
        return row;
    }

    private static String preview(Chat c) {
        if (c.lastText == null) {
            return "Say hi to " + firstName(c.name);
        }
        String who = c.lastFrom != null && c.lastFrom.equals(Session.userId()) ? "You" : firstName(c.name);
        return who + ": " + c.lastText.replace('\n', ' ');
    }

    private static String listTime(LocalDateTime t) {
        LocalDate today = LocalDate.now();
        if (t.toLocalDate().equals(today)) {
            return HOUR.format(t);
        }
        if (t.toLocalDate().equals(today.minusDays(1))) {
            return "Yesterday";
        }
        return SHORT_DAY.format(t);
    }

    private static int unread(int friendId) {
        ShellController shell = Navigator.shell();
        return shell == null ? 0 : shell.unreadChat(friendId);
    }

    // ---------- the open chat ----------

    private void select(Chat c) {
        selected = c;
        ShellController shell = Navigator.shell();
        if (shell != null) {
            shell.clearUnreadChat(c.friendId);
        }
        renderList();

        show(pickFriend, false);
        show(chatBox, true);
        Avatars.paint(friendAvatar, c.avatar, c.name);
        friendName.setText(c.name);
        show(onlineDot, c.online);
        onlineText.setText(c.online ? "Online" : "Offline");
        input.clear();
        input.setPromptText("Message " + firstName(c.name) + "...");
        show(sendError, false);
        messages.getChildren().clear();
        lastDay = null;
        lastSender = null;
        waiting.clear();
        loadingHistory = true;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("friend_id", c.friendId);
        ServerConnection.get().send(Protocol.GET_CHAT_HISTORY, data, reply -> {
            if (!onScreen() || selected != c) {
                return; // another friend was picked while this was on its way
            }
            loadingHistory = false;
            if (!reply.isOk()) {
                showSendError(reply);
                return;
            }
            List<JsonObject> history = new ArrayList<>();
            for (JsonElement e : reply.getData().getAsJsonArray("messages")) {
                history.add(e.getAsJsonObject());
            }
            // A message sent just before this chat was picked may be drawn already, and the history has it too
            messages.getChildren().clear();
            lastDay = null;
            lastSender = null;
            for (JsonObject m : history) {
                addMessage(m.get("from").getAsInt(), m.get("text").getAsString(), time(m));
            }
            // Live ones that came meanwhile, unless the history already had them
            for (JsonObject m : waiting) {
                if (!contains(history, m)) {
                    addMessage(m.get("from").getAsInt(), m.get("text").getAsString(), time(m));
                }
            }
            waiting.clear();
            Platform.runLater(() -> messagesScroll.setVvalue(1.0));
            input.requestFocus();
        });
    }

    private static boolean contains(List<JsonObject> history, JsonObject m) {
        for (JsonObject h : history) {
            if (h.get("from").getAsInt() == m.get("from").getAsInt()
                    && h.get("text").getAsString().equals(m.get("text").getAsString())
                    && time(h).equals(time(m))) {
                return true;
            }
        }
        return false;
    }

    private static LocalDateTime time(JsonObject m) {
        return LocalDateTime.parse(m.get("time").getAsString());
    }

    private void addMessage(int from, String text, LocalDateTime time) {
        LocalDate day = time.toLocalDate();
        if (!day.equals(lastDay)) {
            Label label = new Label(dayText(day));
            label.getStyleClass().add("day-label");
            HBox line = new HBox(label);
            line.setAlignment(Pos.CENTER);
            messages.getChildren().add(line);
            lastDay = day;
            lastSender = null;
        }
        boolean mine = Session.userId() != null && from == Session.userId();
        boolean firstOfRun = lastSender == null || lastSender != from;
        messages.getChildren().add(mine ? myBubble(text, time) : theirBubble(text, time, firstOfRun));
        lastSender = from;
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

    private Node theirBubble(String text, LocalDateTime time, boolean firstOfRun) {
        VBox column = new VBox(4);
        if (firstOfRun) {
            Label sender = new Label(firstName(selected.name));
            sender.getStyleClass().addAll("small", "xbold");
            column.getChildren().add(sender);
        }
        column.getChildren().addAll(bubble(text, false), timeLabel(time));

        Node left;
        if (firstOfRun) {
            left = avatar(32, selected.avatar, selected.name);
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
        label.maxWidthProperty().bind(messagesScroll.widthProperty().multiply(0.7));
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

    // ---------- sending ----------

    @FXML
    private void send() {
        String text = input.getText().strip();
        if (text.isEmpty() || selected == null || sending) {
            return;
        }
        Chat to = selected;
        sending = true;
        show(sendError, false);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("friend_id", to.friendId);
        data.put("text", text);
        ServerConnection.get().send(Protocol.SEND_CHAT, data, reply -> {
            sending = false;
            if (!onScreen()) {
                return; // it was saved or not; the list shows it next time Chats opens
            }
            if (!reply.isOk()) {
                if (selected == to) {
                    showSendError(reply); // the text stays in the box so it can be sent again
                }
                return;
            }
            LocalDateTime time = LocalDateTime.parse(reply.getData().get("time").getAsString());
            to.lastFrom = Session.userId();
            to.lastText = text;
            to.lastTime = time;
            moveToTop(to);
            if (selected == to) {
                if (input.getText().strip().equals(text)) {
                    input.clear(); // unless the next message is being typed already
                }
                addMessage(Session.userId(), text, time);
            }
            renderList();
        });
    }

    private void showSendError(Message reply) {
        String code = reply.getCode() == null ? "" : reply.getCode();
        sendError.setText(switch (code) {
            case Protocol.NOT_FRIENDS -> "You are not friends anymore, so this chat is closed.";
            case Protocol.INVALID_DATA -> "A message is 1 to 500 characters.";
            case ServerConnection.NO_CONNECTION, ServerConnection.TIMEOUT -> "Can't reach the server. Try again.";
            default -> "The server could not do that. Try again.";
        });
        show(sendError, true);
    }

    // ---------- live messages, from the shell ----------

    private void onChatMessage(JsonObject m) {
        if (!listLoaded) {
            early.add(m); // the list is not here yet
            return;
        }
        int from = m.get("from").getAsInt();
        Chat chat = find(from);
        if (chat == null) {
            // A friend made after this page loaded: count it and load the list again,
            // so the new row has the real avatar and online state
            ShellController shell = Navigator.shell();
            if (shell != null) {
                shell.addUnreadChat(from);
            }
            reloadList();
            return;
        }
        chat.lastFrom = from;
        chat.lastText = m.get("text").getAsString();
        chat.lastTime = time(m);
        moveToTop(chat);

        if (chat == selected) {
            if (loadingHistory) {
                waiting.add(m);
            } else {
                addMessage(from, chat.lastText, chat.lastTime);
            }
        } else {
            ShellController shell = Navigator.shell();
            if (shell != null) {
                shell.addUnreadChat(from);
            }
        }
        renderList();
    }

    private void reloadList() {
        Integer keep = selected == null ? null : selected.friendId;
        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (!onScreen() || !reply.isOk()) {
                return;
            }
            fillList(reply);
            // The open chat stays open: point selected at its new row
            Chat open = find(keep);
            if (open != null) {
                selected = open;
            }
            renderList();
        });
    }

    private void moveToTop(Chat c) {
        chats.remove(c);
        chats.add(0, c);
    }

    // ---------- small helpers ----------

    @FXML
    private void findFriends() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }

    private static StackPane avatar(double size, String avatarId, String name) {
        Circle circle = new Circle(size / 2);
        Label initial = new Label();
        initial.getStyleClass().add("avatar-initial");
        initial.setStyle("-fx-font-size: " + Math.round(size * 0.42) + "px;");
        StackPane avatar = new StackPane(circle, initial);
        avatar.setMinSize(size, size);
        avatar.setPrefSize(size, size);
        avatar.setMaxSize(size, size);
        Avatars.paint(avatar, avatarId, name);
        return avatar;
    }

    private static String firstName(String name) {
        String n = name == null ? "" : name.strip();
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
