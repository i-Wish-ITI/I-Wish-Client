package com.iwish.client.controller;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

/**
 * The list on the left of C12 Chat and C13 Secret gift chat: the secret plans, then the friends.
 * It is filled from GET_CHATS, newest first, and live messages move their row to the top.
 */
class ChatList {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final String LOCK = "M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6z "
            + "M11 16a1 1 0 1 0 2 0a1 1 0 0 0 -2 0 M8 11v-4a4 4 0 1 1 8 0v4";

    /** One row: a friend, or a secret plan (then id is the wish id and name the item). */
    static class Row {
        boolean plan;
        int id;
        String name;
        String ownerName; // plans only
        String avatar;    // friends only
        boolean online;   // friends only
        Integer lastFrom;
        String lastFromName; // plans only
        String lastText;
        LocalDateTime lastTime;

        String title() {
            return plan ? name + " for " + firstName(ownerName) : name;
        }
    }

    private final VBox planBox;
    private final Node noPlans;
    private final VBox friendBox;
    private final IntConsumer openPlan;
    private final IntConsumer openFriend;

    private final List<Row> plans = new ArrayList<>();
    private final List<Row> friends = new ArrayList<>();
    private Row selected;

    ChatList(VBox planBox, Node noPlans, VBox friendBox, IntConsumer openPlan, IntConsumer openFriend) {
        this.planBox = planBox;
        this.noPlans = noPlans;
        this.friendBox = friendBox;
        this.openPlan = openPlan;
        this.openFriend = openFriend;
    }

    /** Takes a GET_CHATS reply. The open chat stays open if it is still in the list. */
    void fill(JsonObject data) {
        Row open = selected;
        plans.clear();
        friends.clear();
        if (data.has("gift_chats")) {
            for (JsonElement e : data.getAsJsonArray("gift_chats")) {
                plans.add(row(e.getAsJsonObject(), true));
            }
        }
        for (JsonElement e : data.getAsJsonArray("chats")) {
            friends.add(row(e.getAsJsonObject(), false));
        }
        if (open != null) {
            Row again = open.plan ? plan(open.id) : friend(open.id);
            selected = again == null ? open : again;
        }
        render();
    }

    private static Row row(JsonObject o, boolean plan) {
        Row r = new Row();
        r.plan = plan;
        r.id = o.get(plan ? "wish_id" : "friend_id").getAsInt();
        r.name = o.get(plan ? "name" : "full_name").getAsString();
        r.ownerName = text(o, "owner_name");
        r.avatar = text(o, "avatar");
        r.online = o.has("online") && o.get("online").getAsBoolean();
        if (o.has("last_time")) {
            r.lastFrom = o.get("last_from").getAsInt();
            r.lastFromName = text(o, "last_from_name");
            r.lastText = o.get("last_text").getAsString();
            r.lastTime = LocalDateTime.parse(o.get("last_time").getAsString());
        }
        return r;
    }

    private static String text(JsonObject o, String field) {
        return o.has(field) && !o.get(field).isJsonNull() ? o.get(field).getAsString() : null;
    }

    boolean hasFriends() {
        return !friends.isEmpty();
    }

    Row friend(Integer friendId) {
        return find(friends, friendId);
    }

    Row plan(Integer wishId) {
        return find(plans, wishId);
    }

    private static Row find(List<Row> rows, Integer id) {
        for (Row r : rows) {
            if (id != null && r.id == id) {
                return r;
            }
        }
        return null;
    }

    /** The friend you wrote with last, or null when there are no messages yet. */
    Row newestFriend() {
        return friends.isEmpty() || friends.get(0).lastTime == null ? null : friends.get(0);
    }

    Row newestPlan() {
        return plans.isEmpty() ? null : plans.get(0);
    }

    Row selected() {
        return selected;
    }

    void select(Row r) {
        selected = r;
        ShellController shell = Navigator.shell();
        if (shell != null) {
            if (r.plan) {
                shell.clearUnreadPlan(r.id);
            } else {
                shell.clearUnreadChat(r.id);
            }
        }
        render();
    }

    /** Puts a message of mine on its row, after the server saved it. */
    void sent(Row r, String text, LocalDateTime time) {
        update(r, Session.userId(), null, text, time);
        render();
    }

    /**
     * Puts a live message on its row, and counts it as unread unless its chat is open.
     * False when the list has no row for it yet (a new friend or plan), so it has to load again.
     */
    boolean live(JsonObject m) {
        boolean plan = m.has("wish_id");
        Row r = plan ? plan(m.get("wish_id").getAsInt()) : friend(m.get("from").getAsInt());
        if (r == null || r != selected) {
            ShellController shell = Navigator.shell();
            if (shell != null) {
                shell.countUnread(m);
            }
        }
        if (r == null) {
            return false;
        }
        update(r, m.get("from").getAsInt(), text(m, "from_name"), m.get("text").getAsString(), ChatMessages.time(m));
        render();
        return true;
    }

    private void update(Row r, Integer from, String fromName, String text, LocalDateTime time) {
        r.lastFrom = from;
        r.lastFromName = fromName;
        r.lastText = text;
        r.lastTime = time;
        List<Row> rows = r.plan ? plans : friends;
        if (rows.remove(r)) {
            rows.add(0, r);
        }
    }

    // ---------- drawing ----------

    void render() {
        draw(planBox, plans);
        draw(friendBox, friends);
        noPlans.setVisible(plans.isEmpty());
        noPlans.setManaged(plans.isEmpty());
    }

    private void draw(VBox box, List<Row> rows) {
        List<Node> nodes = new ArrayList<>();
        for (Row r : rows) {
            nodes.add(node(r));
        }
        box.getChildren().setAll(nodes);
    }

    private HBox node(Row r) {
        HBox row = new HBox();
        row.getStyleClass().add("list-row");
        if (r == selected) {
            row.getStyleClass().add("selected");
        }
        row.setFocusTraversable(true);
        row.setOnMouseClicked(e -> open(r));
        row.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                open(r);
            }
        });

        Label name = new Label(r.title());
        name.getStyleClass().add("bold");
        name.setMinWidth(0);
        if (r.plan) {
            // Two lines for a long item, so you can always read who it is for
            name.setWrapText(true);
            name.setMinHeight(Region.USE_PREF_SIZE);
        }
        Label preview = new Label(preview(r));
        preview.getStyleClass().addAll("muted", "small");
        preview.setMinWidth(0);
        VBox texts = new VBox(2, name, preview);
        texts.setMinWidth(0);
        HBox.setHgrow(texts, Priority.ALWAYS);

        Label time = new Label(r.lastTime == null ? "" : listTime(r.lastTime));
        time.getStyleClass().addAll("muted", "tiny");
        time.setMinWidth(Region.USE_PREF_SIZE);
        VBox side = new VBox(6, time);
        side.setAlignment(Pos.TOP_RIGHT);
        side.setMinWidth(Region.USE_PREF_SIZE);
        int unread = unread(r);
        if (unread > 0) {
            Label count = new Label(unread > 99 ? "99+" : String.valueOf(unread));
            count.getStyleClass().add("badge-text");
            StackPane badge = new StackPane(count);
            badge.getStyleClass().add("badge");
            badge.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            side.getChildren().add(badge);
        }

        row.getChildren().addAll(r.plan ? lockTile() : avatar(42, r.avatar, r.name), texts, side);
        return row;
    }

    private void open(Row r) {
        (r.plan ? openPlan : openFriend).accept(r.id);
    }

    private static String preview(Row r) {
        if (r.lastText == null) {
            return r.plan ? "Nothing planned yet" : "Say hi to " + firstName(r.name);
        }
        String text = r.lastText.replace('\n', ' ');
        if (r.lastFrom != null && r.lastFrom.equals(Session.userId())) {
            return "You: " + text;
        }
        if (!r.plan) {
            return firstName(r.name) + ": " + text;
        }
        return r.lastFromName == null ? text : firstName(r.lastFromName) + ": " + text; // no name: a system line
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

    private static int unread(Row r) {
        ShellController shell = Navigator.shell();
        if (shell == null) {
            return 0;
        }
        return r.plan ? shell.unreadPlan(r.id) : shell.unreadChat(r.id);
    }

    private static StackPane lockTile() {
        SVGPath lock = new SVGPath();
        lock.setContent(LOCK);
        lock.getStyleClass().addAll("ico", "gold-ico");
        lock.setScaleX(0.8333);
        lock.setScaleY(0.8333);
        StackPane tile = new StackPane(new Group(lock));
        tile.getStyleClass().addAll("tile", "tile-42", "tile-gold");
        return tile;
    }

    /** A round avatar of that size: the colour of the avatar id and the first letter of the name. */
    static StackPane avatar(double size, String avatarId, String name) {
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

    static String firstName(String name) {
        String n = name == null ? "" : name.strip();
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }
}
