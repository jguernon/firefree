package ca.jg.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Paysages 4K gratuits : les images du jour de Bing (3840x2160), de plusieurs pays.
 * Le catalogue grossit chaque jour ; une réserve reste sur la télé pour tourner sans réseau.
 */
final class Photos {
    static final String[] PAYS = {"fr-CA", "fr-FR", "en-CA", "en-US", "en-GB", "de-DE", "it-IT", "es-ES",
            "ja-JP", "en-AU", "pt-BR", "en-IN", "zh-CN"};
    static final int RESERVE = 100;              // images gardées sur la télé
    static final long RAFRAICHIR = 6 * 3600_000L;

    static final class Photo { String nom, url, legende, signal; }

    private static List<Photo> ordre = new ArrayList<>();
    private static int pos;
    private static long chargee;

    /** Hors du fil principal. Rend {Bitmap, légende} à la taille de l'écran, ou null. */
    static synchronized Object[] suivante(Context c, int larg, int haut) {
        File dossier = new File(c.getFilesDir(), "photos");
        dossier.mkdirs();
        if (System.currentTimeMillis() - chargee > RAFRAICHIR || ordre.isEmpty()) charger(c, dossier);
        for (int essai = 0; essai < 6; essai++) {
            Photo p = prochaine();
            if (p == null) return null;
            File f = new File(dossier, p.nom + ".jpg");
            boolean nouvelle = !f.exists();
            if (nouvelle && (p.url == null || !telecharger(p.url, f))) continue;
            if (nouvelle) Saisons.signaler(c, p.signal);
            Bitmap b = decoder(f, larg, haut);
            if (b != null) {
                f.setLastModified(System.currentTimeMillis());
                elaguer(dossier);
                return new Object[]{b, p.legende};
            }
            f.delete();
        }
        return null;
    }

    private static Photo prochaine() {
        if (ordre.isEmpty()) return null;
        if (pos >= ordre.size()) { Collections.shuffle(ordre); pos = 0; }
        return ordre.get(pos++);
    }

    /** Catalogue : la saison (Unsplash) si on a une clé ; sinon celui gardé sur la télé + les nouveautés de Bing. */
    private static void charger(Context c, File dossier) {
        chargee = System.currentTimeMillis();
        List<Photo> saison = Saisons.catalogue(c);   // photos de la saison (Unsplash), sinon Bing
        if (saison != null) {
            Collections.shuffle(saison);
            ordre = saison;
            pos = 0;
            return;
        }
        File fic = new File(c.getFilesDir(), "catalogue.json");
        JSONObject cat = new JSONObject();
        try {
            if (fic.exists()) cat = new JSONObject(new String(lireFichier(fic), StandardCharsets.UTF_8));
        } catch (Exception e) { Log.w(Garde.T, "catalogue", e); }
        int avant = cat.length();
        for (String pays : PAYS) {
            for (int idx : new int[]{0, 7}) {
                try {
                    byte[] b = lire("https://www.bing.com/HPImageArchive.aspx?format=js&n=8&idx=" + idx + "&mkt=" + pays);
                    if (b == null) continue;
                    JSONArray im = new JSONObject(new String(b, StandardCharsets.UTF_8)).getJSONArray("images");
                    for (int i = 0; i < im.length(); i++) {
                        JSONObject o = im.getJSONObject(i);
                        String base = o.getString("urlbase");                  // /th?id=OHR.LacMoraine_FR-CA123
                        String nom = base.replaceAll(".*OHR\\.", "").replaceAll("_.*", "");
                        if (nom.isEmpty()) continue;
                        // légende : française d'abord, puis anglaise, puis autre langue latine ; jamais japonais ni chinois
                        int prio = pays.startsWith("fr") ? 3 : pays.startsWith("en") ? 2
                                : (pays.startsWith("ja") || pays.startsWith("zh")) ? 0 : 1;
                        JSONObject deja = cat.optJSONObject(nom);
                        int prioDeja = deja == null ? -1 : deja.optInt("p", deja.optBoolean("fr") ? 3 : 2);
                        if (deja != null && deja.optString("l").matches(".*[\\u3040-\\u30ff\\u4e00-\\u9fff].*")) prioDeja = -1;
                        if (prio <= prioDeja) continue;
                        String leg = prio == 0 ? "" : o.optString("copyright", "").replaceAll("\\s*\\(©.*$", "").trim();
                        cat.put(nom, new JSONObject().put("u", "https://www.bing.com" + base + "_UHD.jpg").put("l", leg).put("p", prio));
                        avant = -1;   // à réécrire
                    }
                } catch (Exception e) { Log.i(Garde.T, "bing " + pays + " : " + e); }
            }
        }
        if (cat.length() > avant) {
            try { ecrire(fic, cat.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { Log.w(Garde.T, "catalogue", e); }
        }
        List<Photo> n = new ArrayList<>();
        for (java.util.Iterator<String> it = cat.keys(); it.hasNext(); ) {
            String nom = it.next();
            JSONObject o = cat.optJSONObject(nom);
            Photo p = new Photo();
            p.nom = nom;
            p.url = o != null ? o.optString("u", null) : null;
            p.legende = o != null ? o.optString("l", "") : "";
            n.add(p);
        }
        if (n.isEmpty()) {   // ni réseau ni catalogue : ce qui reste sur la télé
            String[] l = dossier.list((d, x) -> x.endsWith(".jpg"));
            if (l != null) for (String x : l) { Photo p = new Photo(); p.nom = x.replace(".jpg", ""); p.legende = ""; n.add(p); }
        }
        if (n.isEmpty()) return;
        Collections.shuffle(n);
        ordre = n;
        pos = 0;
    }

    static Bitmap decoder(File f, int larg, int haut) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        int s = 1;
        while (o.outWidth / (s * 2) >= larg && o.outHeight / (s * 2) >= haut) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        // ramène à la taille voulue (garde la netteté au zoom sans gaspiller la mémoire)
        if (b != null && b.getWidth() > larg * 1.25f) {
            float k = Math.max((float) larg / b.getWidth(), (float) haut / b.getHeight());
            Bitmap r = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            if (r != b) b.recycle();
            b = r;
        }
        return b;
    }

    private static void elaguer(File dossier) {
        File[] l = dossier.listFiles((d, x) -> x.endsWith(".jpg"));
        if (l == null || l.length <= RESERVE) return;
        Arrays.sort(l, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < l.length - RESERVE; i++) l[i].delete();
    }

    static boolean telecharger(String url, File dest) {
        try {
            byte[] b = lire(url);
            if (b == null || b.length < 10_000) return false;
            ecrire(dest, b);
            return true;
        } catch (Exception e) {
            Log.i(Garde.T, "image " + url + " : " + e);
            return false;
        }
    }

    static byte[] lire(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(6000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; AFTKRT) AppleWebKit/537.36");
        try {
            if (h.getResponseCode() != 200) return null;
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toByteArray();
            }
        } finally { h.disconnect(); }
    }

    /** Android 7 n'a pas java.nio.file. */
    static byte[] lireFichier(File f) throws Exception {
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    static void ecrire(File f, byte[] b) throws Exception {
        File t = new File(f.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(t)) { o.write(b); }
        if (!t.renameTo(f)) throw new Exception("renommage " + f);
    }
}
