package com.iwish.client.util;

/**
 * The one value the congratulations screen needs from the Alerts list: which
 * wish was funded.
 *
 * The owner's GIFT_READY notice opens C15, and C15 reads the wish id from here
 * when it is built. Keeping it in one small holder means neither screen has to
 * know how the other is loaded.
 */
public final class GiftVideo {

    private static int wishId;
    private static String videoKey;

    private GiftVideo() {
    }

    /** Opens the congratulations screen for one funded wish. */
    public static void open(int wishId, String videoKey) {
        GiftVideo.wishId = wishId;
        GiftVideo.videoKey = videoKey;
        Navigator.show(Screen.C15_CONGRATSVIDEO);
    }

    public static int wishId() {
        return wishId;
    }

    /** Null until the server actually stores a video for a wish. */
    public static String videoKey() {
        return videoKey;
    }
}
