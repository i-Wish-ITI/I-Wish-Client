package com.iwish.client.model;

/** Who is signed in on this client. Filled after LOGIN or REGISTER, cleared on sign out. */
public final class Session {

    private static Integer userId;
    private static String fullName;
    private static String email;
    private static String avatar;
    private static int unread;

    private Session() {
    }

    public static void start(int id, String name, String mail, String avatarId, int unreadCount) {
        userId = id;
        fullName = name;
        email = mail == null ? null : mail.strip().toLowerCase();
        avatar = avatarId;
        unread = unreadCount;
    }

    /** After GET_PROFILE or UPDATE_PROFILE (C16). */
    public static void update(String name, String mail, String avatarId) {
        fullName = name;
        email = mail;
        avatar = avatarId;
    }

    public static void clear() {
        userId = null;
        fullName = null;
        email = null;
        avatar = null;
        unread = 0;
    }

    public static boolean isSignedIn() {
        return userId != null;
    }

    public static Integer userId() {
        return userId;
    }

    public static String fullName() {
        return fullName;
    }

    // The LOGIN reply has no email, so this is the one typed on the form until GET_PROFILE
    public static String email() {
        return email;
    }

    public static String avatar() {
        return avatar;
    }

    public static int unread() {
        return unread;
    }

    public static void setUnread(int count) {
        unread = count;
    }
}
