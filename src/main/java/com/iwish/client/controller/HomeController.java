package com.iwish.client.controller;

import com.iwish.client.model.Session;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import javafx.fxml.FXML;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

/**
 * C03 Home, the page inside the shell.
 * The friends' wishes feed needs GET_HOME_SUMMARY on the server, which needs the friends,
 * wishes and notifications parts first. Until then the page shows its empty state.
 */
public class HomeController {

    @FXML private Text heroHi;
    @FXML private HBox hero;
    @FXML private StackPane heroArt;

    @FXML
    private void initialize() {
        heroHi.setText("Hi " + firstName(Session.fullName()) + "! ");
        // On a small window the picture would cover the text, so it hides
        heroArt.managedProperty().bind(heroArt.visibleProperty());
        heroArt.visibleProperty().bind(hero.widthProperty().greaterThan(700));
        // Round the picture's corners like the banner's
        Rectangle clip = new Rectangle();
        clip.setArcWidth(48);
        clip.setArcHeight(48);
        clip.widthProperty().bind(heroArt.widthProperty());
        clip.heightProperty().bind(heroArt.heightProperty());
        heroArt.setClip(clip);
    }

    static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "there";
        }
        return fullName.strip().split("\\s+")[0];
    }

    @FXML
    private void addWish() {
        Navigator.show(Screen.C08_WISHEDITOR);
    }

    @FXML
    private void findPeople() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }
}
