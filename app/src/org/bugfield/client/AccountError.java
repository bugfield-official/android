package org.bugfield.client;

/** Why an account request did not go through, with the text the player is shown. */
public final class AccountError extends Exception {
    public enum Kind { UNREACHABLE, NO_SERVICE, REFUSED, BAD_REPLY }

    public final Kind kind;
    /** The service's code when refused ("wrong-login", ...), else the detail. */
    public final String code;

    public AccountError(Kind kind, String code) {
        super(kind + ": " + code);
        this.kind = kind;
        this.code = code;
    }

    /** The app's login is no longer valid: the player must log in again. */
    public boolean loggedOut() {
        return kind == Kind.REFUSED && "bad-device".equals(code);
    }

    public String text() {
        switch (kind) {
            case UNREACHABLE: return Texts.unreachable(code);
            case NO_SERVICE: return Texts.noService();
            case REFUSED: return Texts.refused(code);
            default: return Texts.badReply();
        }
    }
}
