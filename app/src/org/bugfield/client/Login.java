package org.bugfield.client;

/** The app logged in to an account on one server: kept between starts, never the password. */
public final class Login {
    public final String uid;
    public final String name;
    /** Keeps the app logged in; the server can revoke it. */
    public final String device;

    public Login(String uid, String name, String device) {
        this.uid = uid;
        this.name = name;
        this.device = device;
    }

    /** As stored: three lines. */
    public String store() {
        return uid + "\n" + name + "\n" + device;
    }

    /** A stored login, or null when it does not read. */
    public static Login read(String text) {
        if (text == null) return null;
        String[] f = text.split("\n", -1);
        if (f.length != 3 || f[0].isEmpty() || f[1].isEmpty() || f[2].isEmpty()) return null;
        return new Login(f[0], f[1], f[2]);
    }
}
