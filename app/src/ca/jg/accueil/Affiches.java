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
    static Bitmap image(Context c, String titre) {
        File dos = new File(c.getCacheDir(), "affiches");
        dos.mkdirs();
        File f = new File(dos, Integer.toHexString(titre.hashCode()) + ".jpg");
        File rien = new File(dos, Integer.toHexString(titre.hashCode()) + ".aucune");
        if (!f.exists() && !rien.exists()) {
            String url = chercher(c, titre);
            if (url == null || !Photos.telecharger(url, f)) {
                try { rien.createNewFile(); } catch (Exception ignored) { }
                return null;
            }
        }
        return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
    }

    private static String chercher(Context c, String titre) {
        String k = cle(c);
        if (k.isEmpty()) return null;
        try {
            String q = titre, an = null;
            Matcher m = ANNEE.matcher(titre);
            if (m.matches()) { q = m.group(1); an = m.group(2); }
            String url = "https://api.themoviedb.org/3/search/multi?language=fr-CA&include_adult=false&api_key=" + k
                    + "&query=" + URLEncoder.encode(q, "UTF-8");
            byte[] b = Photos.lire(url);
            if (b == null) return null;
            JSONArray r = new JSONObject(new String(b, StandardCharsets.UTF_8)).getJSONArray("results");
            JSONObject choix = null;
            for (int i = 0; i < r.length(); i++) {
                JSONObject o = r.getJSONObject(i);
                if (o.optString("backdrop_path", "").isEmpty() || "person".equals(o.optString("media_type"))) continue;
                String date = o.optString("release_date", o.optString("first_air_date", ""));
                if (an != null && !date.startsWith(an)) { if (choix == null) choix = o; continue; }
                choix = o;
                break;
            }
            return choix == null ? null : "https://image.tmdb.org/t/p/w780" + choix.getString("backdrop_path");
        } catch (Exception e) {
            Log.i(Garde.T, "tmdb " + titre + " : " + e);
            return null;
        }
    }
}
