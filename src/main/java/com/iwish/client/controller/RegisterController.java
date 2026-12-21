package com.iwish.client.controller;

import com.iwish.client.model.Session;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.control.Control;
import javafx.scene.control.DateCell;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;

/** C02 Register. */
public class RegisterController extends AuthForm {

    // The design has no avatar picker here, so everyone starts with avatar 1 (the schema default)
    // and changes it later in C16 Profile
    private static final String FIRST_AVATAR = "1";

    @FXML private ToggleButton registerTab;
    @FXML private TextField name;
    @FXML private DatePicker birthday;
    @FXML private TextField email;

    @Override
    protected void setUp() {
        // no birthdays in the future
        birthday.setDayCellFactory(p -> new DateCell() {
            @Override
            public void updateItem(LocalDate day, boolean empty) {
                super.updateItem(day, empty);
                setDisable(empty || day.isAfter(LocalDate.now()));
            }
        });
    }

    @Override
    protected String busyText() {
        return "Creating your account...";
    }

    @FXML
    private void stayHere() {
        registerTab.setSelected(true);
    }

    @FXML
    private void openSignIn() {
        Navigator.show(Screen.C01_SIGNIN);
    }

    @FXML
    private void submit() {
        clearErrors(name, email, birthday.getEditor());
        String fullName = name.getText().strip();
        String mail = email.getText().strip();
        if (fullName.length() < 2 || fullName.length() > 40) {
            fieldError(name, "Enter your full name (2 to 40 characters).");
            return;
        }
        LocalDate day;
        try {
            day = readBirthday();
        } catch (RuntimeException e) {
            fieldError(birthday.getEditor(), "Pick your birthday from the calendar, or leave it empty.");
            return;
        }
        if (day != null && day.isAfter(LocalDate.now())) {
            fieldError(birthday.getEditor(), "Your birthday can't be in the future.");
            return;
        }
        if (mail.length() > 120 || !EMAIL.matcher(mail).matches()) {
            fieldError(email, "Enter a valid email address.");
            return;
        }
        if (password.getText().length() < 8 || password.getText().length() > 100) {
            fieldError(password, "Use at least 8 characters for your password.");
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("full_name", fullName);
        data.put("email", mail);
        data.put("password", password.getText());
        if (day != null) {
            data.put("birthday", day);
        }
        data.put("avatar", FIRST_AVATAR);
        send(Protocol.REGISTER, data, reply -> onReply(reply, fullName, mail));
    }

    // The date typed in the box, even if Enter was not pressed. Null when empty.
    private LocalDate readBirthday() {
        String text = birthday.getEditor().getText().strip();
        if (text.isEmpty()) {
            return null;
        }
        LocalDate day = birthday.getConverter().fromString(text);
        birthday.setValue(day);
        return day;
    }

    private void onReply(Message reply, String fullName, String mail) {
        if (reply.isOk()) {
            // REGISTER signs the new account in, no LOGIN needed
            Session.start(reply.getData().get("user_id").getAsInt(), fullName, mail, FIRST_AVATAR, 0);
            Navigator.show(Screen.C03_HOME);
            return;
        }
        String code = reply.getCode() == null ? "" : reply.getCode();
        switch (code) {
            case Protocol.EMAIL_EXISTS:
                fieldError(email, "There is already an account with this email. Sign in instead.");
                break;
            case Protocol.INVALID_DATA:
                showFieldFromServer(reply.getData().has("field") ? reply.getData().get("field").getAsString() : "");
                break;
            default:
                showError(messageFor(reply));
        }
    }

    // The server checks the same rules, so this only happens if the two ever differ
    private void showFieldFromServer(String field) {
        Control c;
        switch (field) {
            case "full_name": c = name; break;
            case "email": c = email; break;
            case "password": c = password; break;
            case "birthday": c = birthday.getEditor(); break;
            default: c = null;
        }
        if (c == null) {
            showError("The server did not accept this account. Check the fields and try again.");
        } else {
            fieldError(c, "The server did not accept this " + field.replace('_', ' ') + ".");
        }
    }
}
