package ca.jg.accueil;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * « À reprendre » partagé entre les télés de la maison (même compte Amazon) par le serveur du ThinkCentre
 * (serveur/sync_reprendre.py). Une télé qui sait lire la rangée d'Amazon envoie sa liste ;
 * les autres (accueil d'Amazon plus ancien, Fire OS 6) prennent la plus récente.
 */
final class Synchro {
    static final String SERVEUR = "http://192.168.7.69:8791";
    private static final ExecutorService fil = Executors.newSingleThreadExecutor();
    private static long dernierGet;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("recents", Context.MODE_PRIVATE); }

    /** Liste lue sur cette télé : on la garde avec l'heure et on la partage. */
    static void envoyer(Context c, List<String> titres) {
        long t = System.currentTimeMillis();
        prefs(c).edit().putLong("quand", t).apply();
        fil.execute(() -> {
            try {
                JSONObject o = new JSONObject().put("t", t).put("titres", new JSONArray(titres));
                http("/reprendre", o.toString());
            } catch (Throwable e) { Log.i(Garde.T, "synchro envoi : " + e); }
        });
    }

    /** Prend la liste du serveur si elle est plus récente que la nôtre ; quand appelé ensuite si elle a changé. */
    static void recuperer(Context c, Runnable quand) {
        if (System.currentTimeMillis() - dernierGet < 60_000) return;
        dernierGet = System.currentTimeMillis();
        Context app = c.getApplicationContext();
        fil.execute(() -> {
            try {
                String r = http("/reprendre", null);
                if (r == null) return;
                JSONObject o = new JSONObject(r);
                boolean vusChanges = garderVus(app, o);
                long t = o.optLong("t");
                JSONArray a = o.optJSONArray("titres");
                if (a == null || a.length() == 0 || t <= prefs(app).getLong("quand", 0)) {
                    if (vusChanges && quand != null) quand.run();
                    return;
                }
                String[] l = new String[a.length()];
                for (int i = 0; i < l.length; i++) l[i] = a.optString(i);
                String v = TextUtils.join("\n", l);
                prefs(app).edit().putString("titres", v).putLong("quand", t).apply();
                Log.i(Garde.T, "à reprendre (synchro) : " + l.length + " titres");
                if (quand != null) quand.run();
            } catch (Throwable e) { Log.i(Garde.T, "synchro : " + e); }
        });
    }

    /** Ce qui joue sur cette télé (titre ou identifiant Prime Video) : en tête de la liste de toute la maison. */
    static void vu(Context c, String gti, String titre, String pkg, Runnable quand) {
        Context app = c.getApplicationContext();
        fil.execute(() -> {
            try {
                JSONObject o = new JSONObject().put("app", pkg);
                if (gti != null) o.put("gti", gti);
                if (titre != null) o.put("titre", titre);
                String r = http("/vu", o.toString());
                if (r != null && garderVus(app, new JSONObject(r)) && quand != null) quand.run();
            } catch (Throwable e) { Log.i(Garde.T, "synchro vu : " + e); }
        });
    }

    /** Garde la liste « vus » du serveur ; vrai si elle a changé. */
    private static boolean garderVus(Context c, JSONObject o) {
        JSONArray v = o.optJSONArray("vus");
        String s = v == null ? "[]" : v.toString();
        if (s.equals(prefs(c).getString("vus", "[]"))) return false;
        prefs(c).edit().putString("vus", s).apply();
        return true;
    }

    /** Titres vus ici ou sur une autre télé, du plus récent au plus ancien. */
    static List<String[]> vus(Context c) {
        List<String[]> l = new java.util.ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("vus", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String t = o.optString("titre");
                if (!t.isEmpty()) l.add(new String[]{t, o.optString("gti"), o.optString("app")});
            }
        } catch (Exception ignored) { }
        return l;
    }

    /** L'app où ce titre a été regardé sur une des télés, ou "". */
    static String appDe(Context c, String titre) {
        for (String[] v : vus(c)) if (Garde.pareil(v[0], titre) && !v[2].isEmpty()) return v[2];
        return "";
    }

    private static String http(String chemin, String corps) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(SERVEUR + chemin).openConnection();
        h.setConnectTimeout(3000);
        h.setReadTimeout(20000);
        h.setRequestMethod(corps == null ? "GET" : "POST");
        try {
            if (corps != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream o = h.getOutputStream()) { o.write(corps.getBytes(StandardCharsets.UTF_8)); }
            }
            if (h.getResponseCode() != 200) return null;
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { h.disconnect(); }
    }
}
