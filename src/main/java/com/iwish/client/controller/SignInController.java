package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;

/** C01 Sign in. */
public class SignInController extends AuthForm {

    @FXML private ToggleButton signInTab;
    @FXML private TextField email;

    /** The last email that signed in, so after a server stop you only type the password. */
    private static String lastEmail = "";

    @Override
    protected void setUp() {
        email.setText(lastEmail);
    }

    @Override
    protected String busyText() {
        return "Signing in...";
    }

    @FXML
    private void stayHere() {
        signInTab.setSelected(true); // clicking the open tab should not unselect it
    }

    @FXML
    private void openRegister() {
        Navigator.show(Screen.C02_REGISTER);
    }

    @FXML
    private void submit() {
        clearErrors(email);
        String mail = email.getText().strip();
        if (!EMAIL.matcher(mail).matches()) {
            fieldError(email, "Enter a valid email address.");
            return;
        }
        if (password.getText().isEmpty()) {
            fieldError(password, "Enter your password.");
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("email", mail);
        data.put("password", password.getText());
        send(Protocol.LOGIN, data, reply -> onReply(reply, mail));
    }

    private void onReply(Message reply, String mail) {
        if (reply.isOk()) {
            lastEmail = mail;
            JsonObject d = reply.getData();
            // unread comes with the notifications part of the server, 0 until then
            int unread = d.has("unread") ? d.get("unread").getAsInt() : 0;
            Session.start(d.get("user_id").getAsInt(), d.get("full_name").getAsString(), mail,
                    d.get("avatar").getAsString(), unread);
            Navigator.show(Screen.C03_HOME);
            return;
        }
        String code = reply.getCode() == null ? "" : reply.getCode();
        switch (code) {
            case Protocol.BAD_CREDENTIALS:
                password.clear();
                fieldError(password, "Wrong email or password.");
                break;
            case Protocol.ALREADY_ONLINE:
                showError("This account is already signed in on another computer.");
                break;
            default:
                showError(messageFor(reply));
        }
    }
}
