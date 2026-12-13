package com.iwish.client.util;

import java.io.IOException;
import java.net.URL;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Stage;

/** Swaps the window's content between screens. */
public final class Navigator {

    private static Stage stage;

    private Navigator() {
    }

    private static final String BASE = "/com/iwish/client/";
    private static final String[] FONTS = {
        "Manrope-Medium.ttf", "Manrope-Bold.ttf", "Manrope-ExtraBold.ttf",
        "Sora-Regular.ttf", "Sora-SemiBold.ttf", "Sora-Bold.ttf"
    };

    /** Call once from start(): loads the bundled fonts and sets the window icon. */
    public static void init(Stage primaryStage) {
        stage = primaryStage;
        for (String f : FONTS) {
            Font.loadFont(Navigator.class.getResourceAsStream(BASE + "fonts/" + f), 14);
        }
        for (String size : new String[] {"64", "128", "256"}) {
            stage.getIcons().add(new Image(Navigator.class.getResourceAsStream(BASE + "images/logo-" + size + ".png")));
        }
    }

    /** Loads the screen's FXML and shows it; returns the FXMLLoader so the caller can reach the controller. */
    public static FXMLLoader show(Screen screen) {
        URL url = Navigator.class.getResource("/com/iwish/client/" + screen.fxml());
        if (url == null) {
            throw new IllegalStateException("Missing FXML: " + screen.fxml());
        }
        FXMLLoader loader = new FXMLLoader(url);
        Parent root;
        try {
            root = loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load " + screen.fxml(), e);
        }
        Scene scene = new Scene(root, 1100, 700);
        scene.getStylesheets().add(Navigator.class.getResource("/com/iwish/client/css/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.setTitle("i-Wish | " + screen.title());
        return loader;
    }
}
