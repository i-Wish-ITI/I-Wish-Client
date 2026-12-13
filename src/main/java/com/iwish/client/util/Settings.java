package com.iwish.client.util;

import com.iwish.client.net.Protocol;
import java.util.prefs.Preferences;

/**
 * Settings kept on this PC (C16): the server address and two app preferences.
 * No user data is stored here, everything about the account stays on the server.
 */
public final class Settings {

    private static final Preferences PREFS =
            Preferences.userRoot().node(System.getProperty("iwish.prefs", "iwish-client"));

    private Settings() {
    }

    public static String host() {
        return PREFS.get("host", "127.0.0.1");
    }

    public static void setHost(String host) {
        PREFS.put("host", host.strip());
    }

    /** As typed, so a half typed port is kept too. Parse it when connecting. */
    public static String port() {
        return PREFS.get("port", String.valueOf(Protocol.PORT));
    }

    public static void setPort(String port) {
        PREFS.put("port", port.strip());
    }

    /** For C14 Alerts: play a sound when a new notification arrives. */
    public static boolean soundOnAlerts() {
        return PREFS.getBoolean("sound_on_alerts", true);
    }

    public static void setSoundOnAlerts(boolean on) {
        PREFS.putBoolean("sound_on_alerts", on);
    }

    /** For C15: start the congratulations video as soon as it opens. */
    public static boolean playVideosRightAway() {
        return PREFS.getBoolean("play_videos_right_away", false);
    }

    public static void setPlayVideosRightAway(boolean on) {
        PREFS.putBoolean("play_videos_right_away", on);
    }
}
