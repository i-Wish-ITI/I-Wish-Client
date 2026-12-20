package com.iwish.client;

/**
 * The main class of the JAR. Java does not start a class that extends
 * Application from a plain JAR, so this one starts App for it.
 */
public class Launcher {

    public static void main(String[] args) {
        App.main(args);
    }
}
