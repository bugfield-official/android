package org.bugfield.client;

/**
 * A server's dispatch address as the player types it: {@code host[:port]}, the port
 * {@link #DEFAULT_PORT} when left out. The host is a name (letters, digits, '-', '.') or an
 * IPv4 address. The dispatch is plain HTTP; the account service is HTTPS on the same host.
 */
public final class Address {
    public static final int DEFAULT_PORT = 18881;
    static final int MAX_LENGTH = 253;

    public final String host;
    public final int port;

    private Address(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** The address in {@code text}, or null when it does not read as one. */
    public static Address parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > MAX_LENGTH) return null;
        String host = t;
        int port = DEFAULT_PORT;
        int colon = t.lastIndexOf(':');
        if (colon >= 0) {
            host = t.substring(0, colon);
            String p = t.substring(colon + 1);
            if (p.isEmpty() || p.length() > 5 || !p.chars().allMatch(Character::isDigit)) return null;
            port = Integer.parseInt(p);
            if (port < 1 || port > 65535) return null;
        }
        if (!validHost(host)) return null;
        return new Address(host.toLowerCase(java.util.Locale.ROOT), port);
    }

    private static boolean validHost(String h) {
        if (h.isEmpty() || h.startsWith(".") || h.endsWith(".") || h.contains("..")) return false;
        for (String label : h.split("\\.")) {
            if (label.isEmpty() || label.length() > 63 || label.startsWith("-") || label.endsWith("-")) return false;
            for (char c : label.toCharArray()) {
                boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-';
                if (!ok) return false;
            }
        }
        return true;
    }

    /** This PC or a private network: Dev Mode's local certificate may be trusted here only. */
    public boolean isLocal() {
        if (host.equals("localhost")) return true;
        int[] ip = ipv4(host);
        if (ip == null) return false;
        return ip[0] == 127 || ip[0] == 10
                || (ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31)
                || (ip[0] == 192 && ip[1] == 168)
                || (ip[0] == 169 && ip[1] == 254);
    }

    static int[] ipv4(String h) {
        String[] parts = h.split("\\.", -1);
        if (parts.length != 4) return null;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.length() > 3 || !p.chars().allMatch(Character::isDigit)) return null;
            out[i] = Integer.parseInt(p);
            if (out[i] > 255) return null;
        }
        return out;
    }

    /** The dispatch, as the game's own login server setting would name it. */
    public String dispatchUrl() {
        return "http://" + host + ":" + port;
    }

    /** As shown and stored: the port only when it is not the default. */
    @Override
    public String toString() {
        return port == DEFAULT_PORT ? host : host + ":" + port;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Address && ((Address) o).host.equals(host) && ((Address) o).port == port;
    }

    @Override
    public int hashCode() {
        return host.hashCode() * 31 + port;
    }
}
