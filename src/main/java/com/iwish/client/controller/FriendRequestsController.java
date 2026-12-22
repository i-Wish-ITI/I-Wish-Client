package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.FriendRequestItem;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

public class FriendRequestsController {

    // The screen number this page was built with (see Navigator.stillOn)
    private final int page = Navigator.page();

    @FXML private HBox errorBanner;
    @FXML private Label errorLabel;
    @FXML private HBox mainSplit;
    @FXML private VBox leftPane;
    @FXML private TextField filterField;
    @FXML private Button friendsTab;
    @FXML private Button requestsTab;
    @FXML private VBox leftList;

    @FXML private Label receivedHeader;
    @FXML private VBox receivedList;
    @FXML private VBox receivedEmpty;

    @FXML private Label sentHeader;
    @FXML private VBox sentList;
    @FXML private VBox sentEmpty;

    private final List<FriendRequestItem> received = new ArrayList<>();
    private final List<FriendRequestItem> sent = new ArrayList<>();
    private int friendsCount = 0;
    private Integer selectedRequestId;
    private Consumer<Message> pushListener;

    @FXML
    private void initialize() {
        mainSplit.widthProperty().addListener((obs, oldW, newW) -> {
            boolean compact = newW.doubleValue() < 640;
            leftPane.setMaxWidth(compact ? Double.MAX_VALUE : 350.0);
            leftPane.setPrefWidth(compact ? 0 : 310.0);
        });

        receivedList.widthProperty().addListener((obs, oldW, newW) -> {
            if (isNarrow(oldW.doubleValue()) != isNarrow(newW.doubleValue())) {
                Platform.runLater(this::renderAll); // not in the middle of a layout
            }
        });

        pushListener = this::onPush;
        ServerConnection.get().addPushListener(pushListener);
        leftList.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null && pushListener != null) {
                ServerConnection.get().removePushListener(pushListener);
            }
        });

        loadFriendsCount();
        refreshRequests();
    }

    
    private void onPush(Message msg) {

        if (Protocol.FRIENDS_CHANGED.equals(msg.getType())) {
            loadFriendsCount();
            refreshRequests();
            return;
        }

        if ("NOTIFY".equals(msg.getType())) {
            JsonObject data = safeData(msg.getData());
            String notifType = getString(data, "type", "");

            if ("FRIEND_REQUEST".equals(notifType)
                    || "REQUEST_ACCEPTED".equals(notifType)) {

                refreshRequests();

                if ("REQUEST_ACCEPTED".equals(notifType)) {
                    loadFriendsCount();
                }
            }
        }
    }


    
    private void loadFriendsCount() {
        ServerConnection.get().send(Protocol.GET_FRIENDS, null, reply -> {
            if (!reply.isOk()) {
                if (!Protocol.NOT_SIGNED_IN.equals(reply.getCode())) {
                    showError(reply.getCode(), reply.getData());
                }
                return;
            }

            JsonObject data = safeData(reply.getData());

            JsonArray arr = data.has("friends") && data.get("friends").isJsonArray()
                    ? data.get("friends").getAsJsonArray()
                    : new JsonArray();

            friendsCount = arr.size();

            updateCountsAndBadge();
        });
    }


    
    @FXML
    private void refreshRequests() {
        ServerConnection.get().send(Protocol.GET_REQUESTS, null, reply -> {
            if (!reply.isOk()) {
                showError(reply.getCode(), reply.getData());
                return;
            }

            received.clear();
            sent.clear();

            JsonObject data = safeData(reply.getData());

            parseList(data, "received", received);
            parseList(data, "sent", sent);

            // Keep the selected request only if it still exists.
            boolean selectionExists =
                    selectedRequestId != null &&
                    (received.stream().anyMatch(r -> r.requestId == selectedRequestId)
                    || sent.stream().anyMatch(r -> r.requestId == selectedRequestId));

            if (!selectionExists) {
                if (!received.isEmpty()) {
                    selectedRequestId = received.get(0).requestId;
                } else if (!sent.isEmpty()) {
                    selectedRequestId = sent.get(0).requestId;
                } else {
                    selectedRequestId = null;
                }
            }

            renderAll();
            updateCountsAndBadge();
            dismissError();
        });
    }


    private void parseList(JsonObject data, String key, List<FriendRequestItem> target) {
        if (!data.has(key) || !data.get(key).isJsonArray()) {
            return;
        }
        for (JsonElement el : data.get(key).getAsJsonArray()) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            FriendRequestItem item = new FriendRequestItem();
            item.requestId = getInt(obj, "request_id", getInt(obj, "id", 0));
            item.userId = getInt(obj, "user_id", getInt(obj, "id", 0));
            item.fullName = getString(obj, "full_name", "User");
            item.email = getString(obj, "email", "");
            item.avatar = getString(obj, "avatar", "1");
            target.add(item);
        }
    }

    private void updateCountsAndBadge() {
        friendsTab.setText("Friends · " + friendsCount);
        requestsTab.setText("Requests · " + received.size());
        receivedHeader.setText("RECEIVED · " + received.size());
        sentHeader.setText("SENT · " + sent.size());

        if (Navigator.shell() != null && Navigator.stillOn(page)) {
            Navigator.shell().setBadge(Screen.C04_FRIENDS, received.size());
            String reqPart = received.size() == 1 ? "1 request waiting" : received.size() + " requests waiting";
            Navigator.shell().setSubtitle(friendsCount + " friends · " + reqPart);
        }
    }

    private void renderAll() {
        String q = filterField.getText() == null ? "" : filterField.getText().strip().toLowerCase();

        List<FriendRequestItem> filteredReceived = received.stream()
                .filter(r -> matches(r, q))
                .toList();
        List<FriendRequestItem> filteredSent = sent.stream()
                .filter(r -> matches(r, q))
                .toList();

        renderLeftList(filteredReceived, filteredSent);
        renderReceivedCards(filteredReceived);
        renderSentCards(filteredSent);
    }

    private void renderLeftList(List<FriendRequestItem> rec, List<FriendRequestItem> snt) {
        leftList.getChildren().clear();
        for (FriendRequestItem item : rec) {
            leftList.getChildren().add(buildLeftRow(item, "Wants to be your friend"));
        }
        for (FriendRequestItem item : snt) {
            leftList.getChildren().add(buildLeftRow(item, "Request sent · waiting"));
        }
    }

    private HBox buildLeftRow(FriendRequestItem item, String subtitle) {
        HBox row = new HBox(12.0);
        row.getStyleClass().add("list-row");
        if (selectedRequestId != null && selectedRequestId == item.requestId) {
            row.getStyleClass().add("selected");
        }
        row.setAlignment(Pos.CENTER_LEFT);

        StackPane avatar = createAvatar(item.avatar, item.fullName, 38.0);
        VBox info = new VBox(2.0);
        Label name = new Label(item.fullName);
        name.getStyleClass().add("bold");
        Label sub = new Label(subtitle);
        sub.getStyleClass().addAll("muted", "small");
        info.getChildren().addAll(name, sub);

        row.getChildren().addAll(avatar, info);
        row.setOnMouseClicked(e -> {
            selectedRequestId = item.requestId;
            renderAll();
        });
        return row;
    }

    private void renderReceivedCards(List<FriendRequestItem> items) {
        receivedList.getChildren().clear();
        receivedEmpty.setVisible(items.isEmpty());
        receivedEmpty.setManaged(items.isEmpty());

        for (FriendRequestItem item : items) {
            HBox card = new HBox(14.0);
            card.getStyleClass().addAll("card", "card-pad");
            card.setAlignment(Pos.CENTER_LEFT);

            StackPane avatar = createAvatar(item.avatar, item.fullName, 44.0);
            VBox info = new VBox(2.0);
            Label name = new Label(item.fullName);
            name.getStyleClass().add("bold");
            Label email = new Label(item.email);
            email.getStyleClass().addAll("muted", "small");
            info.getChildren().addAll(name, email);

            Button acceptBtn = new Button("Accept");
            acceptBtn.getStyleClass().addAll("btn-mint", "btn-sm");
            SVGPath check = new SVGPath();
            check.setContent("M5 12l5 5l10 -10");
            check.setScaleX(0.65);
            check.setScaleY(0.65);
            check.getStyleClass().add("ico");
            acceptBtn.setGraphic(check);
            acceptBtn.setOnAction(e -> sendRequestAction(Protocol.ACCEPT_REQUEST, item.requestId, acceptBtn, card));

            Button declineBtn = new Button("Decline");
            declineBtn.getStyleClass().addAll("btn-ghost", "btn-sm");
            declineBtn.setOnAction(e -> sendRequestAction(Protocol.DECLINE_REQUEST, item.requestId, declineBtn, card));

            fillCard(card, avatar, info, acceptBtn, declineBtn);
            receivedList.getChildren().add(card);
        }
    }

    private void renderSentCards(List<FriendRequestItem> items) {
        sentList.getChildren().clear();
        sentEmpty.setVisible(items.isEmpty());
        sentEmpty.setManaged(items.isEmpty());

        for (FriendRequestItem item : items) {
            HBox card = new HBox(14.0);
            card.getStyleClass().addAll("card", "card-pad");
            card.setAlignment(Pos.CENTER_LEFT);

            StackPane avatar = createAvatar(item.avatar, item.fullName, 44.0);
            VBox info = new VBox(2.0);
            Label name = new Label(item.fullName);
            name.getStyleClass().add("bold");
            Label email = new Label(item.email);
            email.getStyleClass().addAll("muted", "small");
            info.getChildren().addAll(name, email);

            Label pendingChip = new Label("Pending");
            pendingChip.getStyleClass().addAll("chip", "chip-gold");

            Button cancelBtn = new Button("Cancel");
            cancelBtn.getStyleClass().addAll("btn-ghost", "btn-sm");
            cancelBtn.setOnAction(e -> sendRequestAction(Protocol.CANCEL_REQUEST, item.requestId, cancelBtn, card));

            fillCard(card, avatar, info, pendingChip, cancelBtn);
            sentList.getChildren().add(card);
        }
    }

    /** The buttons go at the end of the card, or under the name when the card is small. */
    private void fillCard(HBox card, StackPane avatar, VBox info, Region first, Region second) {
        HBox actions = new HBox(10.0, first, second);
        actions.setAlignment(Pos.CENTER_LEFT);
        first.setMinWidth(Region.USE_PREF_SIZE);
        second.setMinWidth(Region.USE_PREF_SIZE);
        info.setMinWidth(0.0);
        HBox.setHgrow(info, javafx.scene.layout.Priority.ALWAYS);
        card.getChildren().addAll(avatar, info);
        if (isNarrow(receivedList.getWidth())) {
            info.setSpacing(8.0);
            info.getChildren().add(actions);
        } else {
            card.getChildren().add(actions);
        }
    }

    private static boolean isNarrow(double width) {
        return width > 0 && width < 400;
    }

    private void sendRequestAction(
            String protocolType,
            int requestId,
            Button trigger,
            HBox rowCard) {

        rowCard.setDisable(true); // Accept and Decline together, so only one is sent

        ServerConnection.get().send(
                protocolType,
                Map.of("request_id", requestId),
                reply -> {

                    rowCard.setDisable(false);

                    if (!reply.isOk()) {
                        showError(reply.getCode(), reply.getData());

                        if (Protocol.REQUEST_NOT_FOUND.equals(reply.getCode())) {
                            refreshRequests();
                        }
                        return;
                    }

                    dismissError();

                    // Reload the actual data from the server.
                    refreshRequests();

                    if (Protocol.ACCEPT_REQUEST.equals(protocolType)) {
                        loadFriendsCount();
                    }
                }
        );
    }


    @FXML
    private void filterChanged() {
        renderAll();
    }

    @FXML
    private void openFriends() {
        Navigator.show(Screen.C04_FRIENDS);
    }

    @FXML
    private void addFriend() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }

    @FXML
    private void dismissError() {
        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
    }

    private void showError(String code, JsonObject data) {
        String text = switch (code == null ? "" : code) {
            case Protocol.REQUEST_NOT_FOUND -> "This friend request is no longer available.";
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

    private static boolean matches(FriendRequestItem item, String q) {
        if (q.isEmpty()) {
            return true;
        }
        String name = item.fullName == null ? "" : item.fullName.toLowerCase();
        String email = item.email == null ? "" : item.email.toLowerCase();
        return name.contains(q) || email.contains(q);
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

    private static String getString(JsonObject obj, String key, String fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : fallback;
    }
}