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
            addView(im[i], new LayoutParams(-1, -1));
        }
    }

    void demarrer() {
        if (actif) return;
        actif = true;
        if (im[devant].getDrawable() == null) suivante(); else h.postDelayed(suivant, DUREE);
    }

    void arreter() {
        actif = false;
        h.removeCallbacks(suivant);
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
            try { r0 = Photos.suivante(c, lw, lh); } catch (Throwable e) { android.util.Log.w(Garde.T, "photo", e); }
            Object[] r = r0;
            h.post(() -> {
                enCours = false;
                if (r != null) montrer((Bitmap) r[0], (String) r[1]);
                if (actif) h.postDelayed(suivant, r != null ? DUREE : 15_000);
            });
        });
    }

    private void montrer(Bitmap b, String leg) {
        ImageView ancien = im[devant];
        devant = 1 - devant;
        ImageView nouveau = im[devant];
        nouveau.setImageBitmap(b);
        nouveau.bringToFront();
        nouveau.setAlpha(0f);
        nouveau.setScaleX(1.0f);
        nouveau.animate().alpha(1f).setDuration(FONDU).withEndAction(() -> {
            ancien.setImageDrawable(null);   // libère la mémoire (images 4K)
            ancien.setAlpha(0f);
        }).start();
        legende.accept(leg);
    }
}
