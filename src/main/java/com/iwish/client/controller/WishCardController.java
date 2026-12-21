package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.Avatars;
import com.iwish.client.util.ItemImages;
import com.iwish.client.util.Screen;
import javafx.fxml.FXML;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** One friend's wish on C03 Home: the picture, the progress, Chip in and the secret plan. */
public class WishCardController {

    @FXML private StackPane media;
    @FXML private ImageView image;
    @FXML private HBox categoryChip;
    @FXML private Label categoryText;
    @FXML private HBox soonChip;
    @FXML private Label soonText;
    @FXML private HBox forChip;
    @FXML private StackPane ownerAvatar;
    @FXML private Label forText;
    @FXML private Label name;
    @FXML private Label price;
    @FXML private StackPane track;
    @FXML private Region fill;
    @FXML private Label pct;
    @FXML private Label mid;
    @FXML private Label friendsCount;
    @FXML private Button chipInButton;
    @FXML private HBox fundedChip;
    @FXML private Button planButton;

    private JsonObject wish;
    private String ownerName;
    private Consumer<String> onError;

    @FXML
    private void initialize() {
        image.fitWidthProperty().bind(media.widthProperty());
        media.widthProperty().addListener((o, a, b) -> crop());
        image.imageProperty().addListener((o, a, b) -> crop());
        Rectangle clip = new Rectangle();
        clip.setArcWidth(28);
        clip.setArcHeight(28);
        clip.widthProperty().bind(media.widthProperty());
        clip.heightProperty().bind(media.heightProperty());
        media.setClip(clip);
    }

    /**
     * @param wish    one item of GET_FEED
     * @param owner   its owner, from GET_FRIENDS
     * @param onError shows a message on the page when the secret plan can't open
     */
    void show(JsonObject wish, JsonObject owner, Consumer<String> onError) {
        this.wish = wish;
        this.onError = onError;
        ownerName = ChatList.firstName(owner.get("full_name").getAsString());

        categoryText.setText(category());
        categoryChip.getStyleClass().remove("cat-tech");
        categoryChip.getStyleClass().add("cat-" + category().toLowerCase(Locale.ROOT));
        forText.setText("for " + ownerName);
        Avatars.paint(ownerAvatar, HomeController.text(owner, "avatar"), owner.get("full_name").getAsString());
        ItemImages.load(HomeController.text(wish, "image_path"), image);

        boolean funded = HomeController.isFunded(wish);
        Integer days = HomeController.daysToBirthday(owner);
        show(soonChip, !funded && days != null && days <= HomeController.SOON_DAYS);
        soonText.setText(days == null ? "" : days == 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days");

        name.setText(wish.get("name").getAsString());
        price.setText(egp(amount("price")));

        int percent = funded ? 100 : wish.get("percent").getAsInt();
        int friends = wish.has("contributors") ? wish.getAsJsonArray("contributors").size() : 0;
        fill.maxWidthProperty().bind(track.widthProperty().multiply(percent / 100.0));
        if (friends == 0 && !funded) {
            pct.setText("No gifts yet");
            mid.setText("");
            friendsCount.setText("Be the first");
        } else {
            pct.setText(percent + "%");
            mid.setText(funded ? "collected" : egp(amount("price").subtract(amount("collected"))) + " to go");
            friendsCount.setText(friends + (friends == 1 ? " friend" : " friends"));
        }
        show(chipInButton, !funded);
        show(fundedChip, funded);
    }

    @FXML
    private void chipIn() {
        ContributeController dialog = ContributeController.show(wish.get("id").getAsInt(), ownerName,
                wish.get("name").getAsString(), amount("price"), amount("collected"), Screen.C03_HOME);
        dialog.setItemDetails(category(), null);
        dialog.setNote(HomeController.text(wish, "note"));
    }

    @FXML
    private void openPlan() {
        int wishId = wish.get("id").getAsInt();
        planButton.setDisable(true);
        ServerConnection.get().send(Protocol.JOIN_GIFT_CHAT, Map.of("wish_id", wishId), reply -> {
            if (planButton.getScene() == null) {
                return; // another page is open by now
            }
            planButton.setDisable(false);
            if (reply.isOk()) {
                GiftChatController.open(wishId);
                return;
            }
            onError.accept(Protocol.NOT_FRIENDS.equals(reply.getCode())
                    ? "You and " + ownerName + " are not friends anymore."
                    : "Can't open the secret plan. Try again.");
        });
    }

    /** TECH in the database is Tech on the card. */
    private String category() {
        String c = HomeController.text(wish, "category");
        return c.isEmpty() ? "Other" : c.charAt(0) + c.substring(1).toLowerCase(Locale.ROOT);
    }

    private BigDecimal amount(String field) {
        return wish.get(field).getAsBigDecimal();
    }

    static String egp(BigDecimal value) {
        return "EGP " + new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH)).format(value);
    }

    // The pictures are square and the card is wide, so show the middle part
    private void crop() {
        Image img = image.getImage();
        if (img == null || media.getWidth() <= 0) {
            return;
        }
        double height = Math.min(img.getHeight(), img.getWidth() * image.getFitHeight() / media.getWidth());
        image.setViewport(new Rectangle2D(0, (img.getHeight() - height) / 2, img.getWidth(), height));
    }

    static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
