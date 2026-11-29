package ca.jg.accueil;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/** L'activité d'accueil : même écran que le voile, mais une vraie fenêtre (Amazon passe en pause derrière). */
public class Accueil extends Activity {
    static volatile Accueil courant;
    Ecran ecran;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        reglages(getIntent());
        mode4k();
        ecran = new Ecran(this);
        setContentView(ecran);
        ecran.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        reglages(i);
    }

    /** Réglages par adb : am start -n ca.jg.accueil/.Accueil --ez 4k true */
    private void reglages(Intent i) {
        if (i != null && i.hasExtra("4k")) {
            getSharedPreferences("reglages", MODE_PRIVATE).edit().putBoolean("4k", i.getBooleanExtra("4k", false)).apply();
            mode4k();
        }
    }

    /** En option : demande la sortie 3840x2160 pendant l'accueil (la télé peut clignoter au changement). */
    private void mode4k() {
        if (!getSharedPreferences("reglages", MODE_PRIVATE).getBoolean("4k", false)) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (lp.preferredDisplayModeId != 0) { lp.preferredDisplayModeId = 0; getWindow().setAttributes(lp); }
            return;
        }
        Display d = getWindowManager().getDefaultDisplay();
        for (Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() >= 3840) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.preferredDisplayModeId = m.getModeId();
                getWindow().setAttributes(lp);
                return;
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        courant = this;
        ecran.reprendre();
        Synchro.recuperer(this, () -> { Accueil a = courant; if (a != null && a.ecran != null) a.ecran.recentsChanges(); });
        Garde g = Garde.instance;
        if (g != null) g.cacherVoileApres(450);
        Veilleur v = Veilleur.instance;
        if (v != null) v.cacherVoileApres(450);
        Veilleur.demarrer(this);
    }

    @Override protected void onPause() {
        ecran.pause();
        if (courant == this) courant = null;
        super.onPause();
    }

    @Override public void onBackPressed() { }
}
