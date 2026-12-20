package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.GiftVideo;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import com.iwish.client.util.Settings;
import java.net.URL;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

public class CongratsVideoController {

    private static final String DEFAULT_VIDEO = "wish-came-true.mp4";

    @FXML
    private StackPane videoBox;
    @FXML
    private MediaView mediaView;
    @FXML
    private Button playPauseButton;
    @FXML
    private SVGPath playIcon;
    @FXML
    private SVGPath pauseIcon;
    @FXML
    private Button closeButton;
    @FXML
    private Button thankYouButton;
    @FXML
    private StackPane progressBox;
    @FXML
    private Region progressFill;
    @FXML
    private Label timeLabel;
    @FXML
    private Label durationLabel;
    @FXML
    private Label subtitleLabel;
    @FXML
    private VBox giftedByBox;

    private MediaPlayer player;
    private boolean ended;
    private boolean inScene;
    private String defaultSubtitle;
    private final DoubleProperty progress = new SimpleDoubleProperty(0);

    @FXML
    public void initialize() {
        defaultSubtitle = subtitleLabel.getText();

        progressFill.prefWidthProperty().bind(progressBox.widthProperty().multiply(progress));
        progressFill.maxWidthProperty().bind(progressFill.prefWidthProperty());

        // The video area now shrinks with the window, so the MediaView follows its box
        // instead of staying at its design size. preserveRatio="true" keeps the clip at
        // 990:600 inside the box and centres it, so the picture never stretches.
        mediaView.fitWidthProperty().bind(videoBox.widthProperty());
        mediaView.fitHeightProperty().bind(videoBox.heightProperty());

        // One button handler, wired once. It always acts on the current player.
        playPauseButton.setOnAction(event -> togglePlayback());

        closeButton.setOnAction(event -> {
            disposePlayer();
            Navigator.show(Screen.C14_ALERTS);
        });

        thankYouButton.setOnAction(event -> {
            disposePlayer();
            Navigator.show(Screen.C12_CHAT);
        });

        // A fresh MediaPlayer is created every time the screen enters a scene and
        // fully disposed every time it leaves. This works whether Navigator builds a
        // new screen each time or caches and re-shows the same one.
        mediaView.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                enterScreen();
            } else {
                leaveScreen();
            }
        });
        if (mediaView.getScene() != null) {
            enterScreen();
        }
    }

    private void enterScreen() {
        inScene = true;
        resetUi();
        loadCompletion();
    }

    private void leaveScreen() {
        inScene = false;
        disposePlayer();
    }

    /**
     * The server is the one that says which clip to play and who chipped in, so
     * we ask it first and only then build the player.
     */
    private void loadCompletion() {
        int wishId = GiftVideo.wishId();
        if (wishId <= 0) {
            startVideo(DEFAULT_VIDEO);
            return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("wish_id", wishId);
        ServerConnection.get().send(Protocol.GET_COMPLETION, body, this::onCompletion);
    }

    private void onCompletion(Message reply) {
        if (!inScene) {
            return;
        }
        if (reply == null || reply.isError()) {
            startVideo(DEFAULT_VIDEO);
            return;
        }

        JsonObject data = reply.getData();
        String clip = textOf(data, "video_key", DEFAULT_VIDEO);

        JsonObject item = data.getAsJsonObject("item");
        if (item != null) {
            subtitleLabel.setText("Your wish \"" + textOf(item, "name", "wish") + "\" is fully funded");
        }

        fillContributors(data.getAsJsonArray("contributors"));
        startVideo(clip);
    }

    private void fillContributors(JsonArray contributors) {
        giftedByBox.getChildren().clear();
        if (contributors == null) {
            return;
        }
        for (JsonElement element : contributors) {
            if (element.isJsonObject()) {
                Label name = new Label(textOf(element.getAsJsonObject(), "full_name", "A friend"));
                name.setTextFill(Color.web("#1E1B3A"));
                giftedByBox.getChildren().add(name);
            }
        }
    }

    private void startVideo(String videoName) {
        disposePlayer();
        resetPlayback();

        String name = (videoName == null || videoName.trim().isEmpty()) ? DEFAULT_VIDEO : videoName;

        URL videoUrl = getClass().getResource("/videos/" + name);
        if (videoUrl == null) {
            videoUrl = getClass().getResource("/videos/" + DEFAULT_VIDEO);
        }
        if (videoUrl == null) {
            subtitleLabel.setText("Video not found: " + name);
            return;
        }

        final Media media = new Media(videoUrl.toExternalForm());
        media.setOnError(() -> showError("Media error: " + media.getError()));

        final MediaPlayer p = new MediaPlayer(media);
        player = p;

        p.setOnError(() -> {
            if (player == p) {
                showError("Player error: " + p.getError());
            }
        });

        p.setOnReady(() -> {
            if (player != p) {
                return;
            }
            durationLabel.setText(formatTime(p.getTotalDuration()));
            if (Settings.playVideosRightAway()) {
                p.play();
                showPauseIcon();
            }
        });

        p.currentTimeProperty().addListener((obs, oldTime, newTime) -> {
            if (player != p || ended) {
                return;
            }
            timeLabel.setText(formatTime(newTime));
            Duration total = p.getTotalDuration();
            if (total != null && total.toMillis() > 0) {
                progress.set(Math.min(1.0, newTime.toMillis() / total.toMillis()));
            }
        });

        // At the end we only pause and remember that we ended. We do NOT seek here:
        // seeking inside onEndOfMedia is unreliable. The restart happens on the next
        // click of the play button (see togglePlayback).
        p.setOnEndOfMedia(() -> {
            if (player != p) {
                return;
            }
            ended = true;
            p.pause();
            progress.set(1.0);
            timeLabel.setText(formatTime(p.getTotalDuration()));
            showPlayIcon();
        });

        mediaView.setMediaPlayer(p);
    }

    private void togglePlayback() {
        MediaPlayer p = player;
        if (p == null) {
            return;
        }

        if (ended) {
            // Clip finished: restart from the beginning.
            ended = false;
            progress.set(0);
            timeLabel.setText("0:00");
            p.seek(Duration.ZERO);
            p.play();
            showPauseIcon();
            return;
        }

        if (p.getStatus() == MediaPlayer.Status.PLAYING) {
            p.pause();
            showPlayIcon();
        } else {
            p.play();
            showPauseIcon();
        }
    }

    private void disposePlayer() {
        MediaPlayer p = player;
        player = null;
        mediaView.setMediaPlayer(null);
        if (p != null) {
            p.setOnReady(null);
            p.setOnError(null);
            p.setOnEndOfMedia(null);
            p.stop();
            p.dispose();
        }
    }

    private void resetUi() {
        resetPlayback();
        subtitleLabel.setText(defaultSubtitle);
        giftedByBox.getChildren().clear();
    }

    private void resetPlayback() {
        ended = false;
        progress.set(0);
        timeLabel.setText("0:00");
        durationLabel.setText("0:00");
        showPlayIcon();
    }

    private String textOf(JsonObject object, String key, String fallback) {
        if (object != null && object.has(key) && !object.get(key).isJsonNull()) {
            return object.get(key).getAsString();
        }
        return fallback;
    }

    private void showError(String message) {
        subtitleLabel.setText(message);
    }

    private void showPlayIcon() {
        playIcon.setVisible(true);
        pauseIcon.setVisible(false);
    }

    private void showPauseIcon() {
        playIcon.setVisible(false);
        pauseIcon.setVisible(true);
    }

    private String formatTime(Duration duration) {
        if (duration == null || duration.isUnknown() || duration.isIndefinite()) {
            return "0:00";
        }
        int seconds = (int) duration.toSeconds();
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    /** Kept public in case Navigator calls it when leaving the screen. */
    public void stopPlayer() {
        disposePlayer();
    }
}

