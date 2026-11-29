package ca.jg.accueil;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Fonds selon la saison : photos Unsplash (gratuites, 4K) cherchées par thème.
 * Fin novembre et décembre : neige et Noël ; janvier-février : hiver ; mars : dégel ;
 * avril-mai : printemps fleuri ; été : lacs, plages, champs ; automne : couleurs.
 * Sans clé Unsplash (assets/unsplash.key), on garde les images du jour de Bing.
 */
final class Saisons {
    /** {début MMJJ, fin MMJJ, nom, recherches…} — la première période qui contient la date l'emporte. */
    static final String[][] THEMES = {
            {"1120", "1231", "noel", "snowy village", "christmas market night", "snowy town christmas lights",
                    "snowy forest", "winter cabin snow", "snowy mountains", "northern lights snow"},
            {"0101", "0229", "hiver", "snowy landscape", "winter forest snow", "frozen lake", "snowy mountains",
                    "northern lights", "winter sunrise snow", "ice crystals"},
            {"0301", "0331", "degel", "melting snow river", "early spring landscape", "spring forest morning",
                    "waterfall spring", "maple forest spring"},
            {"0401", "0531", "printemps", "spring flowers field", "cherry blossom", "tulip field", "blooming orchard",
                    "spring meadow", "wildflowers mountains"},
            {"0601", "0831", "ete", "summer lake mountains", "tropical beach", "lavender field", "sunflower field",
                    "summer meadow", "coastline sunset", "alpine lake"},
            {"0901", "1119", "automne", "autumn forest", "fall foliage", "autumn lake reflection", "maple leaves autumn",
                    "misty autumn morning", "autumn mountains"},
    };
    static final long VALIDITE = 24 * 3600_000L;
    static final int VERSION = 2;            // à changer quand les critères changent : la télé refait sa liste
    /** Pas des paysages : gros plans d'objets, de gens, d'animaux de compagnie. */
    static final java.util.regex.Pattern PAS_PAYSAGE = java.util.regex.Pattern.compile(
            "(?i).*\\b(miniature|figurine|toy|ornament|bauble|gift|present|cookie|food|cup|mug|candle|"
            + "woman|man|girl|boy|child|kid|person|dog|cat|hand|close-?up)s?\\b.*");
    static final int PAR_RECHERCHE = 30;     // maximum d'Unsplash

    private static String cle;

    static String cle(Context c) {
        if (cle == null) {
            cle = "";
            try (InputStream in = c.getAssets().open("unsplash.key")) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[512];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                cle = new String(o.toByteArray(), StandardCharsets.UTF_8).trim();
            } catch (Exception ignored) { }
        }
        return cle;
    }

    static String[] themeDuJour() {
        Calendar k = Calendar.getInstance();
        String j = String.format(java.util.Locale.ROOT, "%02d%02d", k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
        for (String[] t : THEMES) if (j.compareTo(t[0]) >= 0 && j.compareTo(t[1]) <= 0) return t;
        return THEMES[0];
    }

    /** Hors du fil principal. Les photos de la saison, ou null (pas de clé, pas de réseau ni de réserve). */
    static List<Photos.Photo> catalogue(Context c) {
        String k = cle(c);
        if (k.isEmpty()) return null;
        String[] t = themeDuJour();
        File fic = new File(c.getFilesDir(), "saison.json");
        JSONObject cache = null;
        try { if (fic.exists()) cache = new JSONObject(new String(Photos.lireFichier(fic), StandardCharsets.UTF_8)); }
        catch (Exception e) { Log.w(Garde.T, "saison", e); }
        String id = t[2] + "-" + Integer.toHexString((VERSION + java.util.Arrays.toString(t)).hashCode());
        boolean frais = cache != null && id.equals(cache.optString("saison"))
                && System.currentTimeMillis() - cache.optLong("quand") < VALIDITE;
        if (!frais) {
            JSONArray tout = chercher(k, t);
            if (tout.length() > 0) {
                try {
                    cache = new JSONObject().put("saison", id).put("quand", System.currentTimeMillis()).put("photos", tout);
                    Photos.ecrire(fic, cache.toString().getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) { Log.w(Garde.T, "saison", e); }
            }
        }
        if (cache == null || !cache.optString("saison").startsWith(t[2] + "-")) return null;   // nouvelle saison, hors ligne
        JSONArray a = cache.optJSONArray("photos");
        if (a == null) return null;
        List<Photos.Photo> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Photos.Photo p = new Photos.Photo();
            p.nom = o.optString("n");
            p.url = o.optString("u");
            p.legende = o.optString("l");
            p.signal = o.optString("d");
            l.add(p);
        }
        Log.i(Garde.T, "saison " + t[2] + " : " + l.size() + " photos");
        return l.isEmpty() ? null : l;
    }

    private static JSONArray chercher(String cle, String[] t) {
        JSONArray out = new JSONArray();
        Set<String> vus = new HashSet<>();
        Random r = new Random();
        for (int q = 3; q < t.length; q++) {
            try {
                int page = 1 + r.nextInt(3);   // un peu de variété d'un jour à l'autre
                String url = "https://api.unsplash.com/search/photos?orientation=landscape&content_filter=high&per_page="
                        + PAR_RECHERCHE + "&page=" + page + "&query=" + URLEncoder.encode(t[q], "UTF-8");
                JSONArray ph = new JSONObject(lire(url, cle)).getJSONArray("results");
                for (int i = 0; i < ph.length(); i++) {
                    JSONObject o = ph.getJSONObject(i);
                    String id = o.getString("id");
                    int w = o.optInt("width"), h = o.optInt("height");
                    if (PAS_PAYSAGE.matcher(o.optString("alt_description", "") + " " + o.optString("description", "")).matches()) continue;
                    // vrai 4K : l'original doit couvrir 3840x2160 une fois recadré en 16:9 (jamais agrandi)
                    if (!vus.add(id) || w < 3840 || h < 2160 || w / (float) h < 1.3f || w / (float) h > 2.1f) continue;
                    String raw = o.getJSONObject("urls").getString("raw");
                    JSONObject u = o.optJSONObject("user");
                    JSONObject liens = o.optJSONObject("links");
                    out.put(new JSONObject()
                            .put("n", "us" + id.replaceAll("[^A-Za-z0-9_-]", ""))
                            .put("u", raw + (raw.contains("?") ? "&" : "?") + "w=3840&h=2160&fit=crop&crop=entropy&q=85&fm=jpg")
                            .put("l", "Photo : " + (u != null ? u.optString("name", "") : "") + " · Unsplash")
                            .put("d", liens != null ? liens.optString("download_location", "") : ""));
                }
            } catch (Exception e) { Log.i(Garde.T, "unsplash " + t[q] + " : " + e); }
        }
        return out;
    }

    private static long dernierSignal;

    /** Unsplash demande de signaler chaque photo utilisée (au plus une fois par 2 min, pour la limite de 50/h). */
    static void signaler(Context c, String lien) {
        if (lien == null || lien.isEmpty() || System.currentTimeMillis() - dernierSignal < 120_000) return;
        dernierSignal = System.currentTimeMillis();
        try { lire(lien, cle(c)); } catch (Exception e) { Log.i(Garde.T, "signal unsplash : " + e); }
    }

    private static String lire(String url, String cle) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(6000);
        h.setReadTimeout(20000);
        h.setRequestProperty("Authorization", "Client-ID " + cle);
        h.setRequestProperty("Accept-Version", "v1");
        try {
            if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { h.disconnect(); }
    }
}
