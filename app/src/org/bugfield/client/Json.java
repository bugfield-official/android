package org.bugfield.client;

/** The few JSON texts the game is handed, written out by hand (org.json is Android-only). */
public final class Json {
    private Json() {}

    /** A JSON string literal. */
    public static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    /**
     * What the SDK hands the game at a login (its QGUserData as JSON): the account's uid and
     * name and the game's login token for this start. The gate checks uid + token.
     */
    public static String loginSuccess(Session s) {
        return "{\"displayUid\":" + quote(s.uid)
                + ",\"isGuest\":false,\"isNewUser\":false,\"isPreReg\":false"
                + ",\"openType\":\"8\""
                + ",\"token\":" + quote(s.token)
                + ",\"uid\":" + quote(s.uid)
                + ",\"userName\":" + quote(s.name) + "}";
    }

    /** A refused payment: Bugfield takes no payments. */
    public static String payFailed(String orderId) {
        return "{\"orderId\":" + quote(orderId == null ? "" : orderId)
                + ",\"orderNo\":\"\",\"extraParam\":\"\",\"msg\":\"Payments are closed.\"}";
    }
}
