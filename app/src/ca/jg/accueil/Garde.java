package ca.jg.accueil;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Fire OS ne laisse pas choisir un autre écran d'accueil. Ce service couvre l'accueil d'Amazon
 * dès qu'il s'ouvre : d'abord un voile (fenêtre d'accessibilité, immédiate), puis notre activité
 * (Fire OS retient les lancements jusqu'à 5 s après la touche Accueil). Il lit aussi, au passage,
 * la rangée « à reprendre » de l'accueil d'Amazon.
 */
public class Garde extends AccessibilityService {
    static final String T = "ACCUEIL";
    static final Pattern RANGEE_RECENTS = Pattern.compile(
            "(?i).*(next up|continue watching|keep watching|recently watched|watch again|regardés? récemment|reprendre|à suivre|continuer).*");

    static volatile Garde instance;
    private static volatile long pauseJusqua;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Ecran voile;
    private boolean voileVisible;
    private long accueilA;          // moment de la dernière couverture (touche Accueil)
    private long recentsLus, verifRetour;
    /** Après la recherche ou un titre : dès que l'accueil d'Amazon revient (touche Retour), on le recouvre. */
    private boolean retourAuto;

    static void pauseCourte(long ms) { pauseJusqua = System.currentTimeMillis() + ms; }
    static boolean enPause() { return System.currentTimeMillis() < pauseJusqua; }

    private final BroadcastReceiver accueilPresse = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pauseJusqua = 0; retourAuto = false; couvrir("touche"); }
    };

    @Override protected void onServiceConnected() {
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try { registerReceiver(accueilPresse, new IntentFilter("com.amazon.tv.launcher.HOME_PRESSED")); }
        catch (Exception e) { Log.w(T, "récepteur", e); }
        h.postDelayed(() -> { if (amazonAccueilVisible()) couvrir("démarrage"); }, 1500);
    }

    @Override public void onDestroy() {
        instance = null;
        try { unregisterReceiver(accueilPresse); } catch (Exception ignored) { }
        cacherVoile();
        super.onDestroy();
    }

    @Override public void onInterrupt() { }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // tous les types sont reçus (Netflix ne parle qu'à un vrai « lecteur d'écran ») ; on n'en traite que trois
        int ty = e.getEventType();
        if (ty != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && ty != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && ty != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return;
        CharSequence p = e.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        if (ty == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String cls = String.valueOf(e.getClassName());
            if (pkg.equals(Apps.AMAZON)) {
                if (cls.contains("HomeActivity")) couvrir("fenêtre");
                else if (!cls.startsWith("android.")) cacherVoile();      // recherche d'Amazon, etc.
            } else if (!pkg.equals(getPackageName()) && !pkg.equals("com.android.systemui") && !pkg.equals("android")) {
                cacherVoile();   // une autre app s'est ouverte
                // (le relais des réglages, com.amazon.tv.settings.v2, renvoie aussitôt vers Amazon : on garde la pause)
                if (pkg.equals("com.amazon.tv.settings.v2")) pauseCourte(4000); else pauseJusqua = 0;
                retourAuto = false;
            }
        }
        if (pkg.equals(Apps.AMAZON) && !voileVisible) {
            long t = System.currentTimeMillis();
            if (t - recentsLus > 700) { recentsLus = t; lireRecents(); }
            if (retourAuto && t - verifRetour > 300) {
                verifRetour = t;
                h.postDelayed(() -> {
                    if (retourAuto && pageAccueilAmazon()) { retourAuto = false; pauseJusqua = 0; couvrir("retour"); }
                }, 250);
            }
        }
    }

    // ------------------------------------------------------------ couverture

    void couvrir(String pourquoi) {
        long t = System.currentTimeMillis();
        if (t < pauseJusqua) return;
        accueilA = t;
        Log.i(T, "couvrir (" + pourquoi + ")");
        if (!voileVisible) lireRecents();   // avant le voile : ensuite la fenêtre d'Amazon n'est plus lisible
        montrerVoile();
        try {
            startActivity(new Intent(this, Accueil.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception e) { Log.w(T, "accueil", e); }
    }

    private void montrerVoile() {
        if (voileVisible) return;
        try {
            if (voile == null) voile = new Ecran(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.windowAnimations = 0;
            wm.addView(voile, lp);
            voileVisible = true;
            voile.reprendre();
            // filet de sécurité : jamais plus de 12 s de voile
            h.removeCallbacks(cacher);
            h.postDelayed(cacher, 12_000);
        } catch (Exception e) { Log.w(T, "voile", e); }
    }

    private final Runnable cacher = this::cacherVoile;

    void cacherVoile() {
        h.removeCallbacks(cacher);
        if (!voileVisible || voile == null) return;
        voileVisible = false;
        voile.pause();
        try { wm.removeView(voile); } catch (Exception e) { Log.w(T, "voile", e); }
    }

    void cacherVoileApres(long ms) {
        h.removeCallbacks(cacher);
        h.postDelayed(cacher, ms);
    }

    void cacherVoileBientot() { if (voileVisible) cacherVoileApres(6000); }

    // ------------------------------------------------------------ l'accueil d'Amazon, derrière

    private AccessibilityNodeInfo racineAmazon() {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && Apps.AMAZON.contentEquals(String.valueOf(r.getPackageName()))) return r;
            }
        } catch (Exception e) { Log.w(T, "fenêtres", e); }
        return null;
    }

    private boolean amazonAccueilVisible() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        return r != null && Apps.AMAZON.contentEquals(String.valueOf(r.getPackageName()));
    }

    private static void rangees(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int prof) {
        if (n == null || prof > 40) return;
        String id = n.getViewIdResourceName();
        if (id != null && id.endsWith("row_content")) { out.add(n); return; }
        for (int i = 0; i < n.getChildCount(); i++) rangees(n.getChild(i), out, prof + 1);
    }

    private static String desc(AccessibilityNodeInfo n) {
        CharSequence d = n.getContentDescription();
        return d == null ? "" : d.toString().trim();
    }

    private void lireRecents() {
        AccessibilityNodeInfo r = racineAmazon();
        if (r == null) return;
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        rangees(r, l, 0);
        boolean accueil = false;
        for (AccessibilityNodeInfo x : l) {
            String d = desc(x).toLowerCase();
            if (d.contains("your apps") || d.contains("vos apps") || d.contains("vos applications")) accueil = true;
        }
        if (!accueil) return;   // seulement l'accueil d'Amazon (pas une fiche ni un autre onglet)
        for (AccessibilityNodeInfo rangee : l) {
            String nom = desc(rangee);
            if (!RANGEE_RECENTS.matcher(nom).matches() || nom.toLowerCase().contains("sponsor")) continue;
            List<String> titres = new ArrayList<>();
            for (int i = 0; i < rangee.getChildCount(); i++) {
                AccessibilityNodeInfo c = rangee.getChild(i);
                if (c == null) continue;
                String d = desc(c);
                if (!d.isEmpty() && !titres.contains(d)) titres.add(d);
            }
            if (titres.isEmpty()) return;   // accueil d'Amazon plus ancien : tuiles sans titre (la synchro s'en charge)
            String v = TextUtils.join("\n", titres);
            String avant = getSharedPreferences("recents", MODE_PRIVATE).getString("titres", "");
            if (v.equals(avant) && System.currentTimeMillis() - Synchro.prefs(this).getLong("quand", 0) > 10 * 60_000)
                Synchro.envoyer(this, titres);   // même liste : on rappelle au serveur qu'elle est à jour
            if (avant.startsWith(v)) return;   // lecture partielle (rangée pas encore toute chargée)
            if (!v.equals(getSharedPreferences("recents", MODE_PRIVATE).getString("titres", ""))) {
                getSharedPreferences("recents", MODE_PRIVATE).edit().putString("titres", v).apply();
                Log.i(T, "à reprendre (" + nom + ") : " + titres);
                Synchro.envoyer(this, titres);
                if (voile != null) voile.recentsChanges();
                Accueil a = Accueil.courant;
                if (a != null && a.ecran != null) a.ecran.recentsChanges();
            }
            return;
        }
    }

    // ------------------------------------------------------------ Netflix (par le moteur de voix muet)

    static final Pattern NF_ITEM = Pattern.compile("^(Item|Élément|Elément) \\d+ (of|sur|de) \\d+\\.?$");
    static final Pattern NF_BOUTON = Pattern.compile("^(Button|Bouton)\\.?$");
    private String nfAvant = "", nfAvant2 = "";
    /** Dernier titre Netflix sélectionné, et quand. */
    static volatile String netflixTitre;
    static volatile long netflixQuand;

    /** Ce que Netflix voulait dire à voix haute : le titre est l'annonce qui précède « Item n of m ». */
    void voix(String texte) {
        h.post(() -> {
            String x = texte.trim();
            if (NF_ITEM.matcher(x).matches()) {
                String nom = NF_BOUTON.matcher(nfAvant).matches() ? nfAvant2 : nfAvant;
                if (nom.length() > 1 && nom.length() < 120 && !NF_BOUTON.matcher(nom).matches()) {
                    netflixTitre = nom;
                    netflixQuand = System.currentTimeMillis();
                    Log.i(T, "netflix : " + nom);
                }
            }
            nfAvant2 = nfAvant;
            nfAvant = x;
        });
    }

    /** La rangée d'Amazon telle que lue (ici ou par la synchro). */
    static List<String> recentsAmazon(Context c) {
        String v = c.getSharedPreferences("recents", MODE_PRIVATE).getString("titres", "");
        return v.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(v.split("\n")));
    }

    /** « À reprendre » : ce qu'on a regardé sur une des télés d'abord, puis la rangée d'Amazon. */
    static List<String> recents(Context c) {
        List<String> l = new ArrayList<>();
        List<String> amazon = recentsAmazon(c);
        for (String[] v : Synchro.vus(c)) {
            if (l.size() >= 6) break;
            String t = v[0];
            for (String a : amazon) if (pareil(a, t)) { t = a; break; }   // l'orthographe d'Amazon (meilleure image)
            if (!contient(l, t)) l.add(t);
        }
        for (String t : amazon) if (l.size() < 12 && !contient(l, t)) l.add(t);
        return l;
    }

    private static String[] mots(String t) {
        String k = t.toLowerCase().replaceAll("(?i)\\b(extended|director'?s cut|version longue|unrated)\\b", " ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return k.isEmpty() ? new String[0] : k.split(" ");
    }

    /** Même titre, mot à mot (le plus court est le début de l'autre), malgré une faute de frappe (« Engdame »). */
    static boolean pareil(String a, String b) {
        String[] x = mots(a), y = mots(b);
        int n = Math.min(x.length, y.length);
        if (n == 0) return false;
        for (int i = 0; i < n; i++) {
            String u = x[i], v = y[i];
            if (u.equals(v)) continue;
            boolean chiffres = u.matches(".*\\d.*") || v.matches(".*\\d.*");
            if (chiffres || Math.min(u.length(), v.length()) < 6 || distance(u, v) > 2) return false;
        }
        return true;
    }

    private static int distance(String a, String b) {
        int[] p = new int[b.length() + 1], q = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            q[0] = i;
            for (int j = 1; j <= b.length(); j++)
                q[j] = Math.min(Math.min(q[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = p; p = q; q = t;
        }
        return p[b.length()];
    }

    private static boolean contient(List<String> l, String t) {
        for (String x : l) if (pareil(x, t)) return true;
        return false;
    }

    private AccessibilityNodeInfo chercher(AccessibilityNodeInfo n, String voulu, boolean prefixe, int prof) {
        if (n == null || prof > 40) return null;
        String d = desc(n).toLowerCase();
        String v = voulu.toLowerCase();
        if (!d.isEmpty() && n.isClickable() && (d.equals(v) || (prefixe && (d.startsWith(v) || v.startsWith(d)))))
            return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = chercher(n.getChild(i), voulu, prefixe, prof + 1);
            if (r != null) return r;
        }
        return null;
    }

    /** Juste après la touche Accueil, Fire OS retient les lancements 5 s : on passe par la tuile d'Amazon. */
    boolean ouvrirPendantRetenue(Apps.App a) {
        if (!voileVisible || System.currentTimeMillis() - accueilA > 5000) return false;
        AccessibilityNodeInfo n = chercher(racineAmazon(), a.nom, true, 0);
        if (n == null) return false;
        boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Log.i(T, "tuile Amazon " + a.nom + " : " + ok);
        if (ok) cacherVoileApres(2500);
        return ok;
    }

    /** Ouvre un titre « à reprendre » : on montre l'accueil d'Amazon et on appuie sur sa tuile. */
    void ouvrirRecent(String titre) {
        pauseCourte(12_000);
        cacherVoile();
        try {
            startActivity(new Intent().setClassName(Apps.AMAZON, "com.amazon.tv.launcher.ui.HomeActivity_vNext")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Log.w(T, "amazon", e); }
        long fin = System.currentTimeMillis() + 7000;
        Runnable essai = new Runnable() {
            @Override public void run() {
                AccessibilityNodeInfo n = chercher(racineAmazon(), titre, false, 0);
                if (n == null) n = tuileAuRang(titre);   // tuiles sans titre : même rang que sur la télé qui lit
                if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    Log.i(T, "reprendre " + titre);
                    pauseCourte(30 * 60_000);
                    h.postDelayed(() -> retourAuto = true, 1500);
                    return;
                }
                if (System.currentTimeMillis() < fin) h.postDelayed(this, 300);
                else { pauseJusqua = 0; Log.w(T, "titre introuvable : " + titre); couvrir("introuvable"); }
            }
        };
        h.postDelayed(essai, 500);
    }

    /** Accueil d'Amazon dont les tuiles n'ont pas de titre : la tuile au même rang dans « Next up ». */
    private AccessibilityNodeInfo tuileAuRang(String titre) {
        int rang = recentsAmazon(this).indexOf(titre);
        AccessibilityNodeInfo r = racineAmazon();
        if (rang < 0 || r == null) return null;
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        rangees(r, l, 0);
        for (AccessibilityNodeInfo rangee : l) {
            String nom = desc(rangee);
            if (!RANGEE_RECENTS.matcher(nom).matches() || nom.toLowerCase().contains("sponsor")) continue;
            if (rang >= rangee.getChildCount()) return null;
            AccessibilityNodeInfo c = rangee.getChild(rang);
            if (c == null || !desc(c).isEmpty()) return null;   // tuiles titrées : on ne devine pas
            Log.i(T, "tuile au rang " + rang + " pour " + titre);
            return c;
        }
        return null;
    }

    private static AccessibilityNodeInfo parId(AccessibilityNodeInfo n, String morceau, int prof) {
        if (n == null || prof > 40) return null;
        String id = n.getViewIdResourceName();
        if (id != null && id.contains(morceau)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = parId(n.getChild(i), morceau, prof + 1);
            if (r != null) return r;
        }
        return null;
    }

    /** La recherche d'Amazon (tous les services) : on ouvre son accueil et on va sur l'onglet Recherche. */
    void ouvrirRecherche() {
        pauseCourte(15 * 60_000);    // levée dès qu'une app s'ouvre ou qu'on appuie sur Accueil
        cacherVoile();
        try {
            startActivity(new Intent().setClassName(Apps.AMAZON, "com.amazon.tv.launcher.ui.HomeActivity_vNext")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Log.w(T, "amazon", e); }
        long fin = System.currentTimeMillis() + 7000;
        Runnable essai = new Runnable() {
            @Override public void run() {
                AccessibilityNodeInfo n = parId(racineAmazon(), "search_tab", 0);
                if (n != null) {
                    boolean f = n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    boolean c = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    Log.i(T, "recherche : focus " + f + ", clic " + c);
                    if (f || c) { h.postDelayed(() -> retourAuto = true, 1500); return; }
                }
                if (System.currentTimeMillis() < fin) h.postDelayed(this, 300);
                else { pauseJusqua = 0; couvrir("recherche introuvable"); }
            }
        };
        h.postDelayed(essai, 500);
    }

    /** L'accueil d'Amazon lui-même (sa rangée d'apps est là), pas la recherche ni une fiche. */
    private boolean pageAccueilAmazon() {
        AccessibilityNodeInfo r = racineAmazon();
        if (r == null) return false;
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        rangees(r, l, 0);
        for (AccessibilityNodeInfo x : l) {
            String d = desc(x).toLowerCase();
            if (d.contains("your apps") || d.contains("vos apps") || d.contains("vos applications")) return true;
        }
        return false;
    }
}
