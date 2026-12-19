package org.bugfield.client;

/** The game's login for one start: the account and its login token ({@code /account/play}). */
public final class Session {
    public final String uid;
    public final String name;
    public final String token;

    public Session(String uid, String name, String token) {
        this.uid = uid;
        this.name = name;
        this.token = token;
    }
}
