package org.bugfield.client;

/**
 * What the card checks before sending a form, as the PC launcher's forms do: every field filled
 * in, and a password asked twice typed the same twice. The rest (lengths, names, the current
 * password) is the server's to judge.
 */
final class FormCheck {
    private FormCheck() {}

    /**
     * Why the login form cannot be sent, or null when it can. {@code repeat} is asked only when
     * {@code registering}; when logging in it is not looked at.
     */
    static String login(boolean registering, String name, String password, String repeat) {
        if (!registering) return name.isEmpty() || password.isEmpty() ? Texts.fillIn() : null;
        if (name.isEmpty() || password.isEmpty() || repeat.isEmpty()) return Texts.registerFillIn();
        return password.equals(repeat) ? null : Texts.passwordsDiffer();
    }

    /** Why the Change password form cannot be sent, or null when it can. */
    static String change(String current, String next, String repeat) {
        if (current.isEmpty() || next.isEmpty() || repeat.isEmpty()) return Texts.passwordFillIn();
        return next.equals(repeat) ? null : Texts.passwordsDiffer();
    }
}
