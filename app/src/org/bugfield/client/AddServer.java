package org.bugfield.client;

import java.util.List;

/**
 * What Add on the Add address form does with what was typed: refuse an address that does not
 * read; choose a server already listed (whatever the box says); add a new one at once with the
 * game's own login (box unticked); or ask the server first (box ticked, see {@link #refusal}).
 */
final class AddServer {
    enum Step {
        /** The address does not read ({@link Texts#badAddress}). */
        BAD_ADDRESS,
        /** Already listed: chosen as it is. */
        LISTED,
        /** New, "Use Bugfield Login System" unticked: added at once with the game's own login. */
        ADD_GAME,
        /** New, ticked: the server is asked whether it supports the Bugfield login. */
        CHECK,
    }

    final Step step;
    /** The address read; null for {@link Step#BAD_ADDRESS}. */
    final Address address;
    /** The server already listed, for {@link Step#LISTED}. */
    final Server listed;

    private AddServer(Step step, Address address, Server listed) {
        this.step = step;
        this.address = address;
        this.listed = listed;
    }

    static AddServer of(String typed, List<Server> servers, boolean useBugfield) {
        Address a = Address.parse(typed);
        if (a == null) return new AddServer(Step.BAD_ADDRESS, null, null);
        for (Server s : servers) {
            if (s.address.equals(a)) return new AddServer(Step.LISTED, a, s);
        }
        return new AddServer(useBugfield ? Step.CHECK : Step.ADD_GAME, a, null);
    }

    /** After {@link Step#CHECK}: null when the server takes the Bugfield login (it is added),
     *  else why it is refused. */
    static String refusal(ServerLogin found) {
        return found == ServerLogin.BUGFIELD ? null : Texts.noBugfieldLogin();
    }
}
