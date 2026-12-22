package com.iwish.client.controller;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

/**
 * C13 Secret gift chat: friends plan one wish here and its owner never sees it.
 * The messages, the members and the progress come from GET_GIFT_CHAT, so the client keeps nothing.
 * The list on the left is the same as on C12, and a friend in it opens C12.
 */
public class GiftChatController {

    private static final int MAX_AVATARS = 4;
    // Below this the header drops its lock and the dark bar its first words, so the rest fits
    private static final double NARROW = 420;

    @FXML private VBox planList;
    @FXML private Label noPlans;
    @FXML private VBox threadList;
    @FXML private Label listLoading;
    @FXML private VBox noPlanBox;
    @FXML private Label noPlanTitle;
    @FXML private Label noPlanText;
    @FXML private Button seeFriendsButton;
    @FXML private VBox chatBox;
    @FXML private StackPane lockTile;
    @FXML private Label planTitle;
    @FXML private HBox memberAvatars;
    @FXML private Label memberNames;
    @FXML private Button chipInButton;
    @FXML private Label secretText;
    @FXML private Label progressText;
    @FXML private StackPane track;
    @FXML private Region fill;
    @FXML private ScrollPane messagesScroll;
    @FXML private VBox messages;
    @FXML private Label chatNote;
    @FXML private Label sendError;
    @FXML private TextField input;
    @FXML private Button sendButton;

    // Set by open(wishId), and by Chip in so its dialog comes back to the same plan
    private static Integer openNext;

    private ChatList list;
    private ChatMessages bubbles;
    private boolean listLoaded;
    private final List<JsonObject> early = new ArrayList<>();
    // The same object is given to the shell, so a reply can tell if this page is still on screen
    private final Consumer<JsonObject> pushHandler = this::onChatMessage;
    private boolean loadingHistory;
    private final BooleanProperty sending = new SimpleBooleanProperty();
    private final List<JsonObject> waiting = new ArrayList<>();
    // The members by user id, and the wish, from the last GET_GIFT_CHAT
    private final Map<Integer, JsonObject> members = new LinkedHashMap<>();
    private JsonObject wish;

    /** Opens C13 on the plan for this wish. JOIN_GIFT_CHAT has to be OK first. For C04 and C10. */
    public static void open(int wishId) {
        openNext = wishId;
        Navigator.show(Screen.C13_GIFTCHAT);
    }

    /** Chip in was left for another page, so C13 should not open on its plan later. */
    static void forgetPlan() {
        openNext = null;
    }

    @FXML
    private void initialize() {
        Integer wanted = openNext;
        openNext = null;
        list = new ChatList(planList, noPlans, threadList, id -> select(list.plan(id)), ChatController::open);
        bubbles = new ChatMessages(messages, messagesScroll, chatNote);

        // The shell gives this page every live chat message while it is on screen
        ShellController shell = Navigator.shell();
        if (shell != null) {
            shell.setChatPage(pushHandler);
        }

        input.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= ChatController.MAX_TEXT ? change : null));
        sendButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> sending.get() || input.getText().isBlank(), sending, input.textProperty()));

        chatBox.widthProperty().addListener((o, a, b) -> fitWidth());

        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (!onScreen()) {
                return;
            }
            show(listLoading, false);
            if (!reply.isOk()) {
                showNoPlan("Can't load your chats", "Check the connection and open Chats again.", false);
                return;
            }
            list.fill(reply.getData());
            ChatList.Row first = list.plan(wanted);
            // With no plan asked for, open the newest one
            if (first == null && wanted == null) {
                first = list.newestPlan();
            }
            if (first != null) {
                select(first);
            } else if (wanted != null) {
                showNoPlan("You are not in this plan", "Open the friend's wish and press the lock to join it.", true);
            } else {
                showNoPlan("No secret plans yet", "Open a friend's wish and press the lock to plan it in secret.", true);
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

    private void showNoPlan(String title, String text, boolean button) {
        noPlanTitle.setText(title);
        noPlanText.setText(text);
        show(seeFriendsButton, button);
        show(chatBox, false);
        show(noPlanBox, true);
    }

    // ---------- the open plan ----------

    private void select(ChatList.Row plan) {
        list.select(plan);

        show(noPlanBox, false);
        show(chatBox, true);
        planTitle.setText(plan.title());
        fitWidth();
        members.clear();
        wish = null;
        drawWish();
        input.clear();
        show(sendError, false);
        bubbles.loading();
        waiting.clear();
        loadingHistory = true;

        ServerConnection.get().send(Protocol.GET_GIFT_CHAT, wishId(plan), reply -> {
            if (!onScreen() || !isOpen(plan)) {
                return; // another plan was picked while this was on its way
            }
            loadingHistory = false;
            if (!reply.isOk()) {
                bubbles.clear();
                showSendError(reply);
                return;
            }
            takeWish(reply.getData());
            List<JsonObject> history = new ArrayList<>();
            for (JsonElement e : reply.getData().getAsJsonArray("messages")) {
                history.add(e.getAsJsonObject());
            }
            // A message sent just before this plan was picked may be drawn already, and the history has it too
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
            bubbles.showEmpty("No messages yet. Start planning the surprise!");
            bubbles.toBottom();
            input.requestFocus();
        });
    }

    private void fitWidth() {
        boolean narrow = chatBox.getWidth() > 0 && chatBox.getWidth() < NARROW;
        show(lockTile, !narrow);
        if (list.selected() != null) {
            String owner = ChatList.firstName(list.selected().ownerName).toUpperCase(Locale.ENGLISH);
            secretText.setText((narrow ? "" : "SECRET PLAN · ") + owner + " CAN'T SEE THIS CHAT");
        }
    }

    private static Map<String, Object> wishId(ChatList.Row plan) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("wish_id", plan.id);
        return data;
    }

    /** The list may have loaded again since, with new rows, so compare the wish. */
    private boolean isOpen(ChatList.Row plan) {
        return list.selected() != null && list.selected().id == plan.id;
    }

    private void draw(JsonObject m) {
        int from = m.get("from").getAsInt();
        String text = m.get("text").getAsString();
        LocalDateTime time = ChatMessages.time(m);
        if (from == 0) {
            bubbles.addSystem(text, time);
            return;
        }
        JsonObject member = members.get(from);
        String name = "Past member"; // the owner is not their friend anymore
        if (member != null) {
            name = member.get("full_name").getAsString();
        } else if (m.has("from_name")) {
            name = m.get("from_name").getAsString();
        }
        bubbles.add(from, name, member == null ? null : avatarOf(member), text, time);
    }

    /** After a system line: somebody joined or chipped in, so the members and the progress changed. */
    private void refreshWish() {
        ChatList.Row plan = list.selected();
        ServerConnection.get().send(Protocol.GET_GIFT_CHAT, wishId(plan), reply -> {
            if (onScreen() && isOpen(plan) && reply.isOk()) {
                takeWish(reply.getData());
            }
        });
    }

    private void takeWish(JsonObject data) {
        members.clear();
        for (JsonElement e : data.getAsJsonArray("members")) {
            JsonObject member = e.getAsJsonObject();
            members.put(member.get("id").getAsInt(), member);
        }
        wish = data.getAsJsonObject("wish");
        drawWish();
    }

    /** The members under the title, the progress in the dark bar, and Chip in until it is funded. */
    private void drawWish() {
        List<Node> avatars = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (JsonObject member : members.values()) {
            String name = member.get("full_name").getAsString();
            if (avatars.size() < MAX_AVATARS) {
                Circle ring = new Circle(12.5);
                ring.getStyleClass().add("ring");
                avatars.add(new StackPane(ring, ChatList.avatar(21, avatarOf(member), name)));
            }
            if (Session.userId() != null && member.get("id").getAsInt() == Session.userId()) {
                names.add(0, "You");
            } else {
                names.add(ChatList.firstName(name));
            }
        }
        memberAvatars.getChildren().setAll(avatars);
        memberNames.setText(namesText(names));

        boolean loaded = wish != null;
        boolean funded = loaded && "FUNDED".equals(wish.get("status").getAsString());
        int percent = loaded ? wish.get("percent").getAsInt() : 0;
        show(chipInButton, loaded && !funded);
        progressText.setText(!loaded ? "" : funded ? "Fully funded" : percent + "%");
        show(track, loaded && !funded);
        fill.maxWidthProperty().bind(track.widthProperty().multiply(percent / 100.0));
    }

    private static String namesText(List<String> names) {
        if (names.isEmpty()) {
            return "";
        }
        if (names.size() == 1) {
            return "Only you so far";
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    private static String avatarOf(JsonObject member) {
        return member.has("avatar") ? member.get("avatar").getAsString() : null;
    }

    @FXML
    private void chipIn() {
        if (wish == null) {
            return;
        }
        openNext = wish.get("id").getAsInt();
        ContributeController.show(openNext, ChatList.firstName(wish.get("owner_name").getAsString()),
                wish.get("name").getAsString(), amount("price"), amount("collected"), Screen.C13_GIFTCHAT);
    }

    private BigDecimal amount(String field) {
        return wish.get(field).getAsBigDecimal();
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
        Map<String, Object> data = wishId(to);
        data.put("text", text);
        ServerConnection.get().send(Protocol.SEND_GIFT_CHAT, data, reply -> {
            sending.set(false);
            if (!onScreen()) {
                return; // it was saved or not; the plan shows it next time it opens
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
            ChatList.Row row = list.plan(to.id);
            if (row != null) {
                list.sent(row, text, time);
            }
        });
    }

    private void showSendError(Message reply) {
        String code = reply.getCode() == null ? "" : reply.getCode();
        sendError.setText(switch (code) {
            case Protocol.NOT_MEMBER -> "You are not in this plan anymore.";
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
        boolean open = m.has("wish_id") && list.selected() != null
                && list.selected().id == m.get("wish_id").getAsInt();
        if (!open) {
            return;
        }
        if (loadingHistory) {
            waiting.add(m);
        } else {
            draw(m);
        }
        if (m.get("from").getAsInt() == 0) {
            refreshWish();
        }
    }

    private void reloadList() {
        ServerConnection.get().send(Protocol.GET_CHATS, null, reply -> {
            if (onScreen() && reply.isOk()) {
                list.fill(reply.getData());
            }
        });
    }

    // ---------- small helpers ----------

    @FXML
    private void seeFriends() {
        Navigator.show(Screen.C04_FRIENDS);
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
