package com.iwish.client.controller;

import com.google.gson.JsonObject;
import com.iwish.client.net.Message;
import com.iwish.client.net.Protocol;
import com.iwish.client.net.ServerConnection;
import com.iwish.client.util.ItemImages;
import com.iwish.client.util.Navigator;
import com.iwish.client.util.Screen;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * C11 Contribute dialog.
 *
 * Opened from the friend-wishes screen, it shows one wish, takes an amount and
 * sends CONTRIBUTE. Everything the dialog shows about the wish comes from the
 * caller; everything it changes comes back from the server.
 *
 * Rules from the spec: the minimum is 5% of the price and never below EGP 10,
 * and the maximum is whatever is still missing.
 */
public class ContributeController {

    /** 5% of the price, per the spec. */
    private static final BigDecimal MIN_PERCENT = new BigDecimal("0.05");
    /** The floor under the percentage, per the spec. */
    private static final BigDecimal MIN_ABSOLUTE = new BigDecimal("10");

    @FXML private Label heading;
    @FXML private Label subtitle;
    @FXML private Label categoryChip;
    @FXML private Label note;
    @FXML private Label progressText;
    @FXML private Label withYouText;
    @FXML private Label helper;
    @FXML private Label error;
    @FXML private Label footerNote;
    @FXML private TextField amount;
    @FXML private ToggleButton chip100;
    @FXML private ToggleButton chip200;
    @FXML private ToggleButton chipAll;
    @FXML private ToggleGroup amountGroup;
    @FXML private Button chipInButton;
    @FXML private Button cancelButton;
    @FXML private Button closeButton;
    @FXML private Region barCollected;
    @FXML private Region barWithYou;
    @FXML private Region track;
    @FXML private ImageView itemImage;
    @FXML private HBox noteBox;

    private int wishId;
    private String ownerName = "";
    private String itemName = "";
    private String category = "";
    private String imagePath = "";
    private BigDecimal price = BigDecimal.ZERO;
    private BigDecimal collected = BigDecimal.ZERO;
    private BigDecimal remaining = BigDecimal.ZERO;
    private BigDecimal minimum = MIN_ABSOLUTE;
    private Screen returnTo = Screen.C07_MYWISHES;
    private boolean busy;

    /**
     * Opens the dialog for one wish and returns its controller.
     *
     * @param returnTo the screen to go back to when the dialog closes
     */
    public static ContributeController show(int wishId, String ownerName, String itemName,
                                            BigDecimal price, BigDecimal collected, Screen returnTo) {
        FXMLLoader loader = Navigator.show(Screen.C11_CONTRIBUTE);
        ContributeController controller = loader.getController();
        controller.setWish(wishId, ownerName, itemName, price, collected, returnTo);
        return controller;
    }

    @FXML
    private void initialize() {
        amountGroup.selectedToggleProperty().addListener((observable, oldToggle, newToggle) -> {
            if (newToggle == null) {
                return;
            }
            ToggleButton picked = (ToggleButton) newToggle;
            if (picked == chipAll) {
                setAmountText(remaining);
            } else {
                setAmountText(new BigDecimal(picked.getText()));
            }
            hideMessage();
        });

        amount.textProperty().addListener((observable, oldText, newText) -> {
            hideMessage();
            refreshProgressBar();
            refreshButtonText();
        });

        // The track only knows its width once it is laid out.
        track.widthProperty().addListener((observable, oldWidth, newWidth) -> refreshProgressBar());
    }

    /** Fills the dialog from the wish the caller opened it for. */
    public void setWish(int wishId, String ownerName, String itemName,
                        BigDecimal price, BigDecimal collected, Screen returnTo) {
        this.wishId = wishId;
        this.ownerName = ownerName == null || ownerName.isBlank() ? "your friend" : ownerName;
        this.itemName = itemName == null ? "" : itemName;
        this.price = price == null ? BigDecimal.ZERO : price;
        this.collected = collected == null ? BigDecimal.ZERO : collected;
        if (returnTo != null) {
            this.returnTo = returnTo;
        }

        this.remaining = this.price.subtract(this.collected).max(BigDecimal.ZERO);
        this.minimum = minimumFor(this.price);

        heading.setText("Chip in for " + this.ownerName);
        subtitle.setText(itemName.isEmpty() ? "EGP " + plain(this.price) : itemName + " · EGP " + plain(this.price));
        footerNote.setText("Hidden from " + this.ownerName + " until it's funded");

        refreshItemDetails();

        // The wish's own note arrives with the wish; until the caller sets one,
        // the quote tile stays out of the dialog instead of showing a sample.
        hideNote();

        refreshLimits();

        BigDecimal start = this.remaining.min(new BigDecimal("100"));
        if (start.compareTo(floorFor()) < 0) {
            start = floorFor();
        }
        setAmountText(start);

        refreshProgressBar();
        refreshButtonText();
    }

    /**
     * Gives the dialog the wish's category and picture. The screen that opens the dialog has both
     * on the wish it is showing, so it hands them over here; anything it does not have stays out
     * of the dialog instead of showing a sample.
     */
    public void setItemDetails(String category, String imagePath) {
        this.category = category == null ? "" : category;
        this.imagePath = imagePath == null ? "" : imagePath;
        refreshItemDetails();
    }

    private void refreshItemDetails() {
        boolean hasCategory = !this.category.isBlank();
        categoryChip.setText(hasCategory ? this.category : "");
        categoryChip.setVisible(hasCategory);
        categoryChip.setManaged(hasCategory);

        boolean hasImage = !this.imagePath.isBlank();
        itemImage.setImage(null);
        if (hasImage) {
            if (this.imagePath.contains(":")) { // a full URL
                try {
                    itemImage.setImage(new Image(this.imagePath, true));
                } catch (RuntimeException notAnImage) {
                    hasImage = false;
                }
            } else {
                ItemImages.load(this.imagePath, itemImage); // a catalog picture, from the server
            }
        }
        itemImage.setVisible(hasImage);
        itemImage.setManaged(hasImage);
    }

    /** Shows the wish owner's own note in the quote tile. */
    public void setNote(String text) {
        if (text == null || text.isBlank()) {
            hideNote();
            return;
        }
        note.setText(text);
        noteBox.setVisible(true);
        noteBox.setManaged(true);
    }

    private void hideNote() {
        noteBox.setVisible(false);
        noteBox.setManaged(false);
    }

    /** The smallest amount the server will accept for this wish. */
    private BigDecimal minimumFor(BigDecimal price) {
        BigDecimal fromPercent = price.multiply(MIN_PERCENT).setScale(0, RoundingMode.CEILING);
        return fromPercent.max(MIN_ABSOLUTE);
    }

    /**
     * The smallest amount this wish will take. It is the 5% floor, except when less than that is
     * still missing: then the remainder itself finishes the wish, so it is allowed.
     */
    private BigDecimal floorFor() {
        return this.minimum.min(this.remaining);
    }

    /** A quick chip shows only when the server would take it: not under the floor, not over what is left. */
    private boolean fits(BigDecimal value) {
        return value.compareTo(floorFor()) >= 0 && value.compareTo(this.remaining) <= 0;
    }

    /**
     * The All chip, the two quick chips and the helper line all quote the amount still missing,
     * so they are rebuilt together whenever that amount changes.
     */
    private void refreshLimits() {
        chipAll.setText("All " + plain(this.remaining));
        chip100.setVisible(fits(new BigDecimal("100")));
        chip100.setManaged(chip100.isVisible());
        chip200.setVisible(fits(new BigDecimal("200")));
        chip200.setManaged(chip200.isVisible());

        helper.setText("Min EGP " + plain(floorFor()) + " · max EGP " + plain(this.remaining)
                + ". It's a pledge, so no real payment is made. The other contributors get a progress notice.");

        if (this.remaining.compareTo(BigDecimal.ZERO) <= 0) {
            amountGroup.selectToggle(null);
            amount.setText("");
            chipInButton.setDisable(true);
        }
    }

    /** While the request is in flight the form is frozen, so the same chip-in cannot be sent twice. */
    private void setFormDisabled(boolean disabled) {
        chipInButton.setDisable(disabled);
        amount.setDisable(disabled);
        chip100.setDisable(disabled);
        chip200.setDisable(disabled);
        chipAll.setDisable(disabled);
    }

    @FXML
    private void onChipIn() {
        if (busy) {
            return;
        }
        hideMessage();

        BigDecimal value = readAmount();
        if (value == null) {
            showError("Enter a number, like 100");
            return;
        }
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            showError("This wish is already funded");
            return;
        }
        if (value.compareTo(floorFor()) < 0) {
            showError("The minimum is EGP " + plain(floorFor()));
            return;
        }
        if (value.compareTo(remaining) > 0) {
            showError("The maximum is EGP " + plain(remaining));
            return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("wish_id", wishId);
        body.addProperty("amount", value);

        busy = true;
        setFormDisabled(true);
        ServerConnection.get().send(Protocol.CONTRIBUTE, body, this::onReply);
    }

    @FXML
    private void onCancel() {
        Navigator.show(returnTo);
    }

    private void onReply(Message reply) {
        busy = false;
        setFormDisabled(false);

        if (reply == null) {
            showError("No answer from the server");
            return;
        }
        if (reply.isError()) {
            showServerError(reply);
            return;
        }

        JsonObject data = reply.getData();
        collected = decimal(data, "collected", collected);
        remaining = price.subtract(collected).max(BigDecimal.ZERO);

        // The chip-in landed, so the amount still missing changed: the chips, the helper line
        // and the amount in the field follow it instead of quoting the old numbers.
        refreshLimits();
        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            // The field is emptied on purpose: a second chip-in has to be a new decision,
            // not the same click landing twice on a button that came back to life.
            amountGroup.selectToggle(null);
            amount.clear();
            chipInButton.setDisable(true);
        }

        refreshProgressBar();
        refreshButtonText();
        showMessage("Done. Your gift stays hidden from " + ownerName + " until it's funded.", false);
    }

    /** Turns a server error code into a sentence she can act on. */
    private void showServerError(Message reply) {
        String code = reply.getCode();
        JsonObject data = reply.getData();

        if (Protocol.AMOUNT_TOO_SMALL.equals(code)) {
            showError("The minimum is EGP " + plain(decimal(data, "min", minimum)));
        } else if (Protocol.AMOUNT_TOO_BIG.equals(code)) {
            // Someone else chipped in first: what is left is smaller now
            this.remaining = decimal(data, "max", remaining);
            refreshLimits();
            showError("The maximum is EGP " + plain(this.remaining));
        } else if (Protocol.ITEM_COMPLETE.equals(code)) {
            showError("This wish is already funded");
        } else if (Protocol.NOT_FRIENDS.equals(code)) {
            showError("You can only chip in to a friend's wish");
        } else if (Protocol.IS_OWNER.equals(code)) {
            showError("This is your own wish");
        } else if (Protocol.NOT_FOUND.equals(code)) {
            showError("This wish no longer exists");
        } else if (Protocol.INVALID_DATA.equals(code)) {
            showError("That amount is not valid");
        } else if (ServerConnection.NO_CONNECTION.equals(code)) {
            showError("No connection to the server");
        } else if (ServerConnection.TIMEOUT.equals(code)) {
            showError("The server did not answer in time");
        } else if (Protocol.SERVER_ERROR.equals(code)) {
            showError("The server had a problem, try again");
        } else if (code == null || code.isBlank()) {
            showError("Something went wrong");
        } else {
            showError(code);
        }
    }

    /** Draws the green collected part, the gold "with you" part and the percentage. */
    private void refreshProgressBar() {
        BigDecimal pending = pendingAmount();
        double width = track.getWidth();
        if (width <= 0) {
            width = track.getPrefWidth() > 0 ? track.getPrefWidth() : 390;
        }

        double collectedShare = share(this.collected, width);
        double pendingShare = share(pending, width);
        barCollected.setPrefWidth(collectedShare);
        barWithYou.setPrefWidth(pendingShare);

        BigDecimal total = this.collected.add(pending);
        int percent = this.price.compareTo(BigDecimal.ZERO) <= 0
                ? 0
                : total.multiply(new BigDecimal("100")).divide(this.price, 0, RoundingMode.HALF_UP).intValue();

        withYouText.setText(percent + "% with you");
        progressText.setText("EGP " + plain(this.collected) + " collected · EGP " + plain(this.remaining) + " to go");
    }

    private double share(BigDecimal part, double width) {
        if (this.price.compareTo(BigDecimal.ZERO) <= 0 || part.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        return part.multiply(BigDecimal.valueOf(width)).divide(this.price, 2, RoundingMode.HALF_UP).doubleValue();
    }

    private BigDecimal pendingAmount() {
        BigDecimal value = readAmount();
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        return value.min(this.remaining);
    }

    private void refreshButtonText() {
        BigDecimal value = readAmount();
        boolean hasAmount = value != null && value.compareTo(BigDecimal.ZERO) > 0;
        chipInButton.setText(hasAmount ? "Chip in EGP " + plain(value) : "Chip in");

        // Nothing to send while the field is empty or the wish is funded, so the button waits.
        if (!busy) {
            chipInButton.setDisable(!hasAmount || this.remaining.compareTo(BigDecimal.ZERO) <= 0);
        }
    }

    private void setAmountText(BigDecimal value) {
        amount.setText("EGP " + plain(value));
        amount.positionCaret(amount.getText().length());
    }

    /** Reads the field, accepting "EGP 100" or "100" or "1,200". */
    private BigDecimal readAmount() {
        String text = amount.getText();
        if (text == null) {
            return null;
        }
        String digits = text.replace("EGP", "").replace(",", "").replace(" ", "").trim();
        if (digits.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(digits);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static BigDecimal decimal(JsonObject data, String field, BigDecimal fallback) {
        if (data == null || !data.has(field) || data.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return data.get(field).getAsBigDecimal();
        } catch (RuntimeException notANumber) {
            return fallback;
        }
    }

    private static String plain(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return stripped.toBigInteger().toString();
        }
        return stripped.toPlainString();
    }

    private void showError(String message) {
        showMessage(message, true);
    }

    private void showMessage(String message, boolean bad) {
        error.setText(message);
        error.getStyleClass().removeAll("error-text", "text-mint");
        error.getStyleClass().add(bad ? "error-text" : "text-mint");
        error.setManaged(true);
        error.setVisible(true);
    }

    private void hideMessage() {
        error.setManaged(false);
        error.setVisible(false);
    }
}
