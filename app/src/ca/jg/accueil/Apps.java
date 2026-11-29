package ca.jg.accueil;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Les apps installées, en couleur (bannières), triées par usage. */
final class Apps {
    static final String AMAZON = "com.amazon.tv.launcher";

    /** Ordre de départ, avant que l'usage ne le change. */
    static final List<String> FAVORIS = Arrays.asList(
            "com.netflix.ninja", "com.amazon.firebat", "com.disney.disneyplus", "com.amazon.firetv.youtube",
            "org.jellyfin.androidtv", "com.tubitv.ott", "com.redbull.rbtv");

    /** Jamais dans le dock (extras d'Amazon, outils système, nous-mêmes). */
    static final Set<String> CACHEES = new HashSet<>(Arrays.asList(
            "ca.jg.accueil", AMAZON, "com.amazon.shoptv.firetv.client", "com.amazon.shoptv.client",
            "com.amazon.firetv.troubleshooting", "com.amazon.tv.settings.v2", "com.amazon.ftv.profilepicker",
            "com.amazon.ftv.screensaver", "com.amazon.gamehub", "com.amazon.tv.ftvambient", "com.amazon.tv.earlyaccess",
            "com.amazon.ssm", "com.amazon.hedwig", "com.amazon.whasettings", "com.amazon.tahoe",
            "com.amazon.rialto.cordova.webapp.webapp9057ddf55c5b41719d2d8bb6217682ab",
            "com.amazon.tv.releasenotes", "com.amazon.device.sale.service", "com.android.cts.priv.ctsshim"));
    static final Set<String> AMAZON_GARDEES = new HashSet<>(Arrays.asList("com.amazon.firebat", "com.amazon.firetv.youtube"));
    static final Set<String> NOMS_CACHES = new HashSet<>(Arrays.asList("Amazon Settings", "Paramètres Amazon"));

    static final class App {
        String pkg, nom;
        Drawable banniere, icone;
        Intent lancer;
    }

    static List<App> liste(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, App> apps = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                ActivityInfo ai = r.activityInfo;
                if (CACHEES.contains(ai.packageName) || apps.containsKey(ai.packageName)) continue;
                // d'Amazon, on ne garde que Prime Video (et YouTube, publié sous un nom Amazon)
                if (ai.packageName.startsWith("com.amazon.") && !AMAZON_GARDEES.contains(ai.packageName)) continue;
                App a = new App();
                a.pkg = ai.packageName;
                a.nom = String.valueOf(r.loadLabel(pm));
                if (NOMS_CACHES.contains(a.nom)) continue;
                try {
                    Drawable ban = ai.loadBanner(pm);
                    if (ban == null) ban = ai.applicationInfo.loadBanner(pm);
                    a.banniere = ban;
                    a.icone = r.loadIcon(pm);
                } catch (Exception e) { Log.w(Garde.T, "icone " + a.pkg, e); }
                a.lancer = new Intent(Intent.ACTION_MAIN).addCategory(cat)
                        .setClassName(ai.packageName, ai.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                apps.put(a.pkg, a);
            }
        }
        // Ordre fixe : les icônes restent toujours à la même place
        List<App> l = new ArrayList<>(apps.values());
        l.sort((x, y) -> {
            int fx = FAVORIS.indexOf(x.pkg), fy = FAVORIS.indexOf(y.pkg);
            if (fx < 0) fx = 99;
            if (fy < 0) fy = 99;
            if (fx != fy) return fx - fy;
            int ax = x.pkg.startsWith("com.amazon.") ? 1 : 0, ay = y.pkg.startsWith("com.amazon.") ? 1 : 0;
            if (ax != ay) return ax - ay;
            return x.nom.compareToIgnoreCase(y.nom);
        });
        return l;
    }

    static void ouvrir(Context c, App a) {
        Garde g = Garde.instance;
        if (g != null && g.ouvrirPendantRetenue(a)) return;
        try { c.startActivity(a.lancer); } catch (Exception e) { Log.w(Garde.T, "ouvrir " + a.pkg, e); }
        if (g != null) g.cacherVoileBientot();
        Veilleur v = Veilleur.instance;
        if (v != null) v.cacherVoileBientot();
    }

    static void recherche(Context c) {
        Garde g = Garde.instance;
        if (g != null) { g.ouvrirRecherche(); return; }
        // Fire OS 6 : la recherche d'Amazon directement, sinon son accueil
        Garde.pauseCourte(15 * 60_000);
        try {
            c.startActivity(new Intent("com.amazon.intent.action.SHOW_TEXT_SEARCH").setPackage(AMAZON)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { amazon(c); }
    }

    static void reglages(Context c) {
        // Fire OS passe par l'accueil d'Amazon avant d'afficher les réglages : on le laisse passer
        Garde.pauseCourte(5000);
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Log.w(Garde.T, "reglages", e); }
    }

    /** Un titre vu sur une des télés : Prime Video rouvre sa fiche (Reprendre au bon épisode) ; les autres, leur app. */
    static boolean ouvrirVu(Context c, String titre) {
        for (String[] v : Synchro.vus(c)) {
            if (!Garde.pareil(v[0], titre)) continue;
            Intent i;
            if (!v[1].isEmpty()) i = new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://app.primevideo.com/detail?gti=" + v[1])).setPackage("com.amazon.firebat");
            else if (!v[2].isEmpty()) i = c.getPackageManager().getLeanbackLaunchIntentForPackage(v[2]);   // Disney+, etc. : l'app (elle propose de reprendre)
            else i = null;
            if (i == null) return false;
            try {
                c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Garde g = Garde.instance;
                if (g != null) g.cacherVoileBientot();
                Veilleur w = Veilleur.instance;
                if (w != null) w.cacherVoileBientot();
                return true;
            } catch (Exception e) { Log.w(Garde.T, "prime " + v[1], e); }
        }
        return false;
    }

    /** L'accueil d'Amazon, laissé tranquille 5 minutes (Alexa, magasin d'apps…). */
    static void amazon(Context c) {
        Garde.pauseCourte(5 * 60_000);
        Intent i = c.getPackageManager().getLaunchIntentForPackage(AMAZON);
        if (i == null) i = new Intent().setClassName(AMAZON, "com.amazon.tv.launcher.ui.HomeActivity_vNext");
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { Log.w(Garde.T, "amazon", e); }
    }
}
