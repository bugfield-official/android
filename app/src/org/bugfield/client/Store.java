package org.bugfield.client;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the app keeps between starts, in its own private storage: the chosen server, the
 *  addresses the player added, and one login per server (never a password). */
public final class Store {
    private static final String CHOSEN = "server";
    private static final String ADDED = "added";
    private static final String LOGIN = "login.";

    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getSharedPreferences("bugfield", Context.MODE_PRIVATE);
    }

    public Address chosen() {
        return Address.parse(prefs.getString(CHOSEN, null));
    }

    public void choose(Address a) {
        prefs.edit().putString(CHOSEN, a.toString()).commit();
    }

    /** The added servers, as {@link Server#saved} writes them. */
    public List<String> added() {
        String s = prefs.getString(ADDED, "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    /** Adds a server with how players log in there (once; a second add of the address changes
     *  nothing). */
    public void add(Address a, ServerLogin login) {
        List<String> l = added();
        for (String entry : l) if (a.equals(Server.savedAddress(entry))) return;
        l.add(Server.saved(a, login));
        prefs.edit().putString(ADDED, String.join("\n", l)).commit();
    }

    public void remove(Address a) {
        List<String> l = added();
        l.removeIf(entry -> a.equals(Server.savedAddress(entry)));
        prefs.edit().putString(ADDED, String.join("\n", l)).remove(LOGIN + a).commit();
    }

    /** The accounts logged in on {@code a} (a single login stored by an earlier build reads as
    *  one). */
    public Logins logins(Address a) {
        return Logins.read(prefs.getString(LOGIN + a, null));
    }

    public void save(Address a, Logins logins) {
        String s = logins.store();
        if (s.isEmpty()) prefs.edit().remove(LOGIN + a).commit();
        else prefs.edit().putString(LOGIN + a, s).commit();
    }

    /** The current account on {@code a}, or null. */
    public Login login(Address a) {
        return logins(a).current();
    }

    /** Forgets the login {@code device} on {@code a} (the server no longer knows it). */
    public void forget(Address a, String device) {
        Logins l = logins(a);
        if (l.forget(device) != null) save(a, l);
    }
}
