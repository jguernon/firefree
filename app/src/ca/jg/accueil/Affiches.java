package ca.jg.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Images des titres « à reprendre » : TMDB, par le titre. Gardées sur la télé. */
final class Affiches {
    private static String cle;
    private static final Pattern ANNEE = Pattern.compile("^(.*?)\\s*\\((\\d{4})\\)\\s*$");

    static String cle(Context c) {
        if (cle == null) {
            try (InputStream in = c.getAssets().open("tmdb.key")) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024]; int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                cle = new String(o.toByteArray(), StandardCharsets.UTF_8).trim();
            } catch (Exception e) { cle = ""; }
        }
        return cle;
    }

    /** Hors du fil principal. */
    static synchronized Bitmap image(Context c, String titre) {
        File dos = new File(c.getCacheDir(), "affiches");
        dos.mkdirs();
        File f = new File(dos, Integer.toHexString(titre.hashCode()) + ".jpg");
        File rien = new File(dos, Integer.toHexString(titre.hashCode()) + ".aucune2");   // 2 : recherche tolérante
        if (!f.exists() && !rien.exists()) {
            String url = chercher(c, titre);
            if (url == null || !Photos.telecharger(url, f)) {
                try { rien.createNewFile(); } catch (Exception ignored) { }
                return null;
            }
        }
        return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
    }

    private static JSONObject dernierChoix;

    /** Services (identifiants TMDB) -> apps de la télé. */
    private static final Object[][] SERVICES = {
            {8, "com.netflix.ninja"}, {1796, "com.netflix.ninja"}, {119, "com.amazon.firebat"}, {9, "com.amazon.firebat"},
            {2100, "com.amazon.firebat"}, {337, "com.disney.disneyplus"}, {73, "com.tubitv.ott"}};

    /** Hors du fil principal. L'app où ce titre est offert au Canada (selon TMDB), ou "" si on ne sait pas. */
    static synchronized String app(Context c, String titre) {
        File dos = new File(c.getCacheDir(), "affiches");
        dos.mkdirs();
        File f = new File(dos, Integer.toHexString(titre.hashCode()) + ".app");
        try { if (f.exists()) return new String(Photos.lireFichier(f), StandardCharsets.UTF_8); } catch (Exception ignored) { }
        String pkg = "";
        try {
            dernierChoix = null;
            if (chercher(c, titre) != null && dernierChoix != null) {
                String type = dernierChoix.optString("media_type", "movie");
                byte[] b = Photos.lire("https://api.themoviedb.org/3/" + type + "/" + dernierChoix.getLong("id")
                        + "/watch/providers?api_key=" + cle(c));
                JSONObject ca = b == null ? null : new JSONObject(new String(b, StandardCharsets.UTF_8))
                        .optJSONObject("results");
                ca = ca == null ? null : ca.optJSONObject("CA");
                android.content.pm.PackageManager pm = c.getPackageManager();
                if (ca != null) for (String sorte : new String[]{"flatrate", "free", "ads"}) {
                    JSONArray l = ca.optJSONArray(sorte);
                    if (l == null || !pkg.isEmpty()) continue;
                    for (int i = 0; i < l.length() && pkg.isEmpty(); i++) {
                        int id = l.getJSONObject(i).optInt("provider_id");
                        for (Object[] sv : SERVICES) {
                            if ((int) sv[0] != id) continue;
                            try { pm.getPackageInfo((String) sv[1], 0); pkg = (String) sv[1]; break; } catch (Exception ignored) { }
                        }
                    }
                }
            }
            Photos.ecrire(f, pkg.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { Log.i(Garde.T, "service " + titre + " : " + e); }
        return pkg;
    }

    private static String chercher(Context c, String titre) {
        String k = cle(c);
        if (k.isEmpty()) return null;
        try {
            String q = titre, an = null;
            Matcher m = ANNEE.matcher(titre);
            if (m.matches()) { q = m.group(1); an = m.group(2); }
            String net = q.replaceAll("(?i)\\b(extended|director'?s cut|version longue|unrated)\\b", "").trim();
            // 1) le titre tel quel ; 2) sans « Extended » ; 3) le premier mot seulement, en gardant le résultat
            //    qui ressemble au titre (faute de frappe de l'app : « Avengers : Engdame »)
            String premier = net.split("[\\s:,-]+")[0];
            String[] essais = {q, net, premier};
            for (int e = 0; e < essais.length; e++) {
                if (essais[e].length() < 2 || (e > 0 && essais[e].equals(essais[e - 1]))) continue;
                JSONObject o = resultat(k, essais[e], an, e == 2 ? net : null);
                if (o != null) {
                    dernierChoix = o;
                    return "https://image.tmdb.org/t/p/w780" + o.getString("backdrop_path");
                }
            }
            return null;
        } catch (Exception e) {
            Log.i(Garde.T, "tmdb " + titre + " : " + e);
            return null;
        }
    }

    private static JSONObject resultat(String k, String q, String an, String ressemble) throws Exception {
        String url = "https://api.themoviedb.org/3/search/multi?language=fr-CA&include_adult=false&api_key=" + k
                + "&query=" + URLEncoder.encode(q, "UTF-8");
        byte[] b = Photos.lire(url);
        if (b == null) return null;
        JSONArray r = new JSONObject(new String(b, StandardCharsets.UTF_8)).getJSONArray("results");
        JSONObject choix = null;
        for (int i = 0; i < r.length(); i++) {
            JSONObject o = r.getJSONObject(i);
            if (o.optString("backdrop_path", "").isEmpty() || "person".equals(o.optString("media_type"))) continue;
            if (ressemble != null && !Garde.pareil(o.optString("title", o.optString("name", "")), ressemble)
                    && !Garde.pareil(o.optString("original_title", o.optString("original_name", "")), ressemble)) continue;
            String date = o.optString("release_date", o.optString("first_air_date", ""));
            if (an != null && !date.startsWith(an)) { if (choix == null) choix = o; continue; }
            return o;
        }
        return choix;
    }

}
