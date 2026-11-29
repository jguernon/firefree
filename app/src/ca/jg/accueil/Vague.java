package ca.jg.accueil;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** La vague sombre qui ondule derrière les icônes, en bas de l'écran. */
final class Vague extends View {
    private final Paint[] p = new Paint[3];
    private final Path chemin = new Path();
    private final long debut = System.currentTimeMillis();
    private boolean anime = true;

    // couches : de l'arrière (plus claire, plus haute) à l'avant (plus opaque)
    private static final float[] HAUT = {0.00f, 0.10f, 0.20f};      // crête, en fraction de la hauteur de la vue
    private static final float[] AMPL = {0.07f, 0.06f, 0.05f};
    private static final float[] LONG = {1.15f, 0.85f, 1.45f};      // longueur d'onde, en largeurs d'écran
    private static final float[] VIT = {0.050f, -0.075f, 0.035f};   // tours par seconde
    private static final int[][] COUL = {      // presque noir
            {0x55000000, 0x80000000},
            {0x70020306, 0xA8000000},
            {0x8C020305, 0xC8000000}};

    /** Le paysage flouté, dessiné dans la vague en suivant exactement l'image nette (zoom, glissement, fondu). */
    private Diaporama source;
    private final Paint pFlou = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Matrix m = new android.graphics.Matrix();
    private final Paint masque = new Paint(Paint.ANTI_ALIAS_FLAG);

    void flouDe(Diaporama d) { source = d; }

    Vague(Context c) {
        super(c);
        float flou = 22 * c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < 3; i++) {
            p[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            p[i].setStyle(Paint.Style.FILL);
            p[i].setMaskFilter(new android.graphics.BlurMaskFilter(flou, android.graphics.BlurMaskFilter.Blur.NORMAL));
        }
        masque.setMaskFilter(new android.graphics.BlurMaskFilter(flou * 1.4f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        pFlou.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void animer(boolean oui) { anime = oui; if (oui) invalidate(); }

    private float degage;   // 0 = sombre jusqu'en bas ; 1 = le bas s'éclaircit (on voit le paysage)

    void degager(float f) {
        degage = f;
        if (getHeight() > 0) shaders(getHeight());
        invalidate();
    }

    private static int alpha(int c, float k) { return (Math.round(((c >>> 24) & 0xFF) * k) << 24) | (c & 0xFFFFFF); }

    private void shaders(int h) {
        for (int i = 0; i < 3; i++) {
            int bas = alpha(COUL[i][1], 1f - 0.9f * degage);
            p[i].setShader(new LinearGradient(0, h * HAUT[i], 0, h,
                    new int[]{COUL[i][0], alpha(COUL[i][1], 1f - 0.2f * degage), bas},
                    new float[]{0f, 0.45f + 0.1f * i * 0, 1f}, Shader.TileMode.CLAMP));
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { shaders(h); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float t = (System.currentTimeMillis() - debut) / 1000f;
        for (int i = 0; i < 3; i++) {
            if (i == 0 && source != null) {
                // la couche du fond est la plus haute : on floute tout ce qu'elle couvre
                tracer(i, w, h, t);
                int calque = c.saveLayer(0, 0, w, h, null);
                c.drawPath(chemin, masque);          // forme douce : le flou s'y fond
                float dy = -getTop() - getTranslationY();
                for (int k = 0; k < 2; k++) {
                    android.widget.ImageView v = source.vue(k);
                    android.graphics.Bitmap f = source.flou(k);
                    if (f == null || v.getAlpha() <= 0f || v.getDrawable() == null) continue;
                    m.set(v.getImageMatrix());
                    float e = (float) v.getDrawable().getIntrinsicWidth() / f.getWidth();
                    m.preScale(e, e);
                    m.postConcat(v.getMatrix());
                    m.postTranslate(v.getLeft(), v.getTop() + dy);
                    pFlou.setAlpha(Math.round(255 * v.getAlpha()));
                    c.drawBitmap(f, m, pFlou);
                }
                c.restoreToCount(calque);
            }
            tracer(i, w, h, t);
            c.drawPath(chemin, p[i]);
        }
        if (anime) postInvalidateOnAnimation();
    }

    private void tracer(int i, int w, int h, float t) {
        {
            chemin.reset();
            float base = h * (HAUT[i] + AMPL[i]);
            float a = h * AMPL[i];
            float k = (float) (2 * Math.PI / (w * LONG[i]));
            float ph = (float) (2 * Math.PI * VIT[i] * t);
            int deb = -w / 20, fin = w + w / 20;
            chemin.moveTo(deb, h * 1.3f);
            for (int x = deb; x <= fin; x += 12) {
                float y = base + a * (float) Math.sin(k * x + ph) + a * 0.35f * (float) Math.sin(k * 2.3f * x - ph * 1.7f + i);
                chemin.lineTo(x, y);
            }
            chemin.lineTo(fin, h * 1.3f);
            chemin.close();
        }
    }
}
