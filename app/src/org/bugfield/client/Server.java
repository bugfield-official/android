package org.bugfield.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A server the player can pick: from the kit's list, or added by address; with how players
 *  log in there, chosen when it was added (or in the kit), never guessed later. */
public final class Server {
    static final int MAX_NAME = 40;
    static final int MAX_REGION = 24;
    /** How an added server with the game's own login is saved: {@code address|game}. */
    static final String GAME_MARK = "game";
    /** The list when the kit brings no servers.txt: Bugfield's own server. */
    static final String DEFAULT_KIT = "Bugfield|Global|play.bugfield.org";

    public final String name;
    public final String region;
    public final Address address;
    /** Added by the player (they may remove it), not from the kit. */
    public final boolean added;
    public final ServerLogin login;

    public Server(String name, String region, Address address, boolean added, ServerLogin login) {
        this.name = name;
        this.region = region;
        this.address = address;
        this.added = added;
        this.login = login;
    }

    /** The kit's list ({@link #parseKit}), or {@link #DEFAULT_KIT} when the kit has none
     *  ({@code text} null); a kit's list, even an empty one, is used as it is. */
    public static List<Server> kitOrDefault(String text, List<String> problems) {
        return parseKit(text == null ? DEFAULT_KIT : text, problems);
    }

    /**
     * The kit's list: one server a line, {@code name|region|address}, then optionally
     * {@code |game} for the game's own login (or {@code |bugfield}, the default); blank lines
     * and lines starting with '#' skipped. A line that does not read is skipped and named in
     * {@code problems}; a server whose address is already listed is skipped too.
     */
    public static List<Server> parseKit(String text, List<String> problems) {
        List<Server> out = new ArrayList<>();
        Set<Address> seen = new LinkedHashSet<>();
        int n = 0;
        for (String line : text.split("\n", -1)) {
            n++;
            String l = line.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] f = l.split("\\|", -1);
            boolean shaped = f.length == 3 || f.length == 4;
            Address a = shaped ? Address.parse(f[2]) : null;
            String name = shaped ? f[0].trim() : "";
            String region = shaped ? f[1].trim() : "";
            ServerLogin login = f.length == 4 ? loginNamed(f[3].trim()) : ServerLogin.BUGFIELD;
            if (a == null || login == null || name.isEmpty() || name.length() > MAX_NAME || region.length() > MAX_REGION) {
                problems.add("line " + n + ": " + l);
                continue;
            }
            if (!seen.add(a)) {
                problems.add("line " + n + ": listed twice: " + a);
                continue;
            }
            out.add(new Server(name, region, a, false, login));
        }
        return out;
    }

    private static ServerLogin loginNamed(String word) {
        if (word.equals(GAME_MARK)) return ServerLogin.GAME;
        if (word.equals("bugfield")) return ServerLogin.BUGFIELD;
        return null;
    }

    /** How an added server is saved: its address, then {@code |game} for the game's own
     *  login (a plain address, as earlier builds saved every server, is the Bugfield login). */
    public static String saved(Address a, ServerLogin login) {
        return login == ServerLogin.GAME ? a + "|" + GAME_MARK : a.toString();
    }

    /** The address of a saved entry; null when it does not read. */
    public static Address savedAddress(String entry) {
        int bar = entry.indexOf('|');
        return Address.parse(bar < 0 ? entry : entry.substring(0, bar));
    }

    /** The kit's servers, then the added ones not already among them (name = address). */
    public static List<Server> withAdded(List<Server> kit, List<String> added) {
        List<Server> out = new ArrayList<>(kit);
        for (String entry : added) {
            Address a = savedAddress(entry);
            int bar = entry.indexOf('|');
            ServerLogin login = bar < 0 ? ServerLogin.BUGFIELD : loginNamed(entry.substring(bar + 1));
            if (a == null || login == null) continue;
            boolean known = false;
            for (Server s : out) known |= s.address.equals(a);
            if (!known) out.add(new Server(a.toString(), "", a, true, login));
        }
        return out;
    }
}
