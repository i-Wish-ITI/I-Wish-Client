package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.NotificationToasts;
import com.iwish.client.util.Screen;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;

/**
 * C03 shell: the sidebar and top bar around every signed-in screen.
 * Navigator puts each screen's FXML in pageHost, so the screens never draw these themselves.
 */
public class ShellController {

    @FXML private HBox navHome;
    @FXML private HBox navMyWishes;
    @FXML private HBox navFriends;
    @FXML private HBox navChats;
    @FXML private HBox navAlerts;
    @FXML private StackPane friendsBadge;
    @FXML private StackPane chatsBadge;
    @FXML private StackPane alertsBadge;
    @FXML private Label friendsBadgeText;
    @FXML private Label chatsBadgeText;
    @FXML private Label alertsBadgeText;
    @FXML private StackPane meAvatar;
    @FXML private Label meName;
    @FXML private Label meEmail;
    @FXML private Label pageTitle;
    @FXML private Label pageSubtitle;
    @FXML private TextField search;
    @FXML private StackPane searchBox;
    @FXML private Button addWishButton;
    @FXML private StackPane pageHost;

    // What was typed in the top bar search, for the Find people screen (C06).
    // Not static: a new shell is made for every sign in, so it never reaches the next user.
    private String searchText = "";

    private final Map<HBox, Screen> navScreens = new LinkedHashMap<>();

    // Chat messages that came while their chat was not on screen, per friend id. Only this
    // session's live messages: the server keeps no read state for chats.
    private final Map<Integer, Integer> unreadChats = new HashMap<>();
    // The same for the secret gift chats, per wish id
    private final Map<Integer, Integer> unreadPlans = new HashMap<>();
    // The C12 or C13 page while it is on screen; it gets every CHAT_MESSAGE and GIFT_CHAT_MESSAGE
    private Consumer<JsonObject> chatPage;
    // One listener for the whole sign in, removed in dispose() when the shell is dropped
    private final Consumer<Message> chatListener = this::onPush;

    @FXML
    private void initialize() {
        navScreens.put(navHome, Screen.C03_HOME);
        navScreens.put(navMyWishes, Screen.C07_MYWISHES);
        navScreens.put(navFriends, Screen.C04_FRIENDS);
        navScreens.put(navChats, Screen.C12_CHAT);
        navScreens.put(navAlerts, Screen.C14_ALERTS);

        refreshMe();

        ServerConnection.get().addPushListener(chatListener);

        // Chats count live messages (countUnread)
        setBadge(Screen.C04_FRIENDS, 0);
        refreshRequestsBadge();
        setBadge(Screen.C12_CHAT, 0);
        setBadge(Screen.C14_ALERTS, Session.unread());
    }

    /** Called by Navigator when the shell is dropped (sign out, kick, lost connection). */
    public void dispose() {
        ServerConnection.get().removePushListener(chatListener);
        chatPage = null;
        NotificationToasts.setNotifyListener(null);
        // Takes the page out of the window, so its own clean up runs (push listeners, the video)
        pageHost.getChildren().clear();
    }

    /** Waiting friend requests on the Friends item, right after sign in and on each new one. */
    private void refreshRequestsBadge() {
        ServerConnection.get().send(Protocol.GET_REQUESTS, null, reply -> {
            if (!reply.isOk() || reply.getData() == null || !reply.getData().has("received")) {
                return;
            }
            setBadge(Screen.C04_FRIENDS, reply.getData().getAsJsonArray("received").size());
        });
    }

    private void onPush(Message m) {
        if (Protocol.NOTIFY.equals(m.getType()) && m.getData() != null && m.getData().has("type")) {
            String type = m.getData().get("type").getAsString();
            if ("FRIEND_REQUEST".equals(type) || "REQUEST_ACCEPTED".equals(type)) {
                refreshRequestsBadge();
            }
        }
        boolean chat = Protocol.CHAT_MESSAGE.equals(m.getType()) || Protocol.GIFT_CHAT_MESSAGE.equals(m.getType());
        if (!chat || m.getData() == null) {
            return;
        }
        if (chatPage != null) {
            chatPage.accept(m.getData()); // the page shows it or counts it itself
        } else {
            countUnread(m.getData());
        }
    }

    /** For C12 and C13: they get every live chat message while they are the page on screen. */
    public void setChatPage(Consumer<JsonObject> page) {
        chatPage = page;
    }

    /** True when this is the chat page on screen now. */
    public boolean isChatPage(Consumer<JsonObject> page) {
        return page != null && chatPage == page;
    }

    public int unreadChat(int friendId) {
        return unreadChats.getOrDefault(friendId, 0);
    }

    public int unreadPlan(int wishId) {
        return unreadPlans.getOrDefault(wishId, 0);
    }

    /** Counts a live message nobody is looking at. System lines (from 0) don't count. */
    public void countUnread(JsonObject m) {
        int from = m.get("from").getAsInt();
        if (m.has("wish_id")) {
            if (from != 0) {
                unreadPlans.merge(m.get("wish_id").getAsInt(), 1, Integer::sum);
            }
        } else {
            unreadChats.merge(from, 1, Integer::sum);
        }
        showUnread();
    }

    public void clearUnreadChat(int friendId) {
        unreadChats.remove(friendId);
        showUnread();
    }

    public void clearUnreadPlan(int wishId) {
        unreadPlans.remove(wishId);
        showUnread();
    }

    private void showUnread() {
        int count = 0;
        for (int n : unreadChats.values()) {
            count += n;
        }
        for (int n : unreadPlans.values()) {
            count += n;
        }
        setBadge(Screen.C12_CHAT, count);
    }

    /** Called by Navigator before the screen loads: title, subtitle and the lit sidebar item. */
    public void enter(Screen screen) {
        chatPage = null; // the next page sets it again if it is C12 or C13
        NotificationToasts.setNotifyListener(null); // Alerts sets it again when it loads
        if (screen != Screen.C11_CONTRIBUTE && screen != Screen.C13_GIFTCHAT) {
            GiftChatController.forgetPlan(); // only Chip in comes back to its plan
        }
        // C12 and C13 are one page in the design
        pageTitle.setText(screen == Screen.C13_GIFTCHAT ? Screen.C12_CHAT.title() : screen.title());
        setSubtitle(switch (screen) {
            case C03_HOME -> "What your friends are wishing for";
            case C16_PROFILE -> "Your account and this app's settings";
            case C12_CHAT, C13_GIFTCHAT -> "Plan surprises in secret, or just say hi";
            default -> "";
        });
        // Profile has no search and no Add a wish in the design
        boolean tools = screen != Screen.C16_PROFILE;
        for (Node n : new Node[] {searchBox, addWishButton}) {
            n.setVisible(tools);
            n.setManaged(tools);
        }
        Screen item = sidebarItemFor(screen);
        navScreens.forEach((nav, s) -> {
            nav.getStyleClass().remove("active");
            if (s == item) {
                nav.getStyleClass().add("active");
            }
        });
        if (screen != Screen.C06_FINDPEOPLE) {
            search.clear();
        }
    }

    /** Called by Navigator after the screen loaded: puts it in the page area. */
    public void setPage(Parent page) {
        pageHost.getChildren().setAll(page);
    }

    /** Name, email and avatar at the bottom of the sidebar, from Session. */
    public void refreshMe() {
        meName.setText(Session.fullName());
        meEmail.setText(Session.email());
        Avatars.paint(meAvatar, Session.avatar(), Session.fullName());
    }

    /** The grey line under the page title. Empty hides it. */
    public void setSubtitle(String text) {
        boolean show = text != null && !text.isEmpty();
        pageSubtitle.setText(show ? text : "");
        pageSubtitle.setVisible(show);
        pageSubtitle.setManaged(show);
    }

    /** The gold number on Friends (C04_FRIENDS), Chats (C12_CHAT) or Alerts (C14_ALERTS). 0 hides it. */
    public void setBadge(Screen item, int count) {
        StackPane badge;
        Label text;
        switch (item) {
            case C04_FRIENDS -> { badge = friendsBadge; text = friendsBadgeText; }
            case C12_CHAT -> { badge = chatsBadge; text = chatsBadgeText; }
            case C14_ALERTS -> { badge = alertsBadge; text = alertsBadgeText; }
            default -> throw new IllegalArgumentException("No badge on " + item);
        }
        text.setText(count > 99 ? "99+" : String.valueOf(count));
        badge.setVisible(count > 0);
    }

    /** For C06: Navigator.shell().searchText() */
    public String searchText() {
        return searchText;
    }

    // Screens that are not in the sidebar light up the item they belong to
    private static Screen sidebarItemFor(Screen screen) {
        return switch (screen) {
            case C05_FRIENDREQUESTS, C06_FINDPEOPLE, C10_FRIENDWISHES, C11_CONTRIBUTE -> Screen.C04_FRIENDS;
            case C08_WISHEDITOR, C09_DELETEWISH -> Screen.C07_MYWISHES;
            case C13_GIFTCHAT -> Screen.C12_CHAT;
            case C15_CONGRATSVIDEO -> Screen.C14_ALERTS;
            default -> screen;
        };
    }

    @FXML
    private void navClicked(MouseEvent e) {
        Navigator.show(navScreens.get((HBox) e.getSource()));
    }

    @FXML
    private void navKey(KeyEvent e) {
        if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
            Navigator.show(navScreens.get((HBox) e.getSource()));
        }
    }

    @FXML
    private void search() {
        searchText = search.getText().strip();
        Navigator.show(Screen.C06_FINDPEOPLE);
    }

    @FXML
    private void addWish() {
        Navigator.show(Screen.C08_WISHEDITOR);
    }

    @FXML
    private void openProfile() {
        Navigator.show(Screen.C16_PROFILE);
    }

    /** The sidebar button and the C16 Sign out button. */
    @FXML
    public void signOut() {
        // The server ends the session and keeps the connection, so Sign in can reuse it.
        // The line is written before we move on, so the server reads it before any next LOGIN.
        ServerConnection.get().request(Protocol.LOGOUT, null);
        Session.clear();
        Navigator.show(Screen.C01_SIGNIN);
    }
}
