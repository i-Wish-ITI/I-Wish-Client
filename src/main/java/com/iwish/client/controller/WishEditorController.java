package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

public class WishEditorController {

    private static final Map<String, Image> IMAGE_CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService IMAGE_DECODER = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "catalog-image-decode");
        t.setDaemon(true);
        return t;
    });

    @FXML private Label headingLabel;
    @FXML private Label subtitleLabel;
    @FXML private Button closeButton;
    @FXML private TextField searchField;
    @FXML private ToggleGroup categoryGroup;
    @FXML private ToggleButton chipAll;
    @FXML private FlowPane catalogGrid;
    @FXML private VBox priceBox;
    @FXML private TextField priceField;
    @FXML private TextField noteField;
    @FXML private Label errorLabel;
    @FXML private Button saveButton;

    private final List<JsonObject> catalogItems = new ArrayList<>();
    private final Map<Integer, VBox> tileNodes = new LinkedHashMap<>();

    private Integer editingWishId;
    private Integer selectedCatalogId;
    private BigDecimal selectedCatalogPrice;
    private boolean busy;
    private boolean editMode;

    /** Opens C08 in Add mode. */
    public static WishEditorController openAdd() {
        FXMLLoader loader = Navigator.show(Screen.C08_WISHEDITOR);
        WishEditorController controller = loader.getController();
        controller.configureAdd();
        return controller;
    }

    /** Opens C08 in Edit mode for an existing wish from C07. */
    public static WishEditorController openEdit(JsonObject wish) {
        FXMLLoader loader = Navigator.show(Screen.C08_WISHEDITOR);
        WishEditorController controller = loader.getController();
        controller.configureEdit(wish);
        return controller;
    }

    @FXML
    private void initialize() {
        categoryGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null) {
                categoryGroup.selectToggle(chipAll);
                return;
            }
            loadCatalog();
        });
        loadCatalog();
    }

    public void configureAdd() {
        editMode = false;
        editingWishId = null;
        selectedCatalogId = null;
        selectedCatalogPrice = null;

        headingLabel.setText("Add a wish");

        priceBox.setVisible(false);
        priceBox.setManaged(false);
        searchField.setDisable(false);
        setCatalogFilterEnabled(true);

        noteField.clear();
        searchField.clear();

        categoryGroup.selectToggle(chipAll);

        hideError();
        loadCatalog();
    }

    public void configureEdit(JsonObject wish) {
        if (wish == null) {
            configureAdd();
            return;
        }

        editMode = true;

        editingWishId = getInt(wish, "id", 0);
        selectedCatalogId = getInt(wish, "catalog_item_id", 0);

        BigDecimal currentPrice = getDecimal(wish, "price");
        selectedCatalogPrice = currentPrice;

        headingLabel.setText("Edit wish");

        priceBox.setVisible(true);
        priceBox.setManaged(true);
        searchField.setDisable(true);
        setCatalogFilterEnabled(false);

        priceField.setText(formatPlain(currentPrice));
        noteField.setText(getString(wish, "note", ""));

        searchField.clear();
        categoryGroup.selectToggle(chipAll);

        hideError();

        loadCatalog();
    }
    
    private void setCatalogFilterEnabled(boolean enabled) {
        if (searchField != null) {
            searchField.setDisable(!enabled);
        }
        if (categoryGroup != null) {
            for (Toggle t : categoryGroup.getToggles()) {
                if (t instanceof ToggleButton tb) {
                    tb.setDisable(!enabled);
                }
            }
        }
    }

    @FXML
    private void onSearchChanged() {
        loadCatalog();
    }

    private void loadCatalog() {
        Map<String, Object> payload = new LinkedHashMap<>();
        String q = searchField.getText() == null ? "" : searchField.getText().strip();
        if (!q.isEmpty()) {
            payload.put("query", q);
        }
        String cat = currentCategory();
        if (!cat.isEmpty()) {
            payload.put("category", cat);
        }

        ServerConnection.get().send(Protocol.GET_CATALOG, payload, reply -> runOnFx(() -> {
            if (!reply.isOk()) {
                showServerError(reply.getCode(), reply.getData());
                return;
            }
            catalogItems.clear();
            JsonObject data = safeData(reply.getData());
            JsonArray items = data.has("items") && data.get("items").isJsonArray()
                    ? data.get("items").getAsJsonArray() : new JsonArray();
            for (JsonElement el : items) {
                if (el.isJsonObject()) {
                    JsonObject item = el.getAsJsonObject();

                    // In edit mode, show only the catalog item
                    // associated with the current wish.
                    if (editMode) {
                        int itemId = getInt(item, "id", 0);

                        if (itemId != selectedCatalogId) {
                            continue;
                        }
                    }

                    catalogItems.add(item);
                }
            }
            renderCatalog();
        }));
    }

    private void renderCatalog() {
        catalogGrid.getChildren().clear();
        tileNodes.clear();

        if (catalogItems.isEmpty()) {
            Label empty = new Label("No catalog items match your filter.");
            empty.getStyleClass().addAll("muted", "small");
            catalogGrid.getChildren().add(empty);
            return;
        }

        for (JsonObject item : catalogItems) {
            int itemId = getInt(item, "id", 0);
            String name = getString(item, "name", "Item");
            String brand = getString(item, "brand", getString(item, "category", ""));
            String imagePath = getString(item, "image_path", "");
            BigDecimal price = getDecimal(item, "price");

            VBox tile = new VBox(8.0);
            tile.getStyleClass().add("catalog-tile");
            tile.setPrefWidth(165.0);
            tile.setMinWidth(145.0);
            tile.setMaxWidth(162.0);

            StackPane media = new StackPane();
            media.getStyleClass().add("media-tint");
            media.setPrefHeight(104.0);
            media.setMinHeight(104.0);
            media.setMaxHeight(104.0);

            Label placeholder = new Label("Loading...");
            placeholder.getStyleClass().addAll("muted", "tiny");
            media.getChildren().add(placeholder);

            ImageView imgView = new ImageView();
            imgView.setFitWidth(136.0);
            imgView.setFitHeight(104.0);
            imgView.setPreserveRatio(false);
            imgView.setSmooth(true);
            media.getChildren().add(imgView);
            loadCatalogImage(imagePath, imgView, placeholder);

            StackPane tick = new StackPane();
            tick.getStyleClass().add("pick-tick");
            tick.setVisible(false);
            SVGPath check = new SVGPath();
            check.setContent("M5 12l5 5l10 -10");
            check.setScaleX(0.55);
            check.setScaleY(0.55);
            check.getStyleClass().addAll("ico", "white-ico");
            tick.getChildren().add(new Group(check));
            StackPane.setAlignment(tick, Pos.TOP_RIGHT);
            StackPane.setMargin(tick, new Insets(6.0));
            media.getChildren().add(tick);

            Label title = new Label(name);
            title.getStyleClass().add("bold");
            title.setWrapText(true);
            title.setMinHeight(38.0);

            String meta = "EGP " + formatMoney(price) + (brand.isBlank() ? "" : " · " + brand);
            Label sub = new Label(meta);
            sub.getStyleClass().addAll("muted", "tiny");
            sub.setWrapText(true);

            tile.getChildren().addAll(media, title, sub);
            tile.setOnMouseClicked(e -> {
                selectedCatalogId = itemId;
                selectedCatalogPrice = price;
                if (editingWishId == null || priceField.getText().isBlank()) {
                    priceField.setText(formatPlain(price));
                }
                hideError();
                highlightSelectedTile();
            });

            tileNodes.put(itemId, tile);
            catalogGrid.getChildren().add(tile);
        }

        highlightSelectedTile();
    }

    private void highlightSelectedTile() {
        for (Map.Entry<Integer, VBox> entry : tileNodes.entrySet()) {
            VBox tile = entry.getValue();
            boolean selected = selectedCatalogId != null && selectedCatalogId.equals(entry.getKey());
            tile.getStyleClass().remove("selected");
            if (selected) {
                tile.getStyleClass().add("selected");
            }
            // Last child of media (child 0) is the pick tick
            if (!tile.getChildren().isEmpty() && tile.getChildren().get(0) instanceof StackPane media
                    && !media.getChildren().isEmpty()
                    && media.getChildren().get(media.getChildren().size() - 1) instanceof StackPane tick) {
                tick.setVisible(selected);
            }
        }
    }

    private void loadCatalogImage(String imagePath, ImageView target, Label placeholder) {
        if (imagePath == null || imagePath.isBlank()) {
            placeholder.setText("No image");
            return;
        }
        Image cached = IMAGE_CACHE.get(imagePath);
        if (cached != null) {
            target.setImage(cached);
            placeholder.setVisible(false);
            return;
        }

        ServerConnection.get().send(Protocol.GET_IMAGE, Map.of("image_path", imagePath), reply -> {
            if (!reply.isOk()) {
                runOnFx(() -> placeholder.setText("Preview"));
                return;
            }
            String base64 = getString(safeData(reply.getData()), "bytes", "");
            if (base64.isBlank()) {
                runOnFx(() -> placeholder.setText("Preview"));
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
                        target.setImage(img);
                        placeholder.setVisible(false);
                    });
                } catch (RuntimeException ignored) {
                }
            });
        });
    }

    @FXML
    private void onSave() {
        if (busy) {
            return;
        }
        hideError();
        String note = noteField.getText() == null ? "" : noteField.getText().strip();

        if (editingWishId == null) {
            if (selectedCatalogId == null || selectedCatalogId <= 0) {
                showError("Pick an item from the catalog first.");
                return;
            }
            BigDecimal price = selectedCatalogPrice != null && selectedCatalogPrice.compareTo(BigDecimal.ZERO) > 0
                    ? selectedCatalogPrice
                    : BigDecimal.ONE;

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("catalog_item_id", selectedCatalogId);
            body.put("price", price);
            body.put("note", note);

            setBusy(true);
            ServerConnection.get().send(Protocol.ADD_WISH, body, reply -> runOnFx(() -> {
                setBusy(false);
                if (!reply.isOk()) {
                    showServerError(reply.getCode(), reply.getData());
                    return;
                }
                Navigator.show(Screen.C07_MYWISHES);
            }));
        } else {
            BigDecimal price = parsePrice(priceField.getText());
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                showError("Enter a valid price greater than 0.");
                return;
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("wish_id", editingWishId);
            body.put("price", price);
            body.put("note", note);

            setBusy(true);
            ServerConnection.get().send(Protocol.UPDATE_WISH, body, reply -> runOnFx(() -> {
                setBusy(false);
                if (!reply.isOk()) {
                    showServerError(reply.getCode(), reply.getData());
                    return;
                }
                Navigator.show(Screen.C07_MYWISHES);
            }));
        }
    }

    @FXML
    private void onCancel() {
        Navigator.show(Screen.C07_MYWISHES);
    }

    private void setBusy(boolean value) {
        busy = value;
        saveButton.setDisable(value);
        closeButton.setDisable(value);
    }

    private String currentCategory() {
        Toggle selected = categoryGroup.getSelectedToggle();
        if (selected == null || selected.getUserData() == null) {
            return "";
        }
        return selected.getUserData().toString();
    }

    private void showServerError(String code, JsonObject data) {
        String msg = switch (code == null ? "" : code) {
            case Protocol.DUPLICATE_ITEM -> "This item is already in your wish list.";
            case Protocol.INVALID_PRICE -> "Enter a valid price.";
            case Protocol.PRICE_BELOW_COLLECTED -> "Price cannot be lower than what friends have already chipped in.";
            case Protocol.NOT_OWNER -> "You can only edit your own wishes.";
            case Protocol.NOT_FOUND -> "This wish or catalog item no longer exists.";
            case ServerConnection.NO_CONNECTION -> "No connection to the server.";
            case ServerConnection.TIMEOUT -> "The server took too long to respond.";
            default -> "Could not save wish (" + (code == null ? Protocol.SERVER_ERROR : code) + ").";
        };
        if (data != null && data.has("message") && !data.get("message").isJsonNull()) {
            msg = data.get("message").getAsString();
        }
        showError(msg);
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private static BigDecimal parsePrice(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.replace("EGP", "").replace(",", "").trim();
        if (clean.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(clean);
        } catch (NumberFormatException e) {
            return null;
        }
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

    private static String formatPlain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() <= 0 ? stripped.toBigInteger().toString() : stripped.toPlainString();
    }

    private static String formatMoney(BigDecimal amount) {
        BigDecimal stripped = amount.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return String.format(Locale.ENGLISH, "%,d", stripped.toBigInteger());
        }
        return String.format(Locale.ENGLISH, "%,.2f", stripped);
    }
}