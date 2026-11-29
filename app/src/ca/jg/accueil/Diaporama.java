package ca.jg.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Les paysages en fond, qui se fondent l'un dans l'autre. */
final class Diaporama extends FrameLayout {
    static final long DUREE = 40_000;
    static final long FONDU = 2500;

    private final ImageView[] im = new ImageView[2];
    private final Bitmap[] flous = new Bitmap[2];

    ImageView vue(int i) { return im[i]; }
    Bitmap flou(int i) { return flous[i]; }
    private int devant = 0;
    private final Handler h = new Handler(Looper.getMainLooper());
    private static final ExecutorService fil = Executors.newSingleThreadExecutor();
    private boolean actif;
    private boolean enCours;
    Consumer<String> legende = s -> { };

    private final Runnable suivant = this::suivante;

    Diaporama(Context c) {
        super(c);
        GradientDrawable fond = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(18, 32, 52), Color.rgb(8, 10, 18)});
        setBackground(fond);
        for (int i = 0; i < 2; i++) {
            im[i] = new ImageView(c);
            im[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            im[i].setAlpha(0f);
            im[i].setLayerType(LAYER_TYPE_HARDWARE, null);
            addView(im[i], new LayoutParams(-1, -1));
        }
    }

    void demarrer() {
        if (actif) return;
        actif = true;
        mouvements(true);
        if (im[devant].getDrawable() == null) suivante(); else h.postDelayed(suivant, DUREE);
    }

    void arreter() {
        actif = false;
        h.removeCallbacks(suivant);
        mouvements(false);
    }

    private void suivante() {
        h.removeCallbacks(suivant);
        if (!actif || enCours) return;
        enCours = true;
        int lw = Math.max(getWidth(), getResources().getDisplayMetrics().widthPixels);
        int lh = Math.max(getHeight(), getResources().getDisplayMetrics().heightPixels);
        Context c = getContext().getApplicationContext();
        fil.execute(() -> {
            Object[] r0 = null;
            try { r0 = Photos.suivante(c, Math.round(lw * ZOOM_MAX), Math.round(lh * ZOOM_MAX)); } catch (Throwable e) { android.util.Log.w(Garde.T, "photo", e); }
            if (r0 != null) {
                try { r0 = new Object[]{r0[0], r0[1], Flou.de((Bitmap) r0[0])}; }
                catch (Throwable e) { r0 = new Object[]{r0[0], r0[1], null}; }
            }
            Object[] r = r0;
            h.post(() -> {
                enCours = false;
                if (r != null) montrer((Bitmap) r[0], (String) r[1], (Bitmap) r[2]);
                if (actif) h.postDelayed(suivant, r != null ? DUREE : 15_000);
            });
        });
    }

    private void montrer(Bitmap b, String leg, Bitmap flou) {
        ImageView ancien = im[devant];
        devant = 1 - devant;
        flous[devant] = flou;
        ImageView nouveau = im[devant];
        if (mouv[devant] != null) mouv[devant].cancel();
        nouveau.setImageBitmap(b);
        nouveau.bringToFront();
        nouveau.setAlpha(0f);
        mouvement(devant);
        nouveau.animate().alpha(1f).setDuration(FONDU).withEndAction(() -> {
            int a = devant == 0 ? 1 : 0;
            if (mouv[a] != null) mouv[a].cancel();
            ancien.setImageDrawable(null);   // libère la mémoire
            flous[a] = null;
            ancien.setAlpha(0f);
        }).start();
        legende.accept(leg);
    }

    // ------------------------------------------------------------ zoom et glissement lents (effet Ken Burns)

    static final float ZOOM_MAX = 1.14f;
    private final android.animation.Animator[] mouv = new android.animation.Animator[2];
    private final java.util.Random hasard = new java.util.Random();

    /** Un point de vue : échelle, et décalage permis par cette échelle (jamais de bord visible). */
    private float[] cadrage(float s) {
        float mx = (s - 1f) * getWidth() / 2f, my = (s - 1f) * getHeight() / 2f;
        return new float[]{s, (hasard.nextFloat() * 2 - 1) * mx * 0.9f, (hasard.nextFloat() * 2 - 1) * my * 0.9f};
    }

    private void mouvement(int i) {
        ImageView v = im[i];
        boolean avant = hasard.nextBoolean();                   // zoom avant ou arrière
        float sPetit = 1.02f + hasard.nextFloat() * 0.03f, sGrand = 1.09f + hasard.nextFloat() * (ZOOM_MAX - 1.09f);
        float[] a = cadrage(avant ? sPetit : sGrand), z = cadrage(avant ? sGrand : sPetit);
        v.setPivotX(getWidth() / 2f);
        v.setPivotY(getHeight() / 2f);
        v.setScaleX(a[0]); v.setScaleY(a[0]); v.setTranslationX(a[1]); v.setTranslationY(a[2]);
        android.animation.ObjectAnimator o = android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                android.animation.PropertyValuesHolder.ofFloat(SCALE_X, a[0], z[0]),
                android.animation.PropertyValuesHolder.ofFloat(SCALE_Y, a[0], z[0]),
                android.animation.PropertyValuesHolder.ofFloat(TRANSLATION_X, a[1], z[1]),
                android.animation.PropertyValuesHolder.ofFloat(TRANSLATION_Y, a[2], z[2]));
        o.setDuration(DUREE + FONDU * 2);
        o.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        mouv[i] = o;
        o.start();
        if (!actif) o.pause();
    }

    private void mouvements(boolean marche) {
        for (android.animation.Animator a : mouv) {
            if (a == null) continue;
            if (marche) a.resume(); else a.pause();
        }
    }
}
