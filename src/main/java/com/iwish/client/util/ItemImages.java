package com.iwish.client.util;

import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** The catalog pictures. They are on the server, so each one is asked for once and kept. */
public final class ItemImages {

    private static final Map<String, Image> LOADED = new HashMap<>();

    /** At least this much of a picture always shows, the rest can be cut to fill the box. */
    private static final double MIN_SHOWN = 0.8;

    private ItemImages() {
    }

    /** Keeps the picture filling its box without stretching it, also when the box changes size. */
    public static void fit(Region box, ImageView view) {
        // Not managed, or the picture would stop the box from getting smaller again
        view.setManaged(false);
        view.setPreserveRatio(false);
        view.setSmooth(true);
        box.widthProperty().addListener((o, a, b) -> place(box, view));
        box.heightProperty().addListener((o, a, b) -> place(box, view));
        view.imageProperty().addListener((o, a, b) -> place(box, view));
        place(box, view);
    }

    private static void place(Region box, ImageView view) {
        Image img = view.getImage();
        double w = box.getWidth();
        double h = box.getHeight();
        if (img == null || img.getWidth() <= 0 || w <= 0 || h <= 0) {
            return;
        }
        double fill = Math.max(w / img.getWidth(), h / img.getHeight());
        double whole = Math.min(w / img.getWidth(), h / img.getHeight());
        double scale = Math.min(fill, whole / MIN_SHOWN);
        double shownW = Math.min(img.getWidth(), w / scale);
        double shownH = Math.min(img.getHeight(), h / scale);
        view.setViewport(new Rectangle2D((img.getWidth() - shownW) / 2, (img.getHeight() - shownH) / 2,
                shownW, shownH));
        view.setFitWidth(shownW * scale);
        view.setFitHeight(shownH * scale);
        view.setX((w - shownW * scale) / 2);
        view.setY((h - shownH * scale) / 2);
        // The space left at the sides gets the picture's own background color
        Color edge = img.getPixelReader().getColor(0, (int) (img.getHeight() / 2));
        box.setStyle(edge.getOpacity() < 1 ? "" : String.format("-fx-background-color: #%02x%02x%02x;",
                Math.round(edge.getRed() * 255), Math.round(edge.getGreen() * 255), Math.round(edge.getBlue() * 255)));
    }

    /** Puts the picture in the view when it arrives. With no picture the view stays empty. */
    public static void load(String path, ImageView view) {
        if (path == null || path.isBlank()) {
            return;
        }
        Image known = LOADED.get(path);
        if (known != null) {
            view.setImage(known);
            return;
        }
        ServerConnection.get().send(Protocol.GET_IMAGE, Map.of("image_path", path), reply -> {
            if (!reply.isOk()) {
                return;
            }
            byte[] bytes = Base64.getDecoder().decode(reply.getData().get("bytes").getAsString());
            Image image = new Image(new ByteArrayInputStream(bytes));
            if (!image.isError()) {
                LOADED.put(path, image);
                view.setImage(image);
            }
        });
    }
}
