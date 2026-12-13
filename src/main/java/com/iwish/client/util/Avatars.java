package com.iwish.client.util;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

/** The protocol sends an avatar as an id ("1", "2", ...). On screen it is a coloured circle with the first letter. */
public final class Avatars {

    private static final String[] COLORS = {
        "#FF6B57", "#7B61FF", "#2BB89A", "#E0A100", "#3B82C4", "#C2185B", "#8E5BD9", "#D9480F"
    };

    private Avatars() {
    }

    public static Color color(String avatarId) {
        int n = 1;
        try {
            n = Integer.parseInt(avatarId.strip());
        } catch (RuntimeException e) {
            // null or not a number: use the first colour
        }
        return Color.web(COLORS[Math.floorMod(n - 1, COLORS.length)]);
    }

    public static String initial(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        return name.strip().substring(0, 1).toUpperCase();
    }

    /** Fills an avatar from FXML: a StackPane holding a Circle and a Label. */
    public static void paint(StackPane avatar, String avatarId, String name) {
        for (Node n : avatar.getChildren()) {
            if (n instanceof Circle c) {
                c.setFill(color(avatarId));
            } else if (n instanceof Label l) {
                l.setText(initial(name));
            }
        }
    }
}
