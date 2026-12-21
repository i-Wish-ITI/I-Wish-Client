package com.iwish.client.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.iwish.client.model.Session;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import javafx.animation.PauseTransition;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import javafx.util.Duration;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * C03 Home, the page inside the shell: the three numbers and the friends' wishes.
 * GET_FEED has the wishes with only the owner's id, so the names, avatars and
 * birthdays come from GET_FRIENDS. Everything loads again each time Home opens.
 */
public class HomeController {

    /** A birthday this close shows on the card and in Birthdays soon. */
    static final int SOON_DAYS = 14;
    private static final int ALMOST_PERCENT = 75;
    private static final double CARD_MIN_WIDTH = 250;

    // TODO use the ones in Protocol when the friends screens are merged
    private static final String GET_FRIENDS = "GET_FRIENDS";
    private static final String GET_MY_WISHES = "GET_MY_WISHES";

    @FXML private Text heroHi;
    @FXML private HBox hero;
    @FXML private StackPane heroArt;
    @FXML private Label statPledged;
    @FXML private Label statFunded;
    @FXML private Label statBirthdays;
    @FXML private Label feedCount;
    @FXML private HBox filters;
    @FXML private ToggleButton filterAll;
    @FXML private ToggleButton filterAlmost;
    @FXML private ToggleButton filterBirthdays;
    @FXML private ToggleButton filterFunded;
    @FXML private Label feedNote;
    @FXML private GridPane feedGrid;
    @FXML private VBox feedEmpty;

    // The friends by user id, and their wishes. Null until the server answers.
    private Map<Integer, JsonObject> friends;
    private List<JsonObject> wishes;
    private boolean failed;
    private List<Node> cards = new ArrayList<>();
    // The feed loads at once most of the time, so the loading line waits a little and doesn't blink
    private final PauseTransition slowLoad = new PauseTransition(Duration.millis(300));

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

        filters.setVisible(false);
        feedGrid.widthProperty().addListener((o, a, b) -> {
            if (columns(a.doubleValue()) != columns(b.doubleValue())) {
                layOut();
            }
        });
        load();
    }

    // ---------- loading ----------

    private void load() {
        slowLoad.setOnFinished(e -> showNote("Loading your friends' wishes...", false));
        slowLoad.play();

        ServerConnection.get().send(GET_FRIENDS, null, reply -> {
            if (reply.isOk()) {
                friends = new HashMap<>();
                for (JsonObject f : list(reply.getData(), "friends")) {
                    friends.put(f.get("id").getAsInt(), f);
                }
            }
            loaded(reply.isOk());
        });
        ServerConnection.get().send(Protocol.GET_FEED, null, reply -> {
            if (reply.isOk()) {
                wishes = list(reply.getData(), "items");
            }
            loaded(reply.isOk());
        });
        ServerConnection.get().send(GET_MY_WISHES, null, reply -> {
            if (reply.isOk()) {
                List<JsonObject> mine = list(reply.getData(), "items");
                long funded = mine.stream().filter(HomeController::isFunded).count();
                statFunded.setText(funded + " of " + mine.size());
            }
        });
    }

    /** After each of the two replies: shows the page when both are here. */
    private void loaded(boolean ok) {
        if (hero.getScene() == null || failed) {
            return; // another page is open by now, or the note already says it failed
        }
        if (!ok) {
            failed = true;
            slowLoad.stop();
            showNote("Can't load your friends' wishes. Check the connection and open Home again.", true);
            return;
        }
        if (friends == null || wishes == null) {
            return;
        }
        slowLoad.stop();
        hideNote();
        // Someone may stop being a friend between the two replies
        wishes.removeIf(w -> owner(w) == null);
        // The ones that still need money first
        wishes.sort((a, b) -> Boolean.compare(isFunded(a), isFunded(b)));

        showStats();
        filters.setVisible(!wishes.isEmpty());
        showWishes();
    }

    private void showStats() {
        BigDecimal pledged = BigDecimal.ZERO;
        for (JsonObject w : wishes) {
            for (JsonObject c : list(w, "contributors")) {
                if (Session.userId() != null && c.get("id").getAsInt() == Session.userId()) {
                    pledged = pledged.add(c.get("amount").getAsBigDecimal());
                }
            }
        }
        statPledged.setText(WishCardController.egp(pledged));
        statBirthdays.setText(String.valueOf(friends.values().stream()
                .map(HomeController::birthday)
                .filter(b -> b != null && b.getMonth() == LocalDate.now().getMonth())
                .count()));
    }

    // ---------- the wishes ----------

    @FXML
    private void filter(ActionEvent e) {
        ((ToggleButton) e.getSource()).setSelected(true); // a second click must not turn it off
        hideNote();
        showWishes();
    }

    private void showWishes() {
        List<JsonObject> shown = wishes.stream().filter(this::matches).toList();
        feedCount.setText(wishes.isEmpty() ? "" : shown.size() + " of " + wishes.size());
        WishCardController.show(feedEmpty, wishes.isEmpty());
        if (shown.isEmpty() && !wishes.isEmpty()) {
            showNote(filterBirthdays.isSelected()
                    ? "No birthdays in the next " + SOON_DAYS + " days."
                    : "Nothing here yet. Try another filter.", false);
        }
        cards = new ArrayList<>();
        for (JsonObject w : shown) {
            cards.add(card(w));
        }
        layOut();
    }

    private boolean matches(JsonObject w) {
        boolean funded = isFunded(w);
        if (filterAlmost.isSelected()) {
            return !funded && w.get("percent").getAsInt() >= ALMOST_PERCENT;
        }
        if (filterBirthdays.isSelected()) {
            Integer days = daysToBirthday(owner(w));
            return !funded && days != null && days <= SOON_DAYS;
        }
        return !filterFunded.isSelected() || funded;
    }

    private Node card(JsonObject w) {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/iwish/client/fxml/C03_WishCard.fxml"));
        try {
            Parent card = loader.load();
            WishCardController controller = loader.getController();
            controller.show(w, owner(w), why -> showNote(why, true));
            return card;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load the wish card", e);
        }
    }

    /** Puts the cards in as many equal columns as fit. */
    private void layOut() {
        int columns = columns(feedGrid.getWidth());
        feedGrid.getChildren().clear();
        feedGrid.getColumnConstraints().clear();
        for (int i = 0; i < columns; i++) {
            ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(100.0 / columns);
            feedGrid.getColumnConstraints().add(c);
        }
        for (int i = 0; i < cards.size(); i++) {
            feedGrid.add(cards.get(i), i % columns, i / columns);
        }
    }

    private int columns(double width) {
        int fit = (int) ((width + feedGrid.getHgap()) / (CARD_MIN_WIDTH + feedGrid.getHgap()));
        return Math.max(1, Math.min(4, fit));
    }

    private void showNote(String text, boolean bad) {
        feedNote.getStyleClass().setAll("label", bad ? "error-text" : "muted");
        feedNote.setText(text);
        WishCardController.show(feedNote, true);
    }

    private void hideNote() {
        WishCardController.show(feedNote, false);
    }

    // ---------- reading the replies ----------

    private JsonObject owner(JsonObject w) {
        return friends.get(w.get("owner_id").getAsInt());
    }

    static boolean isFunded(JsonObject w) {
        return "FUNDED".equals(text(w, "status"));
    }

    /** Days to the friend's next birthday, 0 is today. Null when they didn't add one. */
    static Integer daysToBirthday(JsonObject friend) {
        LocalDate birthday = birthday(friend);
        if (birthday == null) {
            return null;
        }
        LocalDate today = LocalDate.now();
        LocalDate next = birthday.withYear(today.getYear());
        if (next.isBefore(today)) {
            next = birthday.withYear(today.getYear() + 1);
        }
        return (int) ChronoUnit.DAYS.between(today, next);
    }

    private static LocalDate birthday(JsonObject friend) {
        String date = text(friend, "birthday");
        return date.isEmpty() ? null : LocalDate.parse(date);
    }

    /** The field's text, or "" when the server left it out. */
    static String text(JsonObject o, String field) {
        JsonElement e = o.get(field);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static List<JsonObject> list(JsonObject o, String field) {
        List<JsonObject> rows = new ArrayList<>();
        if (o != null && o.get(field) instanceof JsonArray array) {
            array.forEach(e -> rows.add(e.getAsJsonObject()));
        }
        return rows;
    }

    static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "there";
        }
        return fullName.strip().split("\\s+")[0];
    }

    // ---------- the banner ----------

    @FXML
    private void addWish() {
        Navigator.show(Screen.C08_WISHEDITOR);
    }

    @FXML
    private void findPeople() {
        Navigator.show(Screen.C06_FINDPEOPLE);
    }
}
