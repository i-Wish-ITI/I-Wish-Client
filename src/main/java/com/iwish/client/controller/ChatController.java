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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * C12 Chat. The list comes from GET_CHATS and each chat from GET_CHAT_HISTORY,
 * so the client keeps nothing. Live messages come through the shell.
 * A secret plan in the list opens C13.
 */
public class ChatController {

    static final int MAX_TEXT = 500;

    @FXML private VBox planList;
    @FXML private Label noPlans;
    @FXML private VBox threadList;
    @FXML private Label listLoading;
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
    @FXML private Label chatNote;
    @FXML private Label sendError;
    @FXML private TextField input;
    @FXML private Button sendButton;

    // Set by open(friendId) just before C12 loads, read once in initialize
    private static Integer openNext;

    private ChatList list;
    private ChatMessages bubbles;
    // False until GET_CHATS answers: live messages wait in early until then
    private boolean listLoaded;
    private final List<JsonObject> early = new ArrayList<>();
    // The same object is given to the shell, so a reply can tell if this page is still on screen
    private final Consumer<JsonObject> pushHandler = this::onChatMessage;
    private boolean loadingHistory;
    private final BooleanProperty sending = new SimpleBooleanProperty();
    // Live messages for the open chat that came while its history was still on the way
    private final List<JsonObject> waiting = new ArrayList<>();

    /** Opens C12 on the chat with this friend. For C04 Friends and C10 Friend's wishes. */
    public static void open(int friendId) {
        openNext = friendId;
        Navigator.show(Screen.C12_CHAT);
    }

    @FXML
    private void initialize() {
        Integer wanted = openNext;
        openNext = null;
        list = new ChatList(planList, noPlans, threadList, GiftChatController::open, id -> select(list.friend(id)));
        bubbles = new ChatMessages(messages, messagesScroll, chatNote);

        // The shell gives this page every live chat message while it is on screen
        ShellController shell = Navigator.shell();
        if (shell != null) {
            shell.setChatPage(pushHandler);
        }

        input.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= MAX_TEXT ? change : null));
        sendButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> sending.get() || input.getText().isBlank(), sending, input.textProperty()));

        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (!onScreen()) {
                return;
            }
            show(listLoading, false);
            if (!reply.isOk()) {
                showNoFriends("Can't load your chats", "Check the connection and open Chats again.", false);
                return;
            }
            fillList(reply);
            ChatList.Row first = list.friend(wanted);
            // With no friend asked for, open the newest chat
            if (first == null && wanted == null) {
                first = list.newestFriend();
            }
            if (first != null) {
                select(first);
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
        list.fill(reply.getData());
        show(noFriends, false);
        if (!list.hasFriends()) {
            showNoFriends("No friends to chat with yet", "When a friend accepts your request, you can chat here.", true);
        }
    }

    private void showNoFriends(String title, String text, boolean button) {
        noFriendsTitle.setText(title);
        noFriendsText.setText(text);
        show(findFriendsButton, button);
        show(noFriends, true);
    }

    // ---------- the open chat ----------

    private void select(ChatList.Row c) {
        list.select(c);

        show(pickFriend, false);
        show(chatBox, true);
        Avatars.paint(friendAvatar, c.avatar, c.name);
        friendName.setText(c.name);
        show(onlineDot, c.online);
        onlineText.setText(c.online ? "Online" : "Offline");
        input.clear();
        input.setPromptText("Message " + ChatList.firstName(c.name) + "...");
        show(sendError, false);
        bubbles.loading();
        waiting.clear();
        loadingHistory = true;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("friend_id", c.id);
        ServerConnection.get().send(Protocol.GET_CHAT_HISTORY, data, reply -> {
            if (!onScreen() || !isOpen(c)) {
                return; // another friend was picked while this was on its way
            }
            loadingHistory = false;
            if (!reply.isOk()) {
                bubbles.clear();
                showSendError(reply);
                return;
            }
            List<JsonObject> history = new ArrayList<>();
            for (JsonElement e : reply.getData().getAsJsonArray("messages")) {
                history.add(e.getAsJsonObject());
            }
            // A message sent just before this chat was picked may be drawn already, and the history has it too
            bubbles.clear();
            for (JsonObject m : history) {
                draw(m);
            }
            // Live ones that came meanwhile, unless the history already had them
            for (JsonObject m : waiting) {
                if (!ChatMessages.contains(history, m)) {
                    draw(m);
                }
            }
            waiting.clear();
            bubbles.showEmpty("No messages yet. Say hi to " + ChatList.firstName(c.name) + "!");
            bubbles.toBottom();
            input.requestFocus();
        });
    }

    /** The list may have loaded again since, with new rows, so compare the friend. */
    private boolean isOpen(ChatList.Row c) {
        return list.selected() != null && list.selected().id == c.id;
    }

    private void draw(JsonObject m) {
        ChatList.Row friend = list.selected();
        bubbles.add(m.get("from").getAsInt(), friend.name, friend.avatar,
                m.get("text").getAsString(), ChatMessages.time(m));
    }

    // ---------- sending ----------

    @FXML
    private void send() {
        String text = input.getText().strip();
        ChatList.Row to = list.selected();
        if (text.isEmpty() || to == null || sending.get()) {
            return;
        }
        sending.set(true);
        show(sendError, false);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("friend_id", to.id);
        data.put("text", text);
        ServerConnection.get().send(Protocol.SEND_CHAT, data, reply -> {
            sending.set(false);
            if (!onScreen()) {
                return; // it was saved or not; the list shows it next time Chats opens
            }
            if (!reply.isOk()) {
                if (isOpen(to)) {
                    showSendError(reply); // the text stays in the box so it can be sent again
                }
                return;
            }
            LocalDateTime time = ChatMessages.time(reply.getData());
            if (isOpen(to)) {
                if (input.getText().strip().equals(text)) {
                    input.clear(); // unless the next message is being typed already
                }
                bubbles.add(Session.userId(), null, null, text, time);
            }
            ChatList.Row row = list.friend(to.id);
            if (row != null) {
                list.sent(row, text, time);
            }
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
        if (!list.live(m)) {
            reloadList(); // a new friend or plan: the new row needs its name and avatar
            return;
        }
        boolean plan = m.has("wish_id");
        if (!plan && list.selected() != null && list.selected().id == m.get("from").getAsInt()) {
            if (loadingHistory) {
                waiting.add(m);
            } else {
                draw(m);
            }
        }
    }

    private void reloadList() {
        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (onScreen() && reply.isOk()) {
                fillList(reply);
            }
        });
    }

    // ---------- small helpers ----------

    @FXML
    private void findFriends() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
