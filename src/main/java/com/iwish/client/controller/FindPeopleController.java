package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.UserSearchResult;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

public class FindPeopleController {

    @FXML private TextField searchField;
    @FXML private HBox errorBanner;
    @FXML private Label errorLabel;
    @FXML private Label resultsHeader;
    @FXML private VBox resultsList;
    @FXML private VBox stateCard;
    @FXML private Label stateTitle;
    @FXML private Label stateSubtitle;
    @FXML private Label sentCounter;

    private final List<UserSearchResult> results = new ArrayList<>();
    private final AtomicInteger searchSeq = new AtomicInteger(0);
    private final PauseTransition debounce = new PauseTransition(Duration.millis(250));
    private int requestsSentThisSession = 0;

    @FXML
    private void initialize() {
        debounce.setOnFinished(e -> runSearch());
        updateSentCounter();

        String initialQuery = Navigator.shell() != null ? Navigator.shell().searchText() : "";
        if (initialQuery != null && !initialQuery.isBlank()) {
            searchField.setText(initialQuery);
            runSearch();
        } else {
            showState("Type at least 2 letters", "Search by name or email to find people on i-Wish.");
        }
    }

    @FXML
    private void onQueryChanged() {
        debounce.playFromStart();
    }

    
    @FXML
    private void runSearch() {
        debounce.stop();

        String q = searchField.getText() == null
                ? ""
                : searchField.getText().strip();

        if (q.length() < 2) {
            searchSeq.incrementAndGet();

            results.clear();
            resultsList.getChildren().clear();
            resultsHeader.setText("RESULTS");

            showState(
                    "Type at least 2 letters",
                    "Search by name or email to find people on i-Wish."
            );
            return;
        }

        int seq = searchSeq.incrementAndGet();

        results.clear();
        resultsList.getChildren().clear();
        hideState();
        dismissError();

        resultsHeader.setText("SEARCHING...");

        ServerConnection.get().send(
                Protocol.SEARCH_USERS,
                Map.of("query", q),
                reply -> {

                    // Ignore outdated search responses.
                    if (seq != searchSeq.get()) {
                        return;
                    }

                    if (!reply.isOk()) {
                        results.clear();
                        resultsList.getChildren().clear();
                        resultsHeader.setText("RESULTS");

                        showState(
                                "Search failed",
                                "Please try again."
                        );

                        showError(reply.getCode(), reply.getData());
                        return;
                    }

                    dismissError();

                    results.clear();

                    JsonObject data = safeData(reply.getData());

                    JsonArray arr = data.has("users")
                            && data.get("users").isJsonArray()
                            ? data.get("users").getAsJsonArray()
                            : new JsonArray();

                    for (JsonElement el : arr) {
                        if (el.isJsonObject()) {
                            results.add(
                                    Protocol.GSON.fromJson(
                                            el,
                                            UserSearchResult.class
                                    )
                            );
                        }
                    }

                    renderResults();
                }
        );
    }


    private void renderResults() {
        resultsList.getChildren().clear();
        resultsHeader.setText("RESULTS");

        if (results.isEmpty()) {
            showState("No matches found", "Try another name or email address.");
            return;
        }
        hideState();

        for (UserSearchResult user : results) {
            HBox row = new HBox(14.0);
            row.setPadding(new javafx.geometry.Insets(10.0, 6.0, 10.0, 6.0));
            row.setAlignment(Pos.CENTER_LEFT);

            StackPane avatar = createAvatar(user.avatar, user.fullName, 44.0);
            VBox info = new VBox(2.0);
            Label name = new Label(user.fullName != null ? user.fullName : "User");
            name.getStyleClass().add("bold");
            info.getChildren().add(name);

            String relation = user.relation == null ? Protocol.RELATION_NONE : user.relation;
            if (Protocol.RELATION_PENDING_RECEIVED.equals(relation)) {
                Label sub = new Label("Already sent you a request");
                sub.getStyleClass().addAll("text-gold", "small");
                info.getChildren().add(sub);
            } else if (Protocol.RELATION_FRIEND.equals(relation)) {
                Label sub = new Label("Already your friend");
                sub.getStyleClass().addAll("muted", "small");
                info.getChildren().add(sub);
            } else if (user.email != null && !user.email.isBlank()) {
                Label email = new Label(user.email);
                email.getStyleClass().addAll("muted", "small");
                info.getChildren().add(email);
            }

            Region spacer = new Region();
            HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);

            row.getChildren().addAll(avatar, info, spacer, buildActionControl(user, relation));
            resultsList.getChildren().add(row);
        }
    }

    private javafx.scene.Node buildActionControl(UserSearchResult user, String relation) {
        return switch (relation) {
            case Protocol.RELATION_FRIEND -> {
                Label chip = new Label("Friends");
                chip.getStyleClass().addAll("chip", "chip-mint");
                SVGPath check = new SVGPath();
                check.setContent("M5 12l5 5l10 -10");
                check.setScaleX(0.65);
                check.setScaleY(0.65);
                check.getStyleClass().add("ico");
                chip.setGraphic(check);
                yield chip;
            }
            case Protocol.RELATION_PENDING_SENT -> {
                Label chip = new Label("Pending");
                chip.getStyleClass().addAll("chip", "chip-gold");
                yield chip;
            }
            case Protocol.RELATION_PENDING_RECEIVED -> {
                Button respond = new Button("Respond");
                respond.getStyleClass().addAll("btn-gold", "btn-sm");
                respond.setOnAction(e -> Navigator.show(Screen.C05_FRIENDREQUESTS));
                yield respond;
            }
            default -> {
                Button addBtn = new Button("Add");
                addBtn.getStyleClass().addAll("btn-primary", "btn-sm");
                SVGPath plus = new SVGPath();
                plus.setContent("M8 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0 M16 19h6 M19 16v6 M6 21v-2a4 4 0 0 1 4 -4h4");
                plus.setScaleX(0.65);
                plus.setScaleY(0.65);
                plus.getStyleClass().add("ico");
                addBtn.setGraphic(plus);
                addBtn.setOnAction(e -> sendRequest(user, addBtn));
                yield addBtn;
            }
        };
    }

    
    private void sendRequest(UserSearchResult user, Button addBtn) {

        addBtn.setDisable(true);

        ServerConnection.get().send(
                Protocol.SEND_FRIEND_REQUEST,
                Map.of("to_user_id", user.id),
                reply -> {

                    if (!reply.isOk()) {

                        addBtn.setDisable(false);

                        String code = reply.getCode();

                        if (Protocol.ALREADY_FRIENDS.equals(code)) {
                            user.relation = Protocol.RELATION_FRIEND;
                            renderResults();

                        } else if (Protocol.ALREADY_PENDING.equals(code)) {
                            user.relation = Protocol.RELATION_PENDING_SENT;
                            renderResults();

                        } else {
                            showError(code, reply.getData());
                        }

                        return;
                    }

                    dismissError();

                    user.relation = Protocol.RELATION_PENDING_SENT;

                    requestsSentThisSession++;
                    updateSentCounter();

                    renderResults();
                }
        );
    }


    private void updateSentCounter() {
        if (requestsSentThisSession <= 0) {
            sentCounter.setText("");
        } else if (requestsSentThisSession == 1) {
            sentCounter.setText("1 request sent");
        } else {
            sentCounter.setText(requestsSentThisSession + " requests sent");
        }
    }

    private void showState(String title, String subtitle) {
        stateTitle.setText(title);
        stateSubtitle.setText(subtitle);
        stateCard.setVisible(true);
        stateCard.setManaged(true);
    }

    private void hideState() {
        stateCard.setVisible(false);
        stateCard.setManaged(false);
    }

    @FXML
    private void dismissError() {
        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
    }

    private void showError(String code, JsonObject data) {
        String text = switch (code == null ? "" : code) {
            case Protocol.ALREADY_FRIENDS -> "You are already friends with this user.";
            case Protocol.ALREADY_PENDING -> "A friend request is already pending.";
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

    @FXML
    private void backdropClicked(MouseEvent e) {
        closeDialog();
    }

    @FXML
    private void consumeClick(MouseEvent e) {
        e.consume();
    }

    @FXML
    private void closeDialog() {
        debounce.stop();
        searchSeq.incrementAndGet();
        Navigator.show(Screen.C04_FRIENDS);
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
}