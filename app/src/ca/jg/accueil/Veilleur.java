package ca.jg.accueil;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Pour Fire OS 6, qui refuse les services d'accessibilité des autres apps : on repère la touche Accueil
 * par sa diffusion et par le journal système (READ_LOGS, accordé par l'installeur), puis on couvre
 * l'accueil d'Amazon avec une fenêtre superposée (SYSTEM_ALERT_WINDOW) et notre activité.
 * Pas de « à reprendre » ici (il faut l'accessibilité pour lire l'accueil d'Amazon).
 */
public class Veilleur extends Service {
    static volatile Veilleur instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Ecran voile;
    private boolean voileVisible;
    private volatile boolean actif;
    private Process journal;
    private long derniere;

    static void demarrer(Context c) {
        if (Garde.instance != null || Build.VERSION.SDK_INT >= 26) return;   // Fire OS 7+ : l'accessibilité s'en charge
        try { c.startService(new Intent(c, Veilleur.class)); } catch (Exception e) { Log.w(Garde.T, "veilleur", e); }
    }

    private final BroadcastReceiver accueil = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Garde.pauseCourte(0); couvrir("diffusion"); }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        IntentFilter f = new IntentFilter("amazon.intent.action.HOME_PRESSED");
        f.addAction("com.amazon.tv.launcher.HOME_PRESSED");
        try { registerReceiver(accueil, f); } catch (Exception e) { Log.w(Garde.T, "récepteur", e); }
        actif = true;
        new Thread(this::lireJournal, "journal").start();
        Log.i(Garde.T, "veilleur prêt");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        actif = false;
        instance = null;
        try { unregisterReceiver(accueil); } catch (Exception ignored) { }
        if (journal != null) journal.destroy();
        cacherVoile();
        super.onDestroy();
    }

    /** Le journal d'ActivityManager : l'accueil d'Amazon qui démarre, ou une autre app. */
    private void lireJournal() {
        while (actif) {
            try {
                journal = Runtime.getRuntime().exec(new String[]{"logcat", "-v", "brief", "-T", "1", "ActivityManager:I", "*:S"});
                BufferedReader r = new BufferedReader(new InputStreamReader(journal.getInputStream()));
                String l;
                while (actif && (l = r.readLine()) != null) {
                    if (!l.contains("START u0")) continue;
                    if (l.contains("cmp=" + Apps.AMAZON + "/.ui.HomeActivity")) h.post(() -> couvrir("journal"));
                    else if (!l.contains("cmp=" + getPackageName()) && l.contains("cmp=")) h.post(this::cacherVoile);
                }
            } catch (Exception e) {
                Log.w(Garde.T, "journal", e);
            }
            try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
        }
    }

    void couvrir(String pourquoi) {
        long t = System.currentTimeMillis();
        if (Garde.enPause() || t - derniere < 600) return;
        derniere = t;
        Log.i(Garde.T, "couvrir (" + pourquoi + ")");
        montrerVoile();
        try {
            startActivity(new Intent(this, Accueil.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception e) { Log.w(Garde.T, "accueil", e); }
    }

    @SuppressWarnings("deprecation")
    private void montrerVoile() {
        if (voileVisible) return;
        try {
            if (voile == null) voile = new Ecran(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.windowAnimations = 0;
            wm.addView(voile, lp);
            voileVisible = true;
            voile.reprendre();
            h.removeCallbacks(cacher);
            h.postDelayed(cacher, 12_000);
        } catch (Exception e) { Log.w(Garde.T, "voile", e); }
    }

    private final Runnable cacher = this::cacherVoile;

    void cacherVoile() {
        h.removeCallbacks(cacher);
        if (!voileVisible || voile == null) return;
        voileVisible = false;
        voile.pause();
        try { wm.removeView(voile); } catch (Exception e) { Log.w(Garde.T, "voile", e); }
    }

    void cacherVoileApres(long ms) { h.removeCallbacks(cacher); h.postDelayed(cacher, ms); }

    void cacherVoileBientot() { if (voileVisible) cacherVoileApres(6000); }

    /** Démarrage de la télé : le service et la couverture, sans attendre la touche Accueil. */
    public static class Demarrage extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            demarrer(c);
            if (Build.VERSION.SDK_INT < 26) {
                try {
                    c.startActivity(new Intent(c, Accueil.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) { Log.w(Garde.T, "démarrage", e); }
            }
        }
    }
}
