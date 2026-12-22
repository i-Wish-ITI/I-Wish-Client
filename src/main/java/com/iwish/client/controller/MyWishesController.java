package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.GiftVideo;
import com.iwish.client.util.ItemImages;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.Rectangle;

public class MyWishesController {

    // The screen number this page was built with (see Navigator.stillOn)
    private final int page = Navigator.page();

    private static final Map<String, Image> IMAGE_CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService IMAGE_DECODER = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "wish-image-decode");
        t.setDaemon(true);
        return t;
    });

    @FXML private HBox surpriseBanner;
    @FXML private HBox errorBanner;
    @FXML private Label errorLabel;
    private static final double CARD_MIN_WIDTH = 242;

    @FXML private FlowPane wishGrid;
    @FXML private VBox emptyState;

    private final List<JsonObject> wishes = new ArrayList<>();
    private Consumer<Message> pushListener;
    private boolean loading;
    private int renderGeneration = 0;

    @FXML
    private void initialize() {
        wishGrid.widthProperty().addListener((o, a, b) -> sizeCards());

        pushListener = this::onPush;
        ServerConnection.get().addPushListener(pushListener);
        wishGrid.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null && pushListener != null) {
                ServerConnection.get().removePushListener(pushListener);
            }
        });

        loadWishes();
    }

    private void onPush(Message msg) {
        if (!"NOTIFY".equals(msg.getType())) {
            return;
        }
        JsonObject data = safeData(msg.getData());
        String notifType = getString(data, "type", "");
        if ("PRICE_CHANGED".equals(notifType) || "GIFT_READY".equals(notifType)) {
            runOnFx(this::loadWishes);
        }
    }

    private void loadWishes() {
        if (loading) {
            return;
        }
        loading = true;
        ServerConnection.get().send(Protocol.GET_MY_WISHES, null, reply -> runOnFx(() -> {
            loading = false;
            if (!reply.isOk()) {
                if (!Protocol.NOT_SIGNED_IN.equals(reply.getCode())) {
                    showError(reply.getCode(), reply.getData());
                }
                renderGrid();
                return;
            }
            wishes.clear();
            JsonObject data = safeData(reply.getData());
            JsonArray items = data.has("items") && data.get("items").isJsonArray()
                    ? data.get("items").getAsJsonArray() : new JsonArray();
            for (JsonElement el : items) {
                if (el.isJsonObject()) {
                    wishes.add(el.getAsJsonObject());
                }
            }
            updateShellSubtitle();
            renderGrid();
        }));
    }

    private void updateShellSubtitle() {
        if (Navigator.shell() == null || !Navigator.stillOn(page)) { // left the page already
            return;
        }
        int total = wishes.size();
        int funded = 0;
        for (JsonObject w : wishes) {
            if (isFunded(w)) {
                funded++;
            }
        }
        String wishWord = total == 1 ? "wish" : "wishes";
        String sub = total + " " + wishWord;
        if (funded > 0) {
            sub += " · " + funded + " already came true";
        }
        Navigator.shell().setSubtitle(sub);
    }

    private void renderGrid() {
        renderGeneration++;
        final int gen = renderGeneration;
        wishGrid.getChildren().clear();
        emptyState.setVisible(wishes.isEmpty());
        emptyState.setManaged(wishes.isEmpty());

        for (JsonObject wish : wishes) {
            wishGrid.getChildren().add(buildWishCard(wish, gen));
        }
        if (!wishes.isEmpty()) {
            wishGrid.getChildren().add(buildAddTile()); // the empty card has its own button
        }
        sizeCards();
    }

    /** Makes the cards share the row, so there is no empty space at the end of it. */
    private void sizeCards() {
        double gap = wishGrid.getHgap();
        double width = wishGrid.getWidth();
        int columns = Math.max(1, (int) ((width + gap) / (CARD_MIN_WIDTH + gap)));
        double cardWidth = Math.max(CARD_MIN_WIDTH, Math.floor((width - gap * (columns - 1)) / columns));
        for (Node card : wishGrid.getChildren()) {
            Region r = (Region) card;
            r.setMinWidth(cardWidth);
            r.setPrefWidth(cardWidth);
            r.setMaxWidth(cardWidth);
        }
    }

    private VBox buildWishCard(JsonObject wish, int gen) {
        final double mediaHeight = 168.0;

        VBox card = new VBox(14.0);
        card.getStyleClass().addAll("card", "wish-card");

        int wishId = getInt(wish, "id", 0);
        String name = getString(wish, "name", "Untitled wish");
        String category = getString(wish, "category", "Wish");
        String imagePath = getString(wish, "image_path", "");
        BigDecimal price = getDecimal(wish, "price");
        BigDecimal collected = getDecimal(wish, "collected");
        String status = getString(wish, "status", "");
        boolean funded = isFunded(wish);
        boolean collecting = !funded && (collected.compareTo(BigDecimal.ZERO) > 0 || "COLLECTING".equalsIgnoreCase(status));

        int percent = computePercent(price, collected, wish);
        BigDecimal remaining = price.subtract(collected).max(BigDecimal.ZERO);

        // Media slot with placeholder + category & status chips
        StackPane media = new StackPane();
        media.getStyleClass().add("media-tint");
        media.setPrefHeight(mediaHeight);
        media.setMinSize(0.0, mediaHeight);
        media.setMaxHeight(mediaHeight);

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(media.widthProperty());
        clip.heightProperty().bind(media.heightProperty());
        clip.setArcWidth(24.0);
        clip.setArcHeight(24.0);
        media.setClip(clip);

        Label placeholder = new Label(category);
        placeholder.getStyleClass().addAll("muted", "small");
        media.getChildren().add(placeholder);

        ImageView imageView = new ImageView();
        ItemImages.fit(media, imageView);
        media.getChildren().add(imageView);
        loadWishImage(imagePath, imageView, placeholder, gen);

        HBox overlay = new HBox();
        overlay.setPickOnBounds(false);
        overlay.setPadding(new Insets(12.0));

        Label catChip = new Label(category);
        catChip.getStyleClass().addAll("chip", "chip-white", categoryStyleClass(category));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label statusChip = new Label();
        statusChip.setMinWidth(Region.USE_PREF_SIZE);
        statusChip.setWrapText(false);
        if (funded) {
            statusChip.setText("✓ Fully funded");
            statusChip.getStyleClass().addAll("chip", "chip-solid-mint");
            statusChip.setStyle("-fx-text-fill: white;");
        } else if (collecting) {
            statusChip.setText("↗ Collecting");
            statusChip.getStyleClass().addAll("chip", "chip-dark");
            statusChip.setStyle("-fx-text-fill: white;");
        } else {
            statusChip.setText("No gifts yet");
            statusChip.getStyleClass().addAll("chip", "chip-white");
            statusChip.setStyle("-fx-text-fill: #1E1B3A;");
        }

        overlay.getChildren().addAll(catChip, spacer, statusChip);
        StackPane.setAlignment(overlay, Pos.TOP_CENTER);
        media.getChildren().add(overlay);

        // Body
        VBox body = new VBox(10.0);
        body.getStyleClass().add("card-body");

        HBox titleRow = new HBox(10.0);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        Label titleLabel = new Label(name);
        titleLabel.getStyleClass().add("h3");
        titleLabel.setWrapText(true);
        titleLabel.setMinWidth(0.0);
        HBox.setHgrow(titleLabel, Priority.ALWAYS);

        Label priceLabel = new Label("EGP " + formatMoney(price));
        priceLabel.getStyleClass().add("price");
        priceLabel.setMinWidth(Region.USE_PREF_SIZE);
        titleRow.getChildren().addAll(titleLabel, priceLabel);

        // Progress bar
        StackPane track = new StackPane();
        track.getStyleClass().add("track");
        track.setPrefHeight(8.0);
        track.setMaxHeight(8.0);

        Region fill = new Region();
        fill.getStyleClass().add("fill-mint");
        fill.setMaxHeight(8.0);
        StackPane.setAlignment(fill, Pos.CENTER_LEFT);
        double ratio = Math.max(0.0, Math.min(1.0, percent / 100.0));
        fill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));
        fill.maxWidthProperty().bind(track.widthProperty().multiply(ratio));
        track.getChildren().add(fill);

        // Progress text
        Label progressLabel = new Label();
        if (funded) {
            progressLabel.setText(percent + "% · EGP " + formatMoney(collected) + " collected");
            progressLabel.getStyleClass().addAll("text-mint", "small", "bold");
        } else if (collecting) {
            progressLabel.setText(percent + "% · EGP " + formatMoney(remaining) + " to go");
            progressLabel.getStyleClass().addAll("text-mint", "small");
        } else {
            progressLabel.setText("0% · no gifts yet");
            progressLabel.getStyleClass().addAll("muted", "small");
        }

        // Surprise / video status line
        HBox noteLine = new HBox(6.0);
        noteLine.setAlignment(Pos.CENTER_LEFT);
        if (funded) {
            Label ready = new Label("✓ Your video is ready");
            ready.getStyleClass().addAll("text-mint", "small");
            noteLine.getChildren().add(ready);
        } else {
            SVGPath lock = svg("M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6z M8 11v-4a4 4 0 0 1 8 0v4",
                    "ico, muted-ico", 0.6);
            Label lockText = new Label("Names stay a surprise");
            lockText.getStyleClass().addAll("muted", "small");
            noteLine.getChildren().addAll(iconBox(14, lock), lockText);
        }

        // Actions row
        HBox actions = new HBox(8.0);
        actions.setAlignment(Pos.CENTER_LEFT);

        Button primaryBtn = new Button();
        primaryBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(primaryBtn, Priority.ALWAYS);
        if (funded) {
            primaryBtn.setText("Watch video");
            primaryBtn.getStyleClass().add("btn-mint");
            primaryBtn.setGraphic(iconBox(16, svg("M15 10l4.553 -2.276a1 1 0 0 1 1.447 .894v6.764a1 1 0 0 1 -1.447 .894l-4.553 -2.276v-4z M3 6m0 2a2 2 0 0 1 2 -2h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2z",
                    "ico", 0.6667)));
            String videoKey = getString(wish, "video_key", null);
            primaryBtn.setOnAction(e -> GiftVideo.open(wishId, videoKey));
        } else {
            primaryBtn.setText("Edit");
            primaryBtn.getStyleClass().add("btn-ghost");
            primaryBtn.setGraphic(iconBox(16, svg("M7 7h-1a2 2 0 0 0 -2 2v9a2 2 0 0 0 2 2h9a2 2 0 0 0 2 -2v-1 M20.385 6.585a2.1 2.1 0 0 0 -2.97 -2.97l-8.415 8.385v3h3l8.385 -8.415z",
                    "ico", 0.6667)));
            primaryBtn.setOnAction(e -> openEditWish(wish));
        }

        Button deleteBtn = new Button();
        deleteBtn.getStyleClass().addAll("btn-ghost", "btn-quiet", "btn-icon");
        deleteBtn.setTooltip(new Tooltip("Delete wish"));
        deleteBtn.setGraphic(iconBox(16, svg("M4 7l16 0 M10 11l0 6 M14 11l0 6 M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2 -2l1 -12 M9 7v-3a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v3",
                "ico", 0.6667)));
        deleteBtn.setOnAction(e -> confirmDelete(wishId, name, deleteBtn));

        actions.getChildren().addAll(primaryBtn, deleteBtn);
        body.getChildren().addAll(titleRow, track, progressLabel, noteLine, actions);
        card.getChildren().addAll(media, body);
        return card;
    }

    private VBox buildAddTile() {
        VBox tile = new VBox(10.0);
        tile.getStyleClass().add("add-tile");
        tile.setPrefHeight(336.0);
        tile.setOnMouseClicked(e -> openAddWish());

        StackPane circle = new StackPane();
        circle.getStyleClass().add("add-circle");
        SVGPath plus = svg("M12 5l0 14 M5 12l14 0", "ico, coral-ico", 0.85);
        circle.getChildren().add(iconBox(20, plus));

        Label title = new Label("Add a new wish");
        title.getStyleClass().add("h3");
        Label sub = new Label("Pick from the catalog");
        sub.getStyleClass().addAll("muted", "small");

        tile.getChildren().addAll(circle, title, sub);
        return tile;
    }

    private void loadWishImage(String imagePath, ImageView target, Label placeholder, int gen) {
        if (imagePath == null || imagePath.isBlank()) {
            return;
        }
        Image cached = IMAGE_CACHE.get(imagePath);
        if (cached != null) {
            target.setImage(cached);
            placeholder.setVisible(false);
            return;
        }

        ServerConnection.get().send(Protocol.GET_IMAGE, Map.of("image_path", imagePath), reply -> {
            if (!reply.isOk() || gen != renderGeneration) {
                return;
            }
            String base64 = getString(safeData(reply.getData()), "bytes", "");
            if (base64.isBlank()) {
                return;
            }
            IMAGE_DECODER.execute(() -> {
                try {
                    byte[] bytes = Base64.getDecoder().decode(base64);
                    Image img = new Image(new ByteArrayInputStream(bytes));
                    if (img.isError()) {
                        return;
                    }
                    IMAGE_CACHE.put(imagePath, img);
                    Platform.runLater(() -> {
                        if (gen != renderGeneration) {
                            return;
                        }
                        target.setImage(img);
                        placeholder.setVisible(false);
                    });
                } catch (RuntimeException ignored) {
                }
            });
        });
    }

    private void confirmDelete(int wishId, String name, Button btn) {
        if (wishId <= 0) {
            return;
        }
        DeleteWishController.open(wishId, name);
    }

    @FXML
    private void openAddWish() {
        WishEditorController.openAdd();
    }

    private void openEditWish(JsonObject wish) {
        WishEditorController.openEdit(wish);
    }

    @FXML
    private void dismissError() {
        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
    }

    private void showError(String code, JsonObject data) {
        String msg = switch (code == null ? "" : code) {
            case Protocol.HAS_CONTRIBUTIONS -> "You can't delete this wish because friends have already chipped in.";
            case Protocol.NOT_OWNER -> "You can only edit or delete your own wishes.";
            case Protocol.NOT_FOUND -> "This wish no longer exists.";
            case ServerConnection.NO_CONNECTION -> "No connection to the server.";
            case ServerConnection.TIMEOUT -> "The server took too long to respond.";
            default -> "Action failed (" + (code == null ? Protocol.SERVER_ERROR : code) + ").";
        };
        if (data != null && data.has("message") && !data.get("message").isJsonNull()) {
            msg = data.get("message").getAsString();
        }
        errorLabel.setText(msg);
        errorBanner.setVisible(true);
        errorBanner.setManaged(true);
    }

    private static boolean isFunded(JsonObject wish) {
        String status = getString(wish, "status", "");
        if (Protocol.STATUS_FUNDED.equalsIgnoreCase(status)) {
            return true;
        }
        BigDecimal price = getDecimal(wish, "price");
        BigDecimal collected = getDecimal(wish, "collected");
        return price.compareTo(BigDecimal.ZERO) > 0 && collected.compareTo(price) >= 0;
    }

    private static int computePercent(BigDecimal price, BigDecimal collected, JsonObject wish) {
        if (wish.has("percent") && !wish.get("percent").isJsonNull()) {
            return Math.max(0, Math.min(100, wish.get("percent").getAsInt()));
        }
        if (price.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(100,
                collected.multiply(BigDecimal.valueOf(100))
                        .divide(price, 0, java.math.RoundingMode.HALF_UP)
                        .intValue()));
    }

    private static String categoryStyleClass(String category) {
        return switch (category.toLowerCase()) {
            case "tech" -> "cat-tech";
            case "home" -> "cat-home";
            case "books" -> "cat-books";
            case "fashion" -> "cat-fashion";
            case "beauty" -> "cat-beauty";
            default -> "chip-white";
        };
    }

    private static StackPane iconBox(double size, SVGPath path) {
        StackPane box = new StackPane(new Group(path));
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }

    private static SVGPath svg(String content, String styleClass, double scale) {
        SVGPath path = new SVGPath();
        path.setContent(content);
        path.setScaleX(scale);
        path.setScaleY(scale);
        for (String cls : styleClass.split(",")) {
            path.getStyleClass().add(cls.trim());
        }
        return path;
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

    private static String getString(JsonObject obj, String key, String fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : fallback;
    }

    private static BigDecimal getDecimal(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return BigDecimal.ZERO;
        }
        try {
            return obj.get(key).getAsBigDecimal();
        } catch (RuntimeException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String formatMoney(BigDecimal amount) {
        BigDecimal stripped = amount.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return String.format(Locale.ENGLISH, "%,d", stripped.toBigInteger());
        }
        return String.format(Locale.ENGLISH, "%,.2f", stripped);
    }
}