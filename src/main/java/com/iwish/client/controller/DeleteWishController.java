package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.util.Map;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

public class DeleteWishController {

    @FXML private Label headingLabel;
    @FXML private Label errorLabel;
    @FXML private Button cancelButton;
    @FXML private Button keepButton;
    @FXML private Button confirmButton;

    private int wishId;
    private String wishName = "";
    private boolean busy;

    /** Opens C09 for one wish from C07. */
    public static DeleteWishController open(int wishId, String wishName) {
        FXMLLoader loader = Navigator.show(Screen.C09_DELETEWISH);
        DeleteWishController controller = loader.getController();
        controller.setWish(wishId, wishName);
        return controller;
    }

    public void setWish(int wishId, String wishName) {
        this.wishId = wishId;
        this.wishName = wishName == null ? "" : wishName.strip();
        headingLabel.setText(this.wishName.isEmpty()
                ? "Delete this wish?"
                : "Delete " + this.wishName + "?");
        hideError();
    }

    @FXML
    private void onCancel() {
        if (!busy) {
            Navigator.show(Screen.C07_MYWISHES);
        }
    }

    @FXML
    private void onConfirmDelete() {
        if (busy || wishId <= 0) {
            return;
        }
        hideError();
        setBusy(true);

        ServerConnection.get().send(Protocol.DELETE_WISH, Map.of("wish_id", wishId), reply -> runOnFx(() -> {
            setBusy(false);
            if (!reply.isOk()) {
                showServerError(reply.getCode(), reply.getData());
                return;
            }
            Navigator.show(Screen.C07_MYWISHES);
        }));
    }

    private void setBusy(boolean value) {
        busy = value;
        cancelButton.setDisable(value);
        keepButton.setDisable(value);
        confirmButton.setDisable(value);
    }

    private void showServerError(String code, JsonObject data) {
        String msg = switch (code == null ? "" : code) {
            case Protocol.HAS_CONTRIBUTIONS -> "You can't delete this wish because friends have already chipped in.";
            case Protocol.NOT_OWNER -> "You can only delete your own wishes.";
            case Protocol.NOT_FOUND -> "This wish no longer exists.";
            case ServerConnection.NO_CONNECTION -> "No connection to the server.";
            case ServerConnection.TIMEOUT -> "The server took too long to respond.";
            default -> "Could not delete wish (" + (code == null ? Protocol.SERVER_ERROR : code) + ").";
        };
        if (data != null && data.has("message") && !data.get("message").isJsonNull()) {
            msg = data.get("message").getAsString();
        }
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private static void runOnFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }
}