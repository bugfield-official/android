package org.bugfield.client;

/**
 * The card's colours, light and dark (ARGB). Text and labels keep at least 4.5:1 contrast with
 * what they sit on ({@link #contrast}, WCAG 2), as Material 3 asks of its colour roles.
 */
final class Palette {
    final int card, ink, muted, field, fieldLine, divider, error;
    /** Material 3 roles from the launcher's teal: filled buttons, links, the tick and the tab
     *  mark (primary); a filled button's label (onPrimary). */
    final int primary, onPrimary;

    Palette(boolean dark) {
        primary = dark ? 0xFF4DD8DE : 0xFF006A6E;
        onPrimary = dark ? 0xFF00373A : 0xFFFFFFFF;
        card = dark ? 0xF21E1E22 : 0xFFFFFFFF;
        ink = dark ? 0xFFECECEC : 0xFF3A3A3A;
        muted = dark ? 0xFFB8B8B8 : 0xFF555555;
        field = dark ? 0xFF2A2A2F : 0xFFF7F7F7;
        fieldLine = dark ? 0xFF3A3A40 : 0xFFE5E5E5;
        divider = dark ? 0x17FFFFFF : 0x1A000000;
        error = dark ? 0xFFFF8A9B : 0xFFB3263E;
    }

    /** WCAG 2 contrast ratio of two colours, 1 to 21 (alpha ignored: the card is near opaque). */
    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** WCAG 2 relative luminance of an ARGB colour. */
    static double luminance(int c) {
        return 0.2126 * channel((c >> 16) & 0xFF) + 0.7152 * channel((c >> 8) & 0xFF) + 0.0722 * channel(c & 0xFF);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
