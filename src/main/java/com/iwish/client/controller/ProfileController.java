package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Settings;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

/** C16 Profile and settings: GET_PROFILE, UPDATE_PROFILE, CHANGE_PASSWORD, and the settings kept on this PC. */
public class ProfileController {

    private static final int AVATARS = 8;

    @FXML private StackPane avatar;
    @FXML private Label nameTitle;
    @FXML private Label emailText;
    @FXML private Button avatarButton;
    @FXML private HBox avatarPicker;
    @FXML private TextField name;
    @FXML private DatePicker birthday;
    @FXML private Button saveButton;
    @FXML private Label profileMessage;
    @FXML private PasswordField oldPassword;
    @FXML private PasswordField newPassword;
    @FXML private Button passwordButton;
    @FXML private Label passwordMessage;
    @FXML private ToggleButton showOnline;
    @FXML private ToggleButton sound;
    @FXML private ToggleButton videos;
    @FXML private TextField host;
    @FXML private TextField port;
    @FXML private TextField ngrok;
    @FXML private ToggleButton ipMode;
    @FXML private ToggleButton ngrokMode;
    @FXML private HBox ipFields;
    @FXML private VBox ngrokFields;
    @FXML private VBox page;
    @FXML private HBox columns;
    @FXML private VBox settingsCard;

    // The profile as the server last sent it. The online switch saves with these values,
    // so a name that is typed but not saved yet is not sent with it.
    private JsonObject saved;
    private String avatarId;

    @FXML
    private void initialize() {
        avatarId = Session.avatar();
        showIdentity(Session.fullName(), Session.email());
        name.setText(Session.fullName());
        birthday.setDayCellFactory(p -> new javafx.scene.control.DateCell() {
            @Override
            public void updateItem(LocalDate day, boolean empty) {
                super.updateItem(day, empty);
                setDisable(empty || day.isAfter(LocalDate.now()));
            }
        });
        buildAvatarPicker();

        sound.setSelected(Settings.soundOnAlerts());
        videos.setSelected(Settings.playVideosRightAway());
        sound.selectedProperty().addListener((o, a, b) -> Settings.setSoundOnAlerts(b));
        videos.selectedProperty().addListener((o, a, b) -> Settings.setPlayVideosRightAway(b));
        new AddressBox(host, port, ngrok, ipMode, ngrokMode, ipFields, ngrokFields);

        page.widthProperty().addListener((o, a, w) -> placeSettings(w.doubleValue()));

        setBusy(true);
        ServerConnection.get().send(Protocol.GET_PROFILE, null, reply -> {
            if (reply.isOk()) {
                fill(reply.getData(), true);
            } else {
                say(profileMessage, false, "Your profile didn't load. Open this page again.");
            }
            setBusy(false); // after fill, Save stays off while there is no profile
        });
    }

    // Side by side like the design, or Settings under My profile when the page is too narrow for both
    private void placeSettings(double width) {
        boolean narrow = width < 760;
        if (narrow && settingsCard.getParent() == columns) {
            columns.getChildren().remove(settingsCard);
            page.getChildren().add(settingsCard);
            settingsCard.setMaxWidth(Double.MAX_VALUE);
        } else if (!narrow && settingsCard.getParent() == page) {
            page.getChildren().remove(settingsCard);
            columns.getChildren().add(settingsCard);
            settingsCard.setMaxWidth(300);
        }
    }

    // ---------- profile ----------

    // form = false after the online switch: what is typed in the form is left alone
    private void fill(JsonObject p, boolean form) {
        saved = p;
        String fullName = p.get("full_name").getAsString();
        String mail = p.get("email").getAsString();
        showOnline.setSelected(p.get("show_online").getAsBoolean());
        if (form) {
            avatarId = p.get("avatar").getAsString();
            name.setText(fullName);
            birthday.setValue(p.has("birthday") ? LocalDate.parse(p.get("birthday").getAsString()) : null);
            showIdentity(fullName, mail);
            markAvatar();
        }
        Session.update(fullName, mail, p.get("avatar").getAsString());
        if (Navigator.shell() != null) {
            Navigator.shell().refreshMe();
        }
    }

    private void showIdentity(String fullName, String mail) {
        nameTitle.setText(fullName);
        emailText.setText(mail + " · email can't be changed");
        Avatars.paint(avatar, avatarId, fullName);
    }

    @FXML
    private void saveProfile() {
        clear(profileMessage, name, birthday.getEditor());
        String fullName = name.getText().strip();
        if (fullName.length() < 2 || fullName.length() > 40) {
            fieldError(name, profileMessage, "Enter your full name (2 to 40 letters).");
            return;
        }
        LocalDate day;
        try {
            day = readBirthday();
        } catch (RuntimeException e) {
            fieldError(birthday.getEditor(), profileMessage, "Pick your birthday from the calendar, or leave it empty.");
            return;
        }
        if (day != null && day.isAfter(LocalDate.now())) {
            fieldError(birthday.getEditor(), profileMessage, "Your birthday can't be in the future.");
            return;
        }
        boolean online = saved != null ? saved.get("show_online").getAsBoolean() : showOnline.isSelected();
        update(fullName, day, avatarId, online, true, "Profile saved.");
    }

    @FXML
    private void showOnlineChanged() {
        if (saved == null) {
            showOnline.setSelected(!showOnline.isSelected());
            return;
        }
        LocalDate day = saved.has("birthday") ? LocalDate.parse(saved.get("birthday").getAsString()) : null;
        update(saved.get("full_name").getAsString(), day, saved.get("avatar").getAsString(), showOnline.isSelected(), false,
                showOnline.isSelected() ? "Friends can see when you are online." : "Friends won't see when you are online.");
    }

    private void update(String fullName, LocalDate day, String avatarValue, boolean online, boolean form, String done) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("full_name", fullName);
        if (day != null) {
            data.put("birthday", day.toString());
        }
        data.put("avatar", avatarValue);
        data.put("show_online", online);
        setBusy(true);
        ServerConnection.get().send(Protocol.UPDATE_PROFILE, data, reply -> {
            setBusy(false);
            if (reply.isOk()) {
                fill(reply.getData(), form);
                say(profileMessage, true, done);
                return;
            }
            if (saved != null) {
                showOnline.setSelected(saved.get("show_online").getAsBoolean());
            }
            if (Protocol.INVALID_DATA.equals(reply.getCode()) && reply.getData() != null && reply.getData().has("field")) {
                switch (reply.getData().get("field").getAsString()) {
                    case "full_name" -> fieldError(name, profileMessage, "Enter your full name (2 to 40 letters).");
                    case "birthday" -> fieldError(birthday.getEditor(), profileMessage, "Your birthday can't be in the future.");
                    default -> say(profileMessage, false, "Pick another avatar.");
                }
            } else {
                say(profileMessage, false, AuthForm.messageFor(reply));
            }
        });
    }

    private LocalDate readBirthday() {
        String text = birthday.getEditor().getText().strip();
        if (text.isEmpty()) {
            birthday.setValue(null);
            return null;
        }
        LocalDate day = birthday.getConverter().fromString(text);
        birthday.setValue(day);
        return day;
    }

    // ---------- avatar ----------

    @FXML
    private void toggleAvatars() {
        boolean show = !avatarPicker.isVisible();
        avatarPicker.setVisible(show);
        avatarPicker.setManaged(show);
    }

    // One coloured circle per avatar id. Picking one shows it right away; Save profile sends it.
    private void buildAvatarPicker() {
        for (int i = 1; i <= AVATARS; i++) {
            String id = String.valueOf(i);
            Circle ring = new Circle(18);
            ring.getStyleClass().add("ring-gold");
            StackPane choice = new StackPane(ring, new Circle(15, Avatars.color(id)));
            choice.setUserData(id);
            choice.setStyle("-fx-cursor: hand;");
            choice.setAccessibleText("Avatar " + id);
            choice.setOnMouseClicked(e -> {
                avatarId = id;
                Avatars.paint(avatar, avatarId, name.getText());
                markAvatar();
                say(profileMessage, true, "Press Save profile to keep it.");
            });
            avatarPicker.getChildren().add(choice);
        }
        markAvatar();
    }

    private void markAvatar() {
        for (Node n : avatarPicker.getChildren()) {
            ((StackPane) n).getChildren().get(0).setVisible(n.getUserData().equals(avatarId));
        }
    }

    // ---------- password ----------

    @FXML
    private void changePassword() {
        clear(passwordMessage, oldPassword, newPassword);
        if (oldPassword.getText().isEmpty()) {
            fieldError(oldPassword, passwordMessage, "Enter your old password.");
            return;
        }
        String next = newPassword.getText();
        if (next.length() < 8 || next.length() > 100) {
            fieldError(newPassword, passwordMessage, "Use at least 8 characters for your new password.");
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("old_password", oldPassword.getText());
        data.put("new_password", next);
        setBusy(true);
        ServerConnection.get().send(Protocol.CHANGE_PASSWORD, data, reply -> {
            setBusy(false);
            if (reply.isOk()) {
                oldPassword.clear();
                newPassword.clear();
                say(passwordMessage, true, "Password changed.");
            } else if (Protocol.WRONG_PASSWORD.equals(reply.getCode())) {
                fieldError(oldPassword, passwordMessage, "Your old password is wrong.");
            } else if (Protocol.INVALID_DATA.equals(reply.getCode())) {
                fieldError(newPassword, passwordMessage, "Use at least 8 characters for your new password.");
            } else {
                say(passwordMessage, false, AuthForm.messageFor(reply));
            }
        });
    }

    // ---------- sign out ----------

    @FXML
    private void signOut() {
        Navigator.shell().signOut();
    }

    // ---------- helpers ----------

    private void setBusy(boolean busy) {
        // Saving sends the whole profile, so not before it has loaded: it would clear the birthday
        saveButton.setDisable(busy || saved == null);
        passwordButton.setDisable(busy);
        showOnline.setDisable(busy);
        avatarButton.setDisable(busy);
    }

    private static void say(Label label, boolean ok, String text) {
        label.setText(text);
        label.getStyleClass().removeAll("text-mint", "text-coral");
        label.getStyleClass().add(ok ? "text-mint" : "text-coral");
    }

    private static void fieldError(Control field, Label label, String text) {
        field.getStyleClass().add("error");
        say(label, false, text);
    }

    private static void clear(Label label, Control... fields) {
        label.setText("");
        for (Control f : fields) {
            f.getStyleClass().remove("error");
        }
    }
}
