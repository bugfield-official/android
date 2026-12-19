package org.bugfield.client;

/**
 * How big the login card is drawn on a screen: every size and text of the card is its design
 * size (made for a 400 dp short side) times this unit, so the card keeps its share of the
 * screen from small phones to tablets, within limits so it stays readable and never sprawls.
 */
public final class Scale {
    static final float DESIGN_SHORT_SIDE_DP = 400f;
    static final float MIN = 0.8f;
    static final float MAX = 1.6f;

    private Scale() {}

    /** Where the background keeps its subject: what does not fit is cut 10% from the top and
     *  90% from the bottom (the faces are in the art's upper part), and evenly left and right. */
    static final float FOCUS_Y = 0.1f;

    /**
     * The picture covering the view, cut as {@link #FOCUS_Y} says: {scale, dx, dy} for an image
     * matrix (scale, then move by dx, dy). Null when either has no size.
     */
    public static float[] cover(int pictureW, int pictureH, int viewW, int viewH) {
        if (pictureW <= 0 || pictureH <= 0 || viewW <= 0 || viewH <= 0) return null;
        float s = Math.max((float) viewW / pictureW, (float) viewH / pictureH);
        float dx = (viewW - pictureW * s) / 2f;
        float dy = (viewH - pictureH * s) * FOCUS_Y;
        return new float[] {s, dx, dy};
    }

    /**
     * How much smaller to decode a picture shown covering a view (BitmapFactory's inSampleSize):
     * the largest power of two that still needs no enlarging. 1 when even the full picture
     * must be enlarged to cover.
     */
    public static int sampleSize(int pictureW, int pictureH, int viewW, int viewH) {
        if (pictureW <= 0 || pictureH <= 0 || viewW <= 0 || viewH <= 0) return 1;
        int n = 1;
        while (pictureW / (n * 2) >= viewW && pictureH / (n * 2) >= viewH) n *= 2;
        return n;
    }

    /**
     * The size to keep a picture at for a view it covers: just what covering needs ({w, h}),
     * or null to keep it as decoded (it is at most a tenth bigger, or would have to grow).
     */
    public static int[] keptSize(int pictureW, int pictureH, int viewW, int viewH) {
        float[] c = cover(pictureW, pictureH, viewW, viewH);
        if (c == null || c[0] >= 1f / 1.1f) return null;
        return new int[] {Math.max(viewW, Math.round(pictureW * c[0])), Math.max(viewH, Math.round(pictureH * c[0]))};
    }

    /** The unit for a screen whose shorter side is {@code shortSideDp} (its height in
    *  landscape). */
    public static float unit(float shortSideDp) {
        if (!(shortSideDp > 0)) return 1f;
        return Math.max(MIN, Math.min(MAX, shortSideDp / DESIGN_SHORT_SIDE_DP));
    }
}
