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
import com.iwish.client.util.ItemImages;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.application.Platform;
import javafx.scene.shape.Rectangle;

public class FriendWishesController {

    // The screen number this page was built with (see Navigator.stillOn)
    private final int page = Navigator.page();

    private static final String STATUS_OPEN = "OPEN";
    private static final String STATUS_FUNDED = "FUNDED";
    private int wishesRequestSeq = 0;
    private int friendRequestSeq = 0;
    private int renderGeneration = 0;

    private static Integer targetFriendId;
    private static Integer selectedWishId;
    private static final Map<String, Image> IMAGE_CACHE = new HashMap<>();

    public static void setTargetFriendId(Integer friendId) {
        targetFriendId = friendId;
    }

    public static Integer selectedWishId() {
        return selectedWishId;
    }

    @FXML private HBox errorBanner;
    @FXML private Label errorLabel;
    @FXML private StackPane friendAvatar;
    @FXML private Label friendName;
    @FXML private Label friendEmail;
    @FXML private Label birthdayChip;
    @FXML private Button chatBtn;
    @FXML private Label privacyNote;
    private static final double CARD_MIN_WIDTH = 270;

    @FXML private GridPane wishesGrid;
    @FXML private VBox emptyCard;
    @FXML private Label emptyTitle;
    @FXML private Label emptySubtitle;

    private FriendSummary friend;
    private Consumer<Message> pushListener;

    @FXML
    private void initialize() {
        wishesGrid.widthProperty().addListener((obs, oldW, newW) -> {
            if (columns(oldW.doubleValue()) != columns(newW.doubleValue())) {
                layOutCards();
            }
        });

        pushListener = this::onPush;
        ServerConnection.get().addPushListener(pushListener);
        wishesGrid.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null && pushListener != null) {
                ServerConnection.get().removePushListener(pushListener);
            }
        });

        loadFriendProfileThenWishes();
    }

    private void onPush(Message msg) {
        if (Protocol.FRIENDS_CHANGED.equals(msg.getType())) {
            loadFriendProfileThenWishes();
            return;
        }

        if ("NOTIFY".equals(msg.getType())) {
            JsonObject data = safeData(msg.getData());
            String notifType = getString(data, "type", "");

            if ("PROGRESS".equals(notifType)
                    || "PRICE_CHANGED".equals(notifType)
                    || "GIFT_COMPLETE".equals(notifType)) {
                loadWishes();
            }
        }
    }

    private void loadFriendProfileThenWishes() {
        int seq = ++friendRequestSeq;

        ServerConnection.get().send(Protocol.GET_FRIENDS, null, reply -> {
            if (seq != friendRequestSeq) {
                return;
            }

            friend = null;

            if (reply.isOk()) {
                JsonObject data = safeData(reply.getData());

                JsonArray arr = data.has("friends") && data.get("friends").isJsonArray()
                        ? data.get("friends").getAsJsonArray()
                        : new JsonArray();

                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) {
                        continue;
                    }

                    FriendSummary f = Protocol.GSON.fromJson(el, FriendSummary.class);

                    if (targetFriendId != null && f.id == targetFriendId) {
                        friend = f;
                        break;
                    }
                }
            }

            renderFriendHeader();
            loadWishes();
        });
    }

    private void renderFriendHeader() {
        if (friend == null) {
            friendName.setText("Friend");
            friendEmail.setText("i-Wish member");

            birthdayChip.setVisible(false);
            birthdayChip.setManaged(false);

            chatBtn.setText("Chat");

            privacyNote.setText(
                    "Your friend never sees who chipped in or the secret chats. "
                            + "Fully funded wishes take no more money."
            );
            return;
        }

        Avatars.paint(friendAvatar, friend.avatar, friend.fullName);

        friendName.setText(friend.fullName);
        friendEmail.setText("i-Wish member");

        chatBtn.setText("Chat with " + firstName(friend.fullName));

        privacyNote.setText(
                firstName(friend.fullName)
                        + " never sees who chipped in or the secret chats. "
                        + "Fully funded wishes take no more money."
        );

        String bday = formatBirthdayChip(friend.birthday);

        birthdayChip.setVisible(bday != null);
        birthdayChip.setManaged(bday != null);

        if (bday != null) {
            birthdayChip.setText(bday);
        }
    }

    private void loadWishes() {
        int seq = ++wishesRequestSeq;

        if (targetFriendId == null) {
            showEmpty(
                    "No friend selected",
                    "Go back to Friends and pick someone to view their wishes."
            );
            return;
        }

        ServerConnection.get().send(
                Protocol.GET_FRIEND_WISHES,
                Map.of("friend_id", targetFriendId),
                reply -> {
                    if (seq != wishesRequestSeq) {
                        return;
                    }

                    if (!reply.isOk()) {
                        if (Protocol.NOT_FRIENDS.equals(reply.getCode())) {
                            dismissError();
                            showEmpty(
                                    "Not friends anymore",
                                    "You are no longer friends with this user."
                            );
                        } else {
                            showError(reply.getCode(), reply.getData());
                            showEmpty(
                                    "Couldn't load wishes",
                                    "Please try again in a moment."
                            );
                        }
                        return;
                    }

                    dismissError();

                    JsonObject data = safeData(reply.getData());

                    JsonArray items = data.has("items")
                            && data.get("items").isJsonArray()
                            ? data.get("items").getAsJsonArray()
                            : new JsonArray();

                    int openCount = 0;

                    for (JsonElement el : items) {
                        if (!el.isJsonObject()) {
                            continue;
                        }

                        String status = getString(
                                el.getAsJsonObject(),
                                "status",
                                STATUS_OPEN
                        );

                        if (!STATUS_FUNDED.equals(status)) {
                            openCount++;
                        }
                    }

                    if (Navigator.shell() != null && Navigator.stillOn(page)) {
                        String bdayPart = friend != null
                                && formatBirthdayChip(friend.birthday) != null
                                ? formatBirthdayChip(friend.birthday) + " · "
                                : "";

                        Navigator.shell().setSubtitle(
                                bdayPart + items.size()
                                        + (items.size() == 1 ? " wish, " : " wishes, ") + openCount + " still open"
                        );
                    }

                    renderWishes(items);
                }
        );
    }

    private void renderWishes(JsonArray items) {
        renderGeneration++;
        final int gen = renderGeneration;
        wishesGrid.getChildren().clear();
        wishesGrid.setMinWidth(0.0);
        wishesGrid.setMaxWidth(Double.MAX_VALUE);

        if (items.size() == 0) {
            showEmpty("No wishes yet", "When this friend adds wishes, they will appear here.");
            return;
        }
        emptyCard.setVisible(false);
        emptyCard.setManaged(false);

        for (int i = 0; i < items.size(); i++) {
            JsonObject wish = items.get(i).getAsJsonObject();
            VBox card = buildWishCard(wish, gen);
            wishesGrid.getChildren().add(card);
        }
        layOutCards();
    }

    /** Puts the cards in as many equal columns as fit. */
    private void layOutCards() {
        int cols = columns(wishesGrid.getWidth());
        applyColumns(cols);
        for (int i = 0; i < wishesGrid.getChildren().size(); i++) {
            GridPane.setConstraints(wishesGrid.getChildren().get(i), i % cols, i / cols);
        }
    }

    private int columns(double width) {
        int fit = (int) ((width + wishesGrid.getHgap()) / (CARD_MIN_WIDTH + wishesGrid.getHgap()));
        return Math.max(1, Math.min(4, fit));
    }

    private VBox buildWishCard(JsonObject wish, int gen) {
        int wishId = getInt(wish, "id", 0);
        String name = getString(wish, "name", "Wish");
        String category = getString(wish, "category", "Wish");
        String imagePath = getString(wish, "image_path", "");
        String noteText = getString(wish, "note", "");
        String status = getString(wish, "status", STATUS_OPEN);
        double price = getDouble(wish, "price", 0);
        double collected = getDouble(wish, "collected", 0);
        int percent = getInt(
                wish,
                "percent",
                price > 0
                        ? (int) Math.round(collected * 100.0 / price)
                        : 0
        );

        percent = Math.max(0, Math.min(100, percent));

        double remaining = Math.max(0, price - collected);

        boolean funded = STATUS_FUNDED.equals(status)
                || (price > 0 && collected >= price);

        if (funded) {
            percent = 100;
        }

        int contributorsCount = 0;
        if (wish.has("contributors") && wish.get("contributors").isJsonArray()) {
            contributorsCount = wish.get("contributors").getAsJsonArray().size();
        }

        VBox card = new VBox(14.0);
        card.getStyleClass().addAll("card", "wish-card");
        card.setMinWidth(0.0);
        card.setMaxWidth(Double.MAX_VALUE);

        StackPane media = new StackPane();
        media.setMinSize(0.0, 200.0);
        media.setPrefSize(Region.USE_COMPUTED_SIZE, 200.0);
        media.setMaxSize(Double.MAX_VALUE, 200.0);
        media.getStyleClass().add("media-tint");

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(media.widthProperty());
        clip.heightProperty().bind(media.heightProperty());
        media.setClip(clip);

        ImageView imgView = new ImageView();
        ItemImages.fit(media, imgView);
        media.getChildren().add(imgView);
        loadImageIfNeeded(imagePath, imgView, gen);

        HBox topBadges = new HBox(8.0);
        topBadges.setPickOnBounds(false);
        topBadges.setPadding(new Insets(12.0));
        Label catChip = new Label(category);
        catChip.getStyleClass().addAll("chip", "chip-white", categoryClass(category));
        topBadges.getChildren().add(catChip);
        StackPane.setAlignment(topBadges, Pos.TOP_LEFT);
        media.getChildren().add(topBadges);

        String bdayShort = friend != null ? formatBirthdayShort(friend.birthday) : null;
        if (bdayShort != null) {
            Label dayChip = new Label(bdayShort);
            dayChip.getStyleClass().addAll("chip", "chip-dark");
            StackPane.setMargin(dayChip, new Insets(12.0));
            StackPane.setAlignment(dayChip, Pos.TOP_RIGHT);
            media.getChildren().add(dayChip);
        }

        VBox body = new VBox(10.0);
        body.getStyleClass().add("card-body");

        HBox titleRow = new HBox(12.0);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        Label titleLbl = new Label(name);
        titleLbl.getStyleClass().add("h3");
        titleLbl.setWrapText(true);
        titleLbl.setMinWidth(0.0);
        HBox.setHgrow(titleLbl, Priority.ALWAYS);
        Label priceLbl = new Label("EGP " + formatMoney(price));
        priceLbl.getStyleClass().add("price");
        priceLbl.setMinWidth(Region.USE_PREF_SIZE);
        titleRow.getChildren().addAll(titleLbl, priceLbl);

        StackPane track = new StackPane();
        track.setPrefHeight(8.0);
        track.setMaxHeight(8.0);
        track.getStyleClass().add("track");
        Region fill = new Region();
        fill.getStyleClass().add(funded ? "fill-gold" : "fill-mint");
        double ratio = Math.max(0.0, Math.min(1.0, percent / 100.0));
        fill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));
        fill.maxWidthProperty().bind(track.widthProperty().multiply(ratio));
        StackPane.setAlignment(fill, Pos.CENTER_LEFT);
        track.getChildren().add(fill);

        HBox metaRow = new HBox(8.0);
        metaRow.setAlignment(Pos.CENTER_LEFT);
        Label progLbl = new Label(funded
                ? "100% · Funded"
                : percent + "% · EGP " + formatMoney(remaining) + " to go");
        progLbl.getStyleClass().addAll(funded ? "text-gold" : "text-mint", "small");
        HBox.setHgrow(progLbl, Priority.ALWAYS);
        Label contribLbl = new Label(contributorsCount + (contributorsCount == 1 ? " friend" : " friends"));
        contribLbl.getStyleClass().addAll("muted", "small");
        metaRow.getChildren().addAll(progLbl, contribLbl);

        HBox actions = new HBox(10.0);
        actions.setAlignment(Pos.CENTER_LEFT);
        Button chipInBtn = new Button(funded ? "Funded" : "Chip in");
        chipInBtn.getStyleClass().add(funded ? "btn-ghost" : "btn-primary");
        chipInBtn.setDisable(funded);
        chipInBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(chipInBtn, Priority.ALWAYS);
        chipInBtn.setOnAction(e -> {
            selectedWishId = wishId;
            String ownerName = friend != null && friend.fullName != null && !friend.fullName.isBlank()
                    ? friend.fullName
                    : "your friend";
            ContributeController dialog = ContributeController.show(
                    wishId,
                    ownerName,
                    name,
                    BigDecimal.valueOf(price),
                    BigDecimal.valueOf(collected),
                    Screen.C10_FRIENDWISHES
            );
            if (dialog != null) {
                dialog.setItemDetails(category, imagePath);
                if (!noteText.isBlank()) {
                    dialog.setNote(noteText);
                }
            }
        });

        Button secretBtn = new Button();
        secretBtn.getStyleClass().addAll("btn-gold", "btn-icon");
        SVGPath lock = new SVGPath();
        lock.setContent("M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6z M8 11v-4a4 4 0 0 1 8 0v4");
        lock.setScaleX(0.75);
        lock.setScaleY(0.75);
        lock.getStyleClass().add("ico");
        secretBtn.setGraphic(lock);
        secretBtn.setOnAction(e -> joinAndOpenGiftChat(wishId, secretBtn));

        actions.getChildren().addAll(chipInBtn, secretBtn);
        body.getChildren().addAll(titleRow, track, metaRow, actions);

        card.getChildren().addAll(media, body);
        return card;
    }

    private void joinAndOpenGiftChat(int wishId, Button btn) {
        selectedWishId = wishId;
        btn.setDisable(true);
        ServerConnection.get().send(Protocol.JOIN_GIFT_CHAT, Map.of("wish_id", wishId), reply -> {
            btn.setDisable(false);
            if (!reply.isOk()) {
                if (Protocol.NOT_MEMBER.equals(reply.getCode())) {
                    showError("NOT_MEMBER", reply.getData());
                } else {
                    showError(reply.getCode(), reply.getData());
                }
                return;
            }
            dismissError();
            if (Navigator.stillOn(page)) { // still on this page
                GiftChatController.open(wishId);
            }
        });
    }

    private void loadImageIfNeeded(String imagePath, ImageView target, int gen) {
        if (imagePath == null || imagePath.isBlank()) {
            return;
        }
        Image cached = IMAGE_CACHE.get(imagePath);
        if (cached != null) {
            target.setImage(cached);
            return;
        }
        ServerConnection.get().send(Protocol.GET_IMAGE, Map.of("image_path", imagePath), reply -> {
            if (gen != renderGeneration || target.getScene() == null || !reply.isOk()) {
                return;
            }
            JsonObject data = safeData(reply.getData());
            String b64 = getString(data, "bytes", "");
            if (b64.isBlank()) {
                return;
            }
            try {
                byte[] bytes = Base64.getDecoder().decode(b64);
                Image img = new Image(new java.io.ByteArrayInputStream(bytes));
                if (!img.isError()) {
                    IMAGE_CACHE.put(imagePath, img);
                    Platform.runLater(() -> {
                        if (gen == renderGeneration && target.getScene() != null) {
                            target.setImage(img);
                        }
                    });
                }
            } catch (IllegalArgumentException ignored) {
            }
        });
    }

    private void applyColumns(int cols) {
        wishesGrid.getColumnConstraints().clear();
        double pct = 100.0 / cols;
        for (int i = 0; i < cols; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(pct);
            cc.setHgrow(Priority.ALWAYS);
            wishesGrid.getColumnConstraints().add(cc);
        }
    }

    private void showEmpty(String title, String subtitle) {
        wishesGrid.getChildren().clear();
        emptyTitle.setText(title);
        emptySubtitle.setText(subtitle);
        emptyCard.setVisible(true);
        emptyCard.setManaged(true);
    }

    @FXML
    private void backToFriends() {
        Navigator.show(Screen.C04_FRIENDS);
    }

    @FXML
    private void openChat() {
        if (targetFriendId != null) {
            ChatController.open(targetFriendId);
        } else {
            Navigator.show(Screen.C12_CHAT);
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
            case Protocol.NOT_FOUND -> "Image not found.";
            case ServerConnection.NO_CONNECTION -> "Connection lost. Please check the server connection.";
            case ServerConnection.TIMEOUT -> "The server took too long to respond.";
            default -> "Request failed (" + (code == null ? Protocol.SERVER_ERROR : code) + ").";
        };
        if (data != null && data.has("message") && !data.get("message").isJsonNull()) {
            text = data.get("message").getAsString();
        }
        errorLabel.setText(text);
        errorBanner.setVisible(true);
        errorBanner.setManaged(true);
    }

    private static JsonObject safeData(JsonObject data) {
        return data == null ? new JsonObject() : data;
    }

    private static String categoryClass(String category) {
        return switch (category == null ? "" : category.toLowerCase()) {
            case "tech" -> "cat-tech";
            case "home" -> "cat-home";
            case "books" -> "cat-books";
            case "fashion" -> "cat-fashion";
            case "beauty" -> "cat-beauty";
            default -> "chip-white";
        };
    }

    private static String formatBirthdayChip(LocalDate birthday) {
        String s = formatBirthdayShort(birthday);
        return s == null ? null : "Birthday " + s;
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