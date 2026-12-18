package com.iwish.client.util;

public enum Screen {
    C01_SIGNIN("C01", "Sign in", "fxml/C01_SignIn.fxml"),
    C02_REGISTER("C02", "Register", "fxml/C02_Register.fxml"),
    C03_HOME("C03", "Home", "fxml/C03_Home.fxml"),
    C04_FRIENDS("C04", "Friends", "fxml/C04_Friends.fxml"),
    C05_FRIENDREQUESTS("C05", "Friend requests", "fxml/C05_FriendRequests.fxml"),
    C06_FINDPEOPLE("C06", "Find people", "fxml/C06_FindPeople.fxml"),
    C07_MYWISHES("C07", "My wishes", "fxml/C07_MyWishes.fxml"),
    C08_WISHEDITOR("C08", "Add or edit wish", "fxml/C08_WishEditor.fxml"),
    C09_DELETEWISH("C09", "Delete wish", "fxml/C09_DeleteWish.fxml"),
    C10_FRIENDWISHES("C10", "Friend's wishes", "fxml/C10_FriendWishes.fxml"),
    C11_CONTRIBUTE("C11", "Contribute", "fxml/C11_Contribute.fxml"),
    C12_CHAT("C12", "Chats", "fxml/C12_Chat.fxml"),
    C13_GIFTCHAT("C13", "Secret gift chat", "fxml/C13_GiftChat.fxml"),
    C14_ALERTS("C14", "Alerts", "fxml/C14_Alerts.fxml"),
    C15_CONGRATSVIDEO("C15", "Congratulations video", "fxml/C15_CongratsVideo.fxml"),
    C16_PROFILE("C16", "Profile and settings", "fxml/C16_Profile.fxml");

    private final String code;
    private final String title;
    private final String fxml;

    Screen(String code, String title, String fxml) {
        this.code = code;
        this.title = title;
        this.fxml = fxml;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public String fxml() {
        return fxml;
    }

    // Sign in and Register fill the window, every other screen opens inside the C03 shell
    public boolean inShell() {
        return this != C01_SIGNIN && this != C02_REGISTER;
    }
}
