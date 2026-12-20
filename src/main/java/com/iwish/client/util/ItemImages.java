package com.iwish.client.util;

import com.iwish.client.net.ServerConnection;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** The catalog pictures. They are on the server, so each one is asked for once and kept. */
public final class ItemImages {

    private static final String GET_IMAGE = "GET_IMAGE";
    private static final Map<String, Image> LOADED = new HashMap<>();

    private ItemImages() {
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
        ServerConnection.get().send(GET_IMAGE, Map.of("image_path", path), reply -> {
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
