package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.FriendSummary;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

public class FriendsController {

    // The screen number this page was built with (see Navigator.stillOn)
    private final int page = Navigator.page();

    private static Integer selectedFriendId;

    @FXML private HBox errorBanner;
    @FXML private Label errorLabel;
    @FXML private HBox mainSplit;
    @FXML private VBox leftPane;
    @FXML private TextField filterField;
    @FXML private Button friendsTab;
    @FXML private Button requestsTab;
    @FXML private VBox friendsList;
    @FXML private VBox friendsEmpty;

    @FXML private VBox profileCard;
    @FXML private StackPane friendAvatar;
    @FXML private Label friendName;
    @FXML private Label onlineChip;
    @FXML private Label birthdayChip;
    @FXML private Label wishCountChip;
    @FXML private Button messageBtn;
    @FXML private Button secretPlansBtn;
    @FXML private Button removeFriendBtn;

    @FXML private Label wishListTitle;
    @FXML private VBox featuredWishCard;
    @FXML private Label featuredCategory;
    @FXML private Label featuredCountdown;
    @FXML private HBox wishListHeader;
    @FXML private ScrollPane friendsScroll;
    @FXML private Label featuredTitle;
    @FXML private Label featuredPrice;
    @FXML private Region featuredProgressFill;
    @FXML private Label featuredProgressText;
    @FXML private Label featuredContributorsText;
    @FXML private Button chipInBtn;
    @FXML private Button featuredGiftChatBtn;

    @FXML private VBox noWishesCard;
    @FXML private StackPane featuredMedia;
    @FXML private ImageView featuredImage;

    private final List<FriendSummary> allFriends = new ArrayList<>();
    private final List<HBox> rowNodes = new ArrayList<>();
    private int pendingCount = 0;
    private JsonObject featuredWish;
    private Consumer<Message> pushListener;
    private static final Map<String, Image> IMAGE_CACHE = new HashMap<>();

    @FXML
    private void initialize() {
        featuredImage.fitWidthProperty().bind(featuredMedia.widthProperty());
        featuredImage.setFitHeight(210);
        featuredImage.setPreserveRatio(false);
        mainSplit.widthProperty().addListener((obs, oldW, newW) -> {
            boolean compact = newW.doubleValue() < 640;
            leftPane.setMaxWidth(compact ? Double.MAX_VALUE : 350.0);
            leftPane.setPrefWidth(compact ? 0 : 310.0);
        });

        pushListener = this::onPush;
        ServerConnection.get().addPushListener(pushListener);
        friendsList.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null && pushListener != null) {
                ServerConnection.get().removePushListener(pushListener);
            }
        });

        loadRequestsCount();
        loadFriends();
    }

    private void onPush(Message msg) {
        runOnFx(() -> {
            if (Protocol.FRIENDS_CHANGED.equals(msg.getType())) {
                loadFriends();
                return;
            }
            if ("NOTIFY".equals(msg.getType())) {
                JsonObject data = safeData(msg.getData());
                String notifType = getString(data, "type", "");
                if ("FRIEND_REQUEST".equals(notifType) || "REQUEST_ACCEPTED".equals(notifType)) {
                    loadRequestsCount();
                    if ("REQUEST_ACCEPTED".equals(notifType)) {
                        loadFriends();
                    }
                }
            }
        });
    }

    private void loadRequestsCount() {
        ServerConnection.get().send(Protocol.GET_REQUESTS, null, reply -> runOnFx(() -> {
            if (!reply.isOk()) {
                if (!Protocol.NOT_SIGNED_IN.equals(reply.getCode())) {
                    showError(reply.getCode(), reply.getData());
                }
                return;
            }
            JsonObject data = safeData(reply.getData());
            JsonArray received = data.has("received") && data.get("received").isJsonArray()
                    ? data.get("received").getAsJsonArray() : new JsonArray();
            pendingCount = received.size();
            updateHeaderAndBadges();
        }));
    }

    private void loadFriends() {
        ServerConnection.get().send(Protocol.GET_FRIENDS, null, reply -> runOnFx(() -> {
            if (!reply.isOk()) {
                showError(reply.getCode(), reply.getData());
                return;
            }
            allFriends.clear();
            JsonObject data = safeData(reply.getData());
            JsonArray arr = data.has("friends") && data.get("friends").isJsonArray()
                    ? data.get("friends").getAsJsonArray() : new JsonArray();
            for (JsonElement el : arr) {
                if (el.isJsonObject()) {
                    allFriends.add(Protocol.GSON.fromJson(el, FriendSummary.class));
                }
            }
            if (selectedFriendId == null && !allFriends.isEmpty()) {
                selectedFriendId = allFriends.get(0).id;
            } else if (selectedFriendId != null && findFriend(selectedFriendId) == null) {
                selectedFriendId = allFriends.isEmpty() ? null : allFriends.get(0).id;
            }
            renderFriendsList();
            renderSelectedFriend();
            updateHeaderAndBadges();
        }));
    }

    private void updateHeaderAndBadges() {
        friendsTab.setText("Friends · " + allFriends.size());
        requestsTab.setText("Requests · " + pendingCount);
        if (Navigator.shell() != null && Navigator.stillOn(page)) {
            Navigator.shell().setBadge(Screen.C04_FRIENDS, pendingCount);
            String reqPart = pendingCount == 1 ? "1 request waiting" : pendingCount + " requests waiting";
            Navigator.shell().setSubtitle(allFriends.size() + " friends · " + reqPart);
        }
    }

    private void renderFriendsList() {
        String q = filterField.getText() == null ? "" : filterField.getText().strip().toLowerCase();
        friendsList.getChildren().clear();
        rowNodes.clear();

        List<FriendSummary> filtered = allFriends.stream()
                .filter(f -> q.isEmpty() || (f.fullName != null && f.fullName.toLowerCase().contains(q)))
                .toList();

        friendsEmpty.setVisible(filtered.isEmpty());
        friendsEmpty.setManaged(filtered.isEmpty());
        friendsScroll.setVisible(!filtered.isEmpty());
        friendsScroll.setManaged(!filtered.isEmpty());

        for (FriendSummary f : filtered) {
            HBox row = new HBox(12.0);
            row.getStyleClass().add("list-row");
            if (selectedFriendId != null && selectedFriendId == f.id) {
                row.getStyleClass().add("selected");
            }
            row.setAlignment(Pos.CENTER_LEFT);

            StackPane avatar = createAvatar(f.avatar, f.fullName, 38.0);
            VBox info = new VBox(2.0);
            Label name = new Label(f.fullName != null ? f.fullName : "Friend");
            name.getStyleClass().add("bold");

            String subtitle = formatFriendSubtitle(f);
            Label sub = new Label(subtitle);
            sub.getStyleClass().addAll("muted", "small");
            info.getChildren().addAll(name, sub);

            row.getChildren().addAll(avatar, info);
            row.setOnMouseClicked(e -> {
                selectedFriendId = f.id;
                renderFriendsList();
                renderSelectedFriend();
            });
            friendsList.getChildren().add(row);
            rowNodes.add(row);
        }
    }

    private void renderSelectedFriend() {
        FriendSummary f = selectedFriendId == null ? null : findFriend(selectedFriendId);
        boolean hasFriend = f != null;
        profileCard.setVisible(hasFriend);
        profileCard.setManaged(hasFriend);
        wishListHeader.setVisible(hasFriend);
        wishListHeader.setManaged(hasFriend);
        messageBtn.setDisable(!hasFriend);
        secretPlansBtn.setDisable(!hasFriend);
        removeFriendBtn.setDisable(!hasFriend);

        if (!hasFriend) {
            friendName.setText("No friend selected");
            wishListTitle.setText("Wish list");
            featuredWish = null;
            featuredWishCard.setVisible(false);
            featuredWishCard.setManaged(false);
            noWishesCard.setVisible(false);
            noWishesCard.setManaged(false);
            featuredImage.setImage(null);
            return;
        }

        Avatars.paint(friendAvatar, f.avatar, f.fullName);
        friendName.setText(f.fullName);
        onlineChip.setVisible(f.online);
        onlineChip.setManaged(f.online);

        String bday = formatBirthdayChip(f.birthday);
        birthdayChip.setVisible(bday != null);
        birthdayChip.setManaged(bday != null);
        if (bday != null) {
            birthdayChip.setText(bday);
        }

        wishCountChip.setText("Wish list");
        wishCountChip.setVisible(true);
        wishCountChip.setManaged(true);

        wishListTitle.setText(firstName(f.fullName) + "'s wish list");
        loadFeaturedWish(f.id);
    }

    private void loadFeaturedWish(int friendId) {
        ServerConnection.get().send(Protocol.GET_FRIEND_WISHES, Map.of("friend_id", friendId), reply -> runOnFx(() -> {
            if (!reply.isOk()) {
                featuredWish = null;
                featuredWishCard.setVisible(false);
                featuredWishCard.setManaged(false);
                noWishesCard.setVisible(true);
                noWishesCard.setManaged(true);
                if (!Protocol.NOT_FRIENDS.equals(reply.getCode())) {
                    showError(reply.getCode(), reply.getData());
                }
                return;
            }
            JsonObject data = safeData(reply.getData());
            JsonArray items = data.has("items") && data.get("items").isJsonArray()
                    ? data.get("items").getAsJsonArray() : new JsonArray();
            if (items.isEmpty()) {
                featuredWish = null;
                featuredWishCard.setVisible(false);
                featuredWishCard.setManaged(false);
                noWishesCard.setVisible(true);
                noWishesCard.setManaged(true);
                return;
            }
            featuredWish = items.get(0).getAsJsonObject();
            bindFeaturedWish(featuredWish);
        }));
    }

    private void bindFeaturedWish(JsonObject wish) {
        featuredWishCard.setVisible(true);
        featuredWishCard.setManaged(true);
        noWishesCard.setVisible(false);
        noWishesCard.setManaged(false);

        String imagePath = getString(wish, "image_path", "");
        loadFeaturedImage(imagePath);

        String category = getString(wish, "category", "Wish");
        String title = getString(wish, "name", "Untitled wish");
        double price = getDouble(wish, "price", 0);
        double collected = getDouble(wish, "collected", 0);
        int percent = getInt(wish, "percent", price > 0 ? (int) Math.round(collected * 100.0 / price) : 0);
        percent = Math.max(0, Math.min(100, percent));
        double remaining = Math.max(0, price - collected);

        int contributors = 0;
        if (wish.has("contributors") && wish.get("contributors").isJsonArray()) {
            contributors = wish.get("contributors").getAsJsonArray().size();
        }

        featuredCategory.setText(category);
        featuredTitle.setText(title);
        featuredPrice.setText("EGP " + formatMoney(price));
        featuredProgressText.setText(percent + "% · EGP " + formatMoney(remaining) + " to go");
        featuredContributorsText.setText(contributors + (contributors == 1 ? " friend" : " friends"));

        double ratio = Math.max(0.0, Math.min(1.0, percent / 100.0));
        featuredProgressFill.prefWidthProperty().unbind();
        featuredProgressFill.maxWidthProperty().unbind();
        if (featuredProgressFill.getParent() instanceof Region track) {
            featuredProgressFill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));
            featuredProgressFill.maxWidthProperty().bind(track.widthProperty().multiply(ratio));
        } else {
            featuredProgressFill.parentProperty().addListener((obs, oldP, newP) -> {
                if (newP instanceof Region track) {
                    featuredProgressFill.prefWidthProperty().unbind();
                    featuredProgressFill.maxWidthProperty().unbind();
                    featuredProgressFill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));
                    featuredProgressFill.maxWidthProperty().bind(track.widthProperty().multiply(ratio));
                }
            });
        }
    }

    private void loadFeaturedImage(String imagePath) {
        featuredImage.setImage(null);

        if (imagePath == null || imagePath.isBlank()) {
            return;
        }

        Image cached = IMAGE_CACHE.get(imagePath);
        if (cached != null) {
            featuredImage.setImage(cached);
            return;
        }

        ServerConnection.get().send(
                Protocol.GET_IMAGE,
                Map.of("image_path", imagePath),
                reply -> runOnFx(() -> {
                    if (featuredWish == null
                            || !imagePath.equals(getString(featuredWish, "image_path", ""))) {
                        return;
                    }

                    if (!reply.isOk()) {
                        return;
                    }

                    JsonObject data = safeData(reply.getData());
                    String base64 = getString(data, "bytes", "");

                    if (base64.isBlank()) {
                        return;
                    }

                    try {
                        byte[] bytes = Base64.getDecoder().decode(base64);
                        Image image = new Image(new ByteArrayInputStream(bytes));
                        if (!image.isError()) {
                            IMAGE_CACHE.put(imagePath, image);
                            featuredImage.setImage(image);
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                })
        );
    }

    @FXML
    private void removeFriend() {
        FriendSummary f = selectedFriendId == null ? null : findFriend(selectedFriendId);
        if (f == null) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Remove friend");
        confirm.setHeaderText("Remove " + f.fullName + "?");
        confirm.setContentText("You will no longer see each other's wish lists or chats.");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        ServerConnection.get().send(Protocol.REMOVE_FRIEND, Map.of("friend_id", f.id), reply -> runOnFx(() -> {
            if (!reply.isOk()) {
                showError(reply.getCode(), reply.getData());
                return;
            }
            if (selectedFriendId != null && selectedFriendId == f.id) {
                selectedFriendId = null;
            }
            dismissError();
            loadFriends();
        }));
    }

    @FXML
    private void filterChanged() {
        renderFriendsList();
    }

    @FXML
    private void showFriendsTab() {
        friendsTab.getStyleClass().add("segment-active");
        requestsTab.getStyleClass().remove("segment-active");
    }

    @FXML
    private void openRequests() {
        Navigator.show(Screen.C05_FRIENDREQUESTS);
    }

    @FXML
    private void addFriend() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }

    @FXML
    private void messageFriend() {
        FriendSummary f = selectedFriendId == null ? null : findFriend(selectedFriendId);
        if (f != null) {
            ChatController.open(f.id);
        } else {
            Navigator.show(Screen.C12_CHAT);
        }
    }

    @FXML
    private void openSecretPlans() {
        if (featuredWish != null && featuredWish.has("id") && !featuredWish.get("id").isJsonNull()) {
            int wishId = getInt(featuredWish, "id", 0);
            if (wishId > 0) {
                joinAndOpenGiftChat(wishId, secretPlansBtn);
                return;
            }
        }
        Navigator.show(Screen.C13_GIFTCHAT);
    }

    private void joinAndOpenGiftChat(int wishId, Button btn) {
        if (btn != null) {
            btn.setDisable(true);
        }
        ServerConnection.get().send(Protocol.JOIN_GIFT_CHAT, Map.of("wish_id", wishId), reply -> runOnFx(() -> {
            if (btn != null) {
                btn.setDisable(false);
            }
            if (!reply.isOk()) {
                showError(reply.getCode(), reply.getData());
                return;
            }
            dismissError();
            if (Navigator.stillOn(page)) { // still on Friends
                GiftChatController.open(wishId);
            }
        }));
    }

    @FXML
    private void seeAllWishes() {
        FriendSummary f = selectedFriendId == null ? null : findFriend(selectedFriendId);
        if (f != null) {
            FriendWishesController.setTargetFriendId(f.id);
        }
        Navigator.show(Screen.C10_FRIENDWISHES);
    }

    @FXML
    private void chipInFeatured() {
        if (featuredWish == null) {
            Navigator.show(Screen.C11_CONTRIBUTE);
            return;
        }
        FriendSummary f = selectedFriendId == null ? null : findFriend(selectedFriendId);
        String ownerName = f != null && f.fullName != null && !f.fullName.isBlank()
                ? f.fullName
                : "your friend";
        int wishId = getInt(featuredWish, "id", 0);
        String itemName = getString(featuredWish, "name", "Wish");
        String category = getString(featuredWish, "category", "");
        String imagePath = getString(featuredWish, "image_path", "");
        String noteText = getString(featuredWish, "note", "");
        double price = getDouble(featuredWish, "price", 0);
        double collected = getDouble(featuredWish, "collected", 0);

        ContributeController dialog = ContributeController.show(
                wishId,
                ownerName,
                itemName,
                BigDecimal.valueOf(price),
                BigDecimal.valueOf(collected),
                Screen.C04_FRIENDS
        );
        if (dialog != null) {
            dialog.setItemDetails(category, imagePath);
            if (!noteText.isBlank()) {
                dialog.setNote(noteText);
            }
        }
    }

    @FXML
    private void dismissError() {
        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
    }

    private void showError(String code, JsonObject data) {
        String text = switch (code == null ? "" : code) {
            case Protocol.NOT_FRIENDS -> "You are no longer friends with this user.";
            case Protocol.NOT_MEMBER -> "You can't join this secret gift chat.";
            case ServerConnection.NO_CONNECTION -> "Connection lost. Please check the server connection.";
            case ServerConnection.TIMEOUT -> "The server took too long to respond.";
            default -> "Action failed (" + (code == null ? Protocol.SERVER_ERROR : code) + ").";
        };
        if (data != null && data.has("message") && !data.get("message").isJsonNull()) {
            text = data.get("message").getAsString();
        }
        errorLabel.setText(text);
        errorBanner.setVisible(true);
        errorBanner.setManaged(true);
    }

    private FriendSummary findFriend(int id) {
        for (FriendSummary f : allFriends) {
            if (f.id == id) {
                return f;
            }
        }
        return null;
    }

    private static JsonObject safeData(JsonObject data) {
        return data == null ? new JsonObject() : data;
    }

    private static void runOnFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    private static StackPane createAvatar(String avatarId, String name, double size) {
        StackPane pane = new StackPane();
        pane.setMinSize(size, size);
        pane.setPrefSize(size, size);
        pane.setMaxSize(size, size);
        Circle circle = new Circle(size / 2.0);
        Label initial = new Label();
        initial.getStyleClass().add("avatar-initial");
        initial.setStyle("-fx-font-size: " + Math.round(size * 0.42) + "px;");
        pane.getChildren().addAll(circle, initial);
        Avatars.paint(pane, avatarId, name);
        return pane;
    }

    private static String formatFriendSubtitle(FriendSummary f) {
        String bday = formatBirthdayShort(f.birthday);
        return bday == null ? "Your friend" : bday + " · Your friend";
    }

    private static String formatBirthdayChip(LocalDate birthday) {
        String shortStr = formatBirthdayShort(birthday);
        return shortStr == null ? null : "Birthday " + shortStr;
    }

    private static String formatBirthdayShort(LocalDate birthday) {
        if (birthday == null) {
            return null;
        }
        LocalDate today = LocalDate.now();
        LocalDate next = birthday.withYear(today.getYear());
        if (next.isBefore(today)) {
            next = next.plusYears(1);
        }
        long days = ChronoUnit.DAYS.between(today, next);
        if (days == 0) {
            return "today";
        }
        if (days < 60) {
            return "in " + days + " days";
        }
        return "in " + Math.max(1, days / 30) + " months";
    }

    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "Friend";
        }
        return fullName.strip().split("\\s+")[0];
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
    }

    private static double getDouble(JsonObject obj, String key, double fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsDouble() : fallback;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : fallback;
    }

    private static String formatMoney(double amount) {
        if (amount == Math.rint(amount)) {
            return String.format(Locale.ENGLISH, "%,.0f", amount);
        }
        return String.format(Locale.ENGLISH, "%,.2f", amount);
    }
}