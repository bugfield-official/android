package org.bugfield.client;

/** How players log in on a server. */
public enum ServerLogin {
    /** The Bugfield login: accounts in the app, through the server's account service. */
    BUGFIELD,
    /** The game's own login (the QuickSDK's, as the game shipped it or the server's update
     *  brings it); the app keeps no account there. */
    GAME;

    /** From the account service's port the dispatch names (0: none). */
    public static ServerLogin ofPort(int port) {
        return port > 0 ? BUGFIELD : GAME;
    }

    /**
     * Asks the server's dispatch which logins it supports, when a server is added with "Use
     * Bugfield Login System" ticked. It supports the Bugfield login when the dispatch names an
     * account service; without {@code /bugfield/launcher} or without the service, only the
     * game's own. A server that does not answer, or answers wrongly, is not known (the error
     * says which).
     */
    public static ServerLogin of(Address server) throws AccountError {
        try {
            return ofPort(Account.servicePort(server));
        } catch (AccountError e) {
            if (e.kind == AccountError.Kind.NO_SERVICE) return GAME;
            throw e;
        }
    }
}
