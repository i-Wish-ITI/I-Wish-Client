package com.iwish.client;

import com.iwish.client.controller.AuthForm;
import com.iwish.client.model.Session;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.NotificationToasts;
import com.iwish.client.util.Screen;
import javafx.application.Application;
import javafx.stage.Stage;

public class App extends Application {

    // Why the server is about to close us, from its last push (PROTOCOL.md pushes)
    private String closeReason;

    @Override
    public void start(Stage stage) {
        Navigator.init(stage);

        ServerConnection conn = ServerConnection.get();
        conn.addPushListener(m -> {
            if (Protocol.SERVER_STOPPING.equals(m.getType())) {
                closeReason = "The server was stopped. Sign in again when it is back.";
            } else if (Protocol.KICKED.equals(m.getType())) {
                closeReason = "The admin signed you out.";
            }
        });

        // The live side of notifications: one listener for NOTIFY for the whole
        // session, which shows the toast and raises the Alerts badge.
        NotificationToasts.start();

        conn.setOnDisconnect(this::connectionLost);

        Navigator.show(Screen.C01_SIGNIN);
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        stage.show();
    }

    // Runs on the FX thread when the socket closes without us asking
    private void connectionLost() {
        String why = closeReason != null ? closeReason : "Lost the connection to the server.";
        closeReason = null;
        if (Session.isSignedIn()) {
            Session.clear();
            Navigator.show(Screen.C01_SIGNIN);
        }
        AuthForm.connectionLost(why);
    }

    @Override
    public void stop() {
        ServerConnection.get().close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
