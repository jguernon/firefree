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
    static final String SERVEUR = "http://192.168.7.69:8791/reprendre";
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
                http("POST", o.toString());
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
                String r = http("GET", null);
                if (r == null) return;
                JSONObject o = new JSONObject(r);
                long t = o.optLong("t");
                JSONArray a = o.optJSONArray("titres");
                if (a == null || a.length() == 0 || t <= prefs(app).getLong("quand", 0)) return;
                String[] l = new String[a.length()];
                for (int i = 0; i < l.length; i++) l[i] = a.optString(i);
                String v = TextUtils.join("\n", l);
                prefs(app).edit().putString("titres", v).putLong("quand", t).apply();
                Log.i(Garde.T, "à reprendre (synchro) : " + l.length + " titres");
                if (quand != null) quand.run();
            } catch (Throwable e) { Log.i(Garde.T, "synchro : " + e); }
        });
    }

    private static String http(String methode, String corps) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(SERVEUR).openConnection();
        h.setConnectTimeout(3000);
        h.setReadTimeout(5000);
        h.setRequestMethod(methode);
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
