package io.github.badr375.novatv;

/**
 * Design pixels. Every size in the approved designs is a pixel of a 1280 x 720 screen; this scales them to the real
 * screen (1:1 on the Xiaomi MiTV-MOSR4, whose UI is 1280 x 720). Set once per layout from the window width.
 */
final class Px {
    private static float scale = 1f;

    private Px() {
    }

    static void setScreenWidth(int widthPx) {
        if (widthPx > 0) scale = widthPx / LookMath.DESIGN_W;
    }

    static float scale() {
        return scale;
    }

    static float f(float designPx) {
        return designPx * scale;
    }

    static int i(float designPx) {
        return Math.round(designPx * scale);
    }
}
