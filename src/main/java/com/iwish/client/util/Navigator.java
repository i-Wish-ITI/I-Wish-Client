package com.iwish.client.util;

import com.iwish.client.controller.ShellController;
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

    private static final String SHELL = "fxml/C03_Shell.fxml";

    private static Stage stage;
    private static ShellController shell;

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

    /**
     * Shows a screen and returns its FXMLLoader so the caller can reach the controller.
     * C01 and C02 fill the window. Every other screen goes inside the C03 shell (sidebar + top bar),
     * so its FXML is only the page. Build it at 856 x 615 (the default 1100 x 700 window)
     * and check it still fits 716 x 527 (the smallest window). The empty screens are already that size.
     */
    public static FXMLLoader show(Screen screen) {
        shown++;
        if (!screen.inShell()) {
            if (shell != null) {
                shell.dispose();
            }
            shell = null; // the next sign in builds a new shell for the new user
            FXMLLoader loader = loader(screen.fxml());
            setScene(load(loader));
            stage.setTitle("i-Wish | " + screen.title());
            return loader;
        }
        if (shell == null) {
            FXMLLoader shellLoader = loader(SHELL);
            setScene(load(shellLoader));
            shell = shellLoader.getController();
        }
        // Title, sidebar and top bar first, so the page can change them while it loads (setSubtitle)
        shell.enter(screen);
        FXMLLoader loader = loader(screen.fxml());
        shell.setPage(load(loader));
        stage.setTitle("i-Wish | " + screen.title());
        return loader;
    }

    private static int shown;

    /**
     * Counts the screens shown so far. A page keeps the number it was built with, and a late reply
     * checks {@link #stillOn(int)} before it touches the shell, so it can't write on the next page.
     */
    public static int page() {
        return shown;
    }

    /** True while the page built with this number is still the one on screen. */
    public static boolean stillOn(int page) {
        return page == shown;
    }

    /** The shell on screen, or null on Sign in / Register. Use it for the sidebar badges. */
    public static ShellController shell() {
        return shell;
    }

    private static FXMLLoader loader(String fxml) {
        URL url = Navigator.class.getResource(BASE + fxml);
        if (url == null) {
            throw new IllegalStateException("Missing FXML: " + fxml);
        }
        return new FXMLLoader(url);
    }

    private static Parent load(FXMLLoader loader) {
        try {
            return loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load " + loader.getLocation(), e);
        }
    }

    private static void setScene(Parent root) {
        Scene scene = new Scene(root, 1100, 700);
        scene.getStylesheets().add(Navigator.class.getResource(BASE + "css/theme.css").toExternalForm());
        stage.setScene(scene);
    }
}
