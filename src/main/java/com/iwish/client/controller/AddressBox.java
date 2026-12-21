package com.iwish.client.controller;

import com.iwish.client.util.NgrokAddress;
import com.iwish.client.util.Settings;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;

/**
 * The server address on C01, C02 and C16. It is either the server's IP and port (same network)
 * or an ngrok tcp address pasted from the server PC (another network). Both are saved on this PC.
 */
final class AddressBox {

    private final TextField host;
    private final TextField port;
    private final TextField ngrok;
    private final ToggleButton ipMode;
    private final ToggleButton ngrokMode;
    private final Node ipFields;
    private final Node ngrokFields;

    AddressBox(TextField host, TextField port, TextField ngrok,
               ToggleButton ipMode, ToggleButton ngrokMode, Node ipFields, Node ngrokFields) {
        this.host = host;
        this.port = port;
        this.ngrok = ngrok;
        this.ipMode = ipMode;
        this.ngrokMode = ngrokMode;
        this.ipFields = ipFields;
        this.ngrokFields = ngrokFields;

        host.setText(Settings.host());
        port.setText(Settings.port());
        ngrok.setText(Settings.ngrok());
        ngrok.setPromptText(NgrokAddress.EXAMPLE);
        (Settings.useNgrok() ? ngrokMode : ipMode).setSelected(true);
        showFields();

        host.focusedProperty().addListener((o, a, focused) -> {
            if (!focused && !windowLeft(host)) {
                Settings.setHost(host.getText());
                host.setText(Settings.host());
            }
        });
        port.focusedProperty().addListener((o, a, focused) -> {
            if (!focused && !windowLeft(port)) {
                Settings.setPort(port.getText());
                port.setText(Settings.port());
            }
        });
        // A wrong ngrok address stays in the box, so Test can say what is wrong with it
        ngrok.focusedProperty().addListener((o, a, focused) -> {
            if (!focused && !windowLeft(ngrok)) {
                Settings.setNgrok(ngrok.getText());
            }
        });
        ipMode.getToggleGroup().selectedToggleProperty().addListener((o, old, picked) -> pick(old, picked));
    }

    private void pick(Toggle old, Toggle picked) {
        if (picked == null) {
            old.setSelected(true); // one of the two is always on
            return;
        }
        Settings.setUseNgrok(picked == ngrokMode);
        showFields();
    }

    private void showFields() {
        boolean useNgrok = ngrokMode.isSelected();
        ipFields.setVisible(!useNgrok);
        ipFields.setManaged(!useNgrok);
        ngrokFields.setVisible(useNgrok);
        ngrokFields.setManaged(useNgrok);
    }

    boolean usesNgrok() {
        return ngrokMode.isSelected();
    }

    /** The host to connect to, empty if the box has none. */
    String host() {
        if (usesNgrok()) {
            NgrokAddress a = NgrokAddress.parse(ngrok.getText());
            return a == null ? "" : a.host();
        }
        return host.getText().strip();
    }

    /** The port to connect to, -1 if the box has no valid one. */
    int port() {
        if (usesNgrok()) {
            NgrokAddress a = NgrokAddress.parse(ngrok.getText());
            return a == null ? -1 : a.port();
        }
        try {
            return Integer.parseInt(port.getText().strip());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** What is wrong with the ngrok address, or null. The IP and port keep their old checks. */
    String problem() {
        return usesNgrok() ? NgrokAddress.problem(ngrok.getText()) : null;
    }

    /** Called after a good connection: pressing Enter doesn't leave the box, so save here too. */
    void save() {
        if (usesNgrok()) {
            Settings.setNgrok(ngrok.getText());
        } else {
            Settings.setHost(host.getText());
            Settings.setPort(port.getText());
        }
    }

    void setDisable(boolean off) {
        host.setDisable(off);
        port.setDisable(off);
        ngrok.setDisable(off);
        ipMode.setDisable(off);
        ngrokMode.setDisable(off);
    }

    // Closing the app or switching to another one also takes the focus away, but the user isn't done typing
    private static boolean windowLeft(TextField field) {
        return field.getScene() != null && field.getScene().getWindow() != null
                && !field.getScene().getWindow().isFocused();
    }
}
