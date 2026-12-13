package com.iwish.client.model;

/** Who is signed in on this client. Filled after LOGIN or REGISTER, cleared on sign out. */
public final class Session {

    private static Integer userId;
    private static String fullName;
    private static String avatar;
    private static int unread;

    private Session() {
    }

    public static void start(int id, String name, String avatarId, int unreadCount) {
        userId = id;
        fullName = name;
        avatar = avatarId;
        unread = unreadCount;
    }

    public static void clear() {
        userId = null;
        fullName = null;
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
