package com.iwish.client.util;

import com.iwish.client.net.Protocol;
import java.util.prefs.Preferences;

/**
 * Settings kept on this PC (C16): the server address (or an ngrok address) and two app preferences.
 * No user data is stored here, everything about the account stays on the server.
 */
public final class Settings {

    private static final Preferences PREFS =
            Preferences.userRoot().node(System.getProperty("iwish.prefs", "iwish-client"));

    private Settings() {
    }

    public static String host() {
        String host = PREFS.get("host", "");
        return host.isBlank() ? "127.0.0.1" : host;
    }

    /** An empty host is ignored, the last good one stays. */
    public static void setHost(String host) {
        if (!host.isBlank()) {
            PREFS.put("host", host.strip());
        }
    }

    public static String port() {
        String port = PREFS.get("port", "");
        return validPort(port) ? port : String.valueOf(Protocol.PORT);
    }

    /** Anything that isn't a port number is ignored, the last good one stays. */
    public static void setPort(String port) {
        if (validPort(port.strip())) {
            PREFS.put("port", port.strip());
        }
    }

    private static boolean validPort(String port) {
        try {
            int p = Integer.parseInt(port);
            return p >= 1 && p <= 65535;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** True when the client should use the pasted ngrok address instead of the IP and port. */
    public static boolean useNgrok() {
        return PREFS.getBoolean("use_ngrok", false);
    }

    public static void setUseNgrok(boolean on) {
        PREFS.putBoolean("use_ngrok", on);
    }

    public static String ngrok() {
        return PREFS.get("ngrok", "");
    }

    /** Only a tcp address that can be read is kept. */
    public static void setNgrok(String address) {
        if (NgrokAddress.parse(address) != null) {
            PREFS.put("ngrok", address.strip());
        }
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
