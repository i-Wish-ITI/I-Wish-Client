package com.iwish.client.util;

import java.util.Locale;

/**
 * The address ngrok prints for "ngrok tcp 5005", for example tcp://0.tcp.eu.ngrok.io:12345.
 * It lets a client on another network reach a server that has no public IP.
 * Our protocol is plain TCP, so a web link (https://...) from "ngrok http" can't work.
 */
public final class NgrokAddress {

    public static final String EXAMPLE = "tcp://0.tcp.eu.ngrok.io:12345";

    private final String host;
    private final int port;

    private NgrokAddress(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    /** The host and port in the pasted text, or null if it isn't a tcp address. */
    public static NgrokAddress parse(String text) {
        if (text == null) {
            return null;
        }
        String s = text.strip();
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return null;
        }
        if (lower.startsWith("tcp://")) {
            s = s.substring("tcp://".length());
        }
        if (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        int colon = s.lastIndexOf(':');
        if (colon < 1) {
            return null;
        }
        String host = s.substring(0, colon);
        if (host.contains("/") || host.contains(" ") || host.contains(":")) {
            return null;
        }
        try {
            int port = Integer.parseInt(s.substring(colon + 1));
            return port >= 1 && port <= 65535 ? new NgrokAddress(host, port) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Why the text can't be used, or null if it can. */
    public static String problem(String text) {
        String s = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return "Paste the address ngrok shows, like " + EXAMPLE + ".";
        }
        if (s.startsWith("http://") || s.startsWith("https://")) {
            return "That is a web link. Start ngrok with \"ngrok tcp 5005\" and paste the tcp:// address.";
        }
        if (parse(text) == null) {
            return "Paste the full tcp:// address with its port, like " + EXAMPLE + ".";
        }
        return null;
    }
}
