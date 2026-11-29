package ca.jg.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** L'écran d'accueil : paysage en fond, heure, recherche, « à reprendre » et les apps sur une vague. */
final class Ecran extends FrameLayout {
    static final long REPOS = 45_000;   // sans touche : on ne garde que le paysage et l'heure

    private final Diaporama diapo;
    private final Vague vague;
    private final LinearLayout bas;
    private final LinearLayout rangeeApps, rangeeReprendre;
    private final TextView titreReprendre, nomFocus, legende;
    private final View haut, recherche;
    private final Handler h = new Handler(Looper.getMainLooper());
    private static final ExecutorService fil = Executors.newFixedThreadPool(2);
    private boolean auRepos;
    private String recentsAffiches = null;
    private String focusGarde;

    private final Runnable repos = () -> reposer(true);
    private TextView dateVue;
    private final Runnable minute = new Runnable() { public void run() { majDate(); h.postDelayed(this, 30_000); } };

    private void majDate() {
        String d = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.CANADA_FRENCH).format(new java.util.Date());
        dateVue.setText(d.substring(0, 1).toUpperCase(Locale.CANADA_FRENCH) + d.substring(1));
    }

    Ecran(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        diapo = new Diaporama(c);
        addView(diapo, new LayoutParams(-1, -1));

        // voile du haut, pour l'heure
        View vh = new View(c);
        vh.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x99000000, 0x00000000}));
        addView(vh, new LayoutParams(-1, dp(150), Gravity.TOP));

        vague = new Vague(c);
        vague.flouDe(diapo);
        addView(vague, new LayoutParams(-1, dp(290), Gravity.BOTTOM));

        // --- haut : heure et date à gauche, recherche et légende à droite
        FrameLayout barre = new FrameLayout(c);
        barre.setPadding(dp(48), dp(26), dp(48), 0);
        LinearLayout heureDate = new LinearLayout(c);
        heureDate.setOrientation(LinearLayout.VERTICAL);
        TextClock heure = new TextClock(c);
        heure.setFormat24Hour("HH:mm");
        heure.setFormat12Hour("HH:mm");
        heure.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46);
        heure.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        heure.setTextColor(Color.WHITE);
        heure.setShadowLayer(dp(6), 0, dp(1), 0xAA000000);
        heureDate.addView(heure);
        TextView date = new TextView(c);
        dateVue = date;
        majDate();
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        date.setTextColor(0xE6FFFFFF);
        date.setShadowLayer(dp(4), 0, dp(1), 0xAA000000);
        heureDate.addView(date);
        barre.addView(heureDate, new LayoutParams(-2, -2, Gravity.START | Gravity.TOP));

        LinearLayout droite = new LinearLayout(c);
        droite.setOrientation(LinearLayout.VERTICAL);
        droite.setGravity(Gravity.END);
        recherche = pilule(c, "⌕  Rechercher");
        recherche.setOnClickListener(v -> Apps.recherche(getContext()));
        droite.addView(recherche, new LinearLayout.LayoutParams(-2, -2));
        // Fire OS 6 : Amazon refuse d'ouvrir sa recherche aux autres apps (le micro Alexa cherche partout)
        if (android.os.Build.VERSION.SDK_INT < 26) recherche.setVisibility(GONE);
        legende = texte(c, "", 11, 0xCCFFFFFF);
        legende.setGravity(Gravity.END);
        legende.setMaxWidth(dp(420));
        legende.setMaxLines(2);
        legende.setEllipsize(TextUtils.TruncateAt.END);
        legende.setPadding(0, dp(10), dp(4), 0);
        legende.setShadowLayer(dp(4), 0, dp(1), 0xCC000000);
        barre.addView(droite, new LayoutParams(-2, -2, Gravity.END | Gravity.TOP));
        LayoutParams lpl = new LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        lpl.topMargin = dp(44);
        barre.addView(legende, lpl);
        haut = barre;
        addView(barre, new LayoutParams(-1, -2, Gravity.TOP));
        diapo.legende = s -> legende.setText(s == null ? "" : s);

        // --- bas : à reprendre, puis les apps
        bas = new LinearLayout(c);
        bas.setOrientation(LinearLayout.VERTICAL);
        bas.setPadding(0, 0, 0, dp(22));
        bas.setClipChildren(false);
        bas.setClipToPadding(false);

        titreReprendre = texte(c, "À reprendre", 14, 0xE6FFFFFF);
        titreReprendre.setTypeface(Typeface.DEFAULT_BOLD);
        titreReprendre.setPadding(dp(48), 0, 0, dp(6));
        bas.addView(titreReprendre);
        rangeeReprendre = rangee(c);
        bas.addView(defilante(c, rangeeReprendre), new LinearLayout.LayoutParams(-1, -2));

        nomFocus = texte(c, "", 14, Color.WHITE);
        nomFocus.setTypeface(Typeface.DEFAULT_BOLD);
        nomFocus.setPadding(dp(48), dp(8), 0, dp(2));
        bas.addView(nomFocus);
        rangeeApps = rangee(c);
        bas.addView(defilante(c, rangeeApps), new LinearLayout.LayoutParams(-1, -2));
        addView(bas, new LayoutParams(-1, -2, Gravity.BOTTOM));

        TextView signature = texte(c, "FireFree par Jonathan Guernon", 9, 0x80FFFFFF);
        LayoutParams sp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = dp(6);
        signature.setShadowLayer(dp(3), 0, dp(1), 0xCC000000);
        addView(signature, sp);

        getViewTreeObserver().addOnGlobalFocusChangeListener((ancien, nouveau) -> {
            if (nouveau == null) return;
            if (dans(nouveau, rangeeApps)) compacter(true);
            else if (dans(nouveau, rangeeReprendre)) compacter(false);
        });
    }

    // ------------------------------------------------------------ apps en avant : « à reprendre » rapetisse

    static final float PETIT = 0.62f;
    private boolean compact;
    private float frac;                       // 0 = normal, 1 = compact
    private android.animation.ValueAnimator anim;
    private final java.util.List<View> cartes = new java.util.ArrayList<>();
    private final java.util.List<TextView> nomsCartes = new java.util.ArrayList<>();

    private static boolean dans(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    private void compacter(boolean oui) {
        if (oui == compact && anim != null) return;
        compact = oui;
        if (anim != null) anim.cancel();
        anim = android.animation.ValueAnimator.ofFloat(frac, oui ? 1f : 0f);
        anim.setDuration(260);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(a -> appliquer((float) a.getAnimatedValue()));
        anim.start();
    }

    private void appliquer(float f) {
        frac = f;
        float k = 1f - (1f - PETIT) * f;
        for (View t : cartes) {
            ViewGroup.LayoutParams lp = t.getLayoutParams();
            lp.width = Math.round(dp(176) * k);
            lp.height = Math.round(dp(99) * k);
            t.setLayoutParams(lp);
        }
        for (TextView n : nomsCartes) n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12 - 2.5f * f);
        titreReprendre.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 - 2f * f);
        // les apps remontent à la place de « à reprendre », le paysage se dégage en bas
        bas.setTranslationY(-dp(118) * f);
        vague.degager(f);
    }

    // ------------------------------------------------------------ cycle de vie

    void reprendre() {
        remplirApps();
        remplirReprendre();
        diapo.demarrer();
        vague.animer(true);
        reposer(false);
        h.removeCallbacks(minute);
        minute.run();
    }

    void pause() {
        diapo.arreter();
        vague.animer(false);
        h.removeCallbacks(repos);
        h.removeCallbacks(minute);
    }

    /** Les titres « à reprendre » ont changé (lus sur l'accueil d'Amazon). */
    void recentsChanges() { post(this::remplirReprendre); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            boolean dormait = auRepos;
            reposer(false);
            if (dormait) return true;   // la première touche réveille seulement
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) return true;
            if (e.getKeyCode() == KeyEvent.KEYCODE_SEARCH) { Apps.recherche(getContext()); return true; }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) return true;
        return super.dispatchKeyEvent(e);
    }

    private void reposer(boolean oui) {
        h.removeCallbacks(repos);
        if (!oui) h.postDelayed(repos, REPOS);
        if (oui == auRepos) return;
        auRepos = oui;
        float a = oui ? 0f : 1f;
        long d = oui ? 1500 : 300;
        bas.animate().alpha(a).setDuration(d).start();
        vague.animate().alpha(oui ? 0f : 1f).setDuration(d).start();
        recherche.animate().alpha(a).setDuration(d).start();
    }

    // ------------------------------------------------------------ apps

    private void remplirApps() {
        View f = findFocus();
        if (f != null && f.getTag() instanceof String) focusGarde = (String) f.getTag();
        rangeeApps.removeAllViews();
        Context c = getContext();
        List<Apps.App> l = Apps.liste(c);
        View premier = null, retrouve = null;
        for (Apps.App a : l) {
            View t = tuileApp(c, a);
            if (premier == null) premier = t;
            if (a.pkg.equals(focusGarde)) retrouve = t;
            rangeeApps.addView(t);
        }
        rangeeApps.addView(tuileSymbole(c, "⚙", "Paramètres", "#reglages", v -> Apps.reglages(getContext())));
        rangeeApps.addView(tuileSymbole(c, "⌂", "Accueil Amazon", "#amazon", v -> Apps.amazon(getContext())));
        View cible = retrouve != null ? retrouve : premier;
        post(() -> {
            View fo = findFocus();
            if (fo != null && dans(fo, rangeeApps)) compacter(true); else appliquer(frac);
        });
        if (cible != null && (findFocus() == null || retrouve != null || focusGarde == null)) cible.requestFocus();
    }

    private View tuileApp(Context c, Apps.App a) {
        FrameLayout t = tuile(c, a.pkg, a.nom, dp(150), dp(84));
        Drawable img = a.banniere;
        ImageView im = new ImageView(c);
        if (img != null) {
            im.setImageDrawable(img);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.addView(im, new LayoutParams(-1, -1));
        } else {
            // pas de bannière : l'icône en couleur sur un fond tiré de sa couleur
            t.setBackground(fondTuile(0xFF2A2F3A));
            im.setImageDrawable(a.icone);
            im.setScaleType(ImageView.ScaleType.FIT_CENTER);
            t.addView(im, new LayoutParams(dp(54), dp(54), Gravity.CENTER));
        }
        t.setOnClickListener(v -> Apps.ouvrir(getContext(), a));
        return t;
    }

    private View tuileSymbole(Context c, String sym, String nom, String tag, OnClickListener cl) {
        FrameLayout t = tuile(c, tag, nom, dp(84), dp(84));
        t.setBackground(fondTuile(0xCC1C2230));
        TextView s = texte(c, sym, 30, Color.WHITE);
        s.setGravity(Gravity.CENTER);
        t.addView(s, new LayoutParams(-1, -1));
        t.setOnClickListener(cl);
        return t;
    }

    // ------------------------------------------------------------ à reprendre

    private void remplirReprendre() {
        List<String> titres = Garde.recents(getContext());
        String cle = TextUtils.join("\n", titres);
        if (cle.equals(recentsAffiches)) return;
        recentsAffiches = cle;
        rangeeReprendre.removeAllViews();
        cartes.clear();
        nomsCartes.clear();
        boolean vide = titres.isEmpty();
        titreReprendre.setVisibility(vide ? GONE : VISIBLE);
        ((View) rangeeReprendre.getParent()).setVisibility(vide ? GONE : VISIBLE);
        Context c = getContext();
        for (String titre : titres) {
            FrameLayout t = tuile(c, "#r:" + titre, titre, dp(176), dp(99));
            t.setBackground(fondTuile(0xCC1C2230));
            t.setClipToOutline(false);              // l'icône d'app déborde en haut à droite
            FrameLayout carte = new FrameLayout(c);
            carte.setClipToOutline(true);
            carte.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12)); }
            });
            t.addView(carte, 0, new LayoutParams(-1, -1));
            ImageView im = new ImageView(c);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            carte.addView(im, new LayoutParams(-1, -1));
            View ombre = new View(c);
            ombre.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE0000000, 0x00000000}));
            carte.addView(ombre, new LayoutParams(-1, dp(50), Gravity.BOTTOM));
            TextView n = texte(c, titre, 12, Color.WHITE);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setTypeface(Typeface.DEFAULT_BOLD);
            n.setPadding(dp(8), 0, dp(8), dp(6));
            carte.addView(n, new LayoutParams(-1, -2, Gravity.BOTTOM));
            // petite icône de l'app, en haut à droite (comme les apps mobiles)
            ImageView badge = new ImageView(c);
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(Color.BLACK);                       // bordure noire
            bb.setCornerRadius(dp(26) * 0.24f);
            badge.setBackground(bb);
            int ep = Math.max(2, dp(2) * 3 / 4);
            badge.setPadding(ep, ep, ep, ep);
            badge.setClipToOutline(true);
            badge.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.24f); }
            });
            badge.setElevation(dp(3));                      // ombre douce sur la pochette
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                badge.setOutlineAmbientShadowColor(0x66000000);
                badge.setOutlineSpotShadowColor(0x66000000);
            }
            badge.setVisibility(GONE);
            LayoutParams lb = new LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.END);
            lb.setMargins(0, -dp(7), -dp(7), 0);
            t.addView(badge, lb);
            t.setOnClickListener(v -> {
                if (Apps.ouvrirVu(getContext(), titre)) return;
                Garde g = Garde.instance;
                if (g != null) g.ouvrirRecent(titre); else Apps.amazon(getContext());
            });
            rangeeReprendre.addView(t);
            cartes.add(t);
            nomsCartes.add(n);
            post(() -> appliquer(frac));
            Context app = c.getApplicationContext();
            fil.execute(() -> {
                try {
                    Bitmap b = Affiches.image(app, titre);
                    if (b != null) post(() -> im.setImageBitmap(b));
                    String pkg = Synchro.appDe(app, titre);
                    if (pkg.isEmpty()) pkg = Affiches.app(app, titre);
                    if (!pkg.isEmpty()) {
                        android.graphics.drawable.Drawable ic = Icones.mobile(app, pkg, dp(48));
                        if (ic != null) post(() -> { badge.setImageDrawable(ic); badge.setVisibility(VISIBLE); });
                    }
                } catch (Throwable e) { android.util.Log.w(Garde.T, "affiche " + titre, e); }
            });
        }
    }

    // ------------------------------------------------------------ outils d'interface

    private FrameLayout tuile(Context c, String tag, String nom, int l, int hh) {
        FrameLayout t = new FrameLayout(c);
        t.setTag(tag);
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(fondTuile(0x00000000));
        t.setClipToOutline(true);
        t.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12)); }
        });
        View cadre = new View(c);
        GradientDrawable bord = new GradientDrawable();
        bord.setCornerRadius(dp(12));
        bord.setColor(0);
        cadre.setBackground(bord);
        t.setOnFocusChangeListener((v, oui) -> {
            v.animate().scaleX(oui ? 1.12f : 1f).scaleY(oui ? 1.12f : 1f).translationY(oui ? -dp(4) : 0)
                    .setDuration(160).start();
            v.setElevation(oui ? dp(10) : 0);
            v.setTranslationZ(oui ? dp(4) : 0);
            bord.setStroke(oui ? dp(2) : 0, Color.WHITE);
            cadre.bringToFront();
            if (oui) {
                nomFocus.setText(tag.startsWith("#r:") ? "" : nom);
            }
        });
        t.post(() -> t.addView(cadre, new LayoutParams(-1, -1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(l, hh);
        lp.setMargins(dp(8), dp(10), dp(8), dp(10));
        t.setLayoutParams(lp);
        return t;
    }

    private GradientDrawable fondTuile(int couleur) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(couleur);
        return g;
    }

    private LinearLayout rangee(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(dp(40), 0, dp(40), 0);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        return r;
    }

    private HorizontalScrollView defilante(Context c, View contenu) {
        HorizontalScrollView s = new HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        s.setClipChildren(false);
        s.setClipToPadding(false);
        s.setFillViewport(false);
        s.setSmoothScrollingEnabled(true);
        s.addView(contenu, new ViewGroup.LayoutParams(-2, -2));
        return s;
    }

    private View pilule(Context c, String s) {
        TextView v = texte(c, s, 14, Color.WHITE);
        v.setPadding(dp(18), dp(9), dp(20), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(0x66000000);
        g.setStroke(dp(1), 0x55FFFFFF);
        v.setBackground(g);
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnFocusChangeListener((x, oui) -> {
            g.setColor(oui ? 0xF0FFFFFF : 0x66000000);
            v.setTextColor(oui ? Color.BLACK : Color.WHITE);
            x.animate().scaleX(oui ? 1.06f : 1f).scaleY(oui ? 1.06f : 1f).setDuration(140).start();
        });
        return v;
    }

    private TextView texte(Context c, String s, int sp, int couleur) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(couleur);
        return v;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
