package ca.jg.accueil;

import android.graphics.Bitmap;

/** Flou doux et bon marché : image réduite, puis flou en boîte (3 passes). La vague l'agrandit en filtrant. */
final class Flou {
    static final int REDUCTION = 12;
    static final int RAYON = 3;

    static Bitmap de(Bitmap b) {
        int w = Math.max(8, b.getWidth() / REDUCTION), h = Math.max(8, b.getHeight() / REDUCTION);
        Bitmap p = Bitmap.createScaledBitmap(b, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h], tmp = new int[w * h];
        p.getPixels(px, 0, w, 0, 0, w, h);
        for (int passe = 0; passe < 3; passe++) {
            boite(px, tmp, w, h, true);
            boite(tmp, px, w, h, false);
        }
        p.setPixels(px, 0, w, 0, 0, w, h);
        return p;
    }

    private static void boite(int[] src, int[] dst, int w, int h, boolean horiz) {
        int n = horiz ? w : h, lignes = horiz ? h : w;
        for (int l = 0; l < lignes; l++) {
            for (int i = 0; i < n; i++) {
                int r = 0, g = 0, bl = 0, c = 0;
                for (int k = -RAYON; k <= RAYON; k++) {
                    int j = Math.min(n - 1, Math.max(0, i + k));
                    int v = horiz ? src[l * w + j] : src[j * w + l];
                    r += (v >> 16) & 0xFF; g += (v >> 8) & 0xFF; bl += v & 0xFF; c++;
                }
                dst[horiz ? l * w + i : i * w + l] = 0xFF000000 | ((r / c) << 16) | ((g / c) << 8) | (bl / c);
            }
        }
    }
}
