package org.bugfield.client;

import java.util.ArrayList;
import java.util.List;

/**
 * The accounts logged in on one server, as the PC launcher keeps them: side by side, the one
 * used last first and current (the one the game starts with). Never a password: each holds
 * the server's device token.
 */
public final class Logins {
    private final List<Login> list;

    private Logins(List<Login> list) {
        this.list = list;
    }

    public static Logins empty() {
        return new Logins(new ArrayList<>());
    }

    /** The current account, or null when none is logged in. */
    public Login current() {
        return list.isEmpty() ? null : list.get(0);
    }

    /** All of them, the current one first, then by last use. */
    public List<Login> all() {
        return new ArrayList<>(list);
    }

    /**
     * Logged in: the account becomes current, beside the others. The same account's earlier
     * login, which this replaces, is handed back so it can be logged out on the server.
     */
    public Login set(Login login) {
        Login old = null;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).uid.equals(login.uid)) {
                old = list.remove(i);
                break;
            }
        }
        list.add(0, login);
        return old != null && !old.device.equals(login.device) ? old : null;
    }

    /** Makes the account {@code uid} current; false when it is not logged in here. */
    public boolean switchTo(String uid) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).uid.equals(uid)) {
                list.add(0, list.remove(i));
                return true;
            }
        }
        return false;
    }

    /** Logs the current account out of the app; the one used before it becomes current. */
    public Login removeCurrent() {
        return list.isEmpty() ? null : list.remove(0);
    }

    /** Forgets the login {@code device} (the server no longer knows it), current or not. */
    public Login forget(String device) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).device.equals(device)) return list.remove(i);
        }
        return null;
    }

    /** As stored: each login's three lines, a blank line between logins. */
    public String store() {
        StringBuilder b = new StringBuilder();
        for (Login l : list) {
            if (b.length() > 0) b.append("\n\n");
            b.append(l.store());
        }
        return b.toString();
    }

    /** Stored logins; one that does not read is dropped (that account logs in again). */
    public static Logins read(String text) {
        List<Login> out = new ArrayList<>();
        if (text != null && !text.isEmpty()) {
            for (String record : text.split("\n\n", -1)) {
                Login l = Login.read(record);
                if (l == null) continue;
                boolean seen = false;
                for (Login o : out) seen |= o.uid.equals(l.uid);
                if (!seen) out.add(l);
            }
        }
        return new Logins(out);
    }
}
