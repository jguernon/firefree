package ca.jg.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/** Petites icônes carrées « comme sur le téléphone » (les icônes Fire TV sont des bannières larges). */
final class Icones {
    /** Hors du fil principal. La vraie icône Google Play (servie par le ThinkCentre), sinon une icône dessinée. */
    static Drawable mobile(Context c, String pkg, int px) {
        try {
            java.io.File dos = new java.io.File(c.getCacheDir(), "icones");
            dos.mkdirs();
            java.io.File f = new java.io.File(dos, pkg + ".png");
            if (!f.exists() || f.length() == 0) {
                byte[] b = Photos.lire(Synchro.SERVEUR + "/icone/" + pkg + ".png");
                if (b != null && b.length > 100) Photos.ecrire(f, b);
            }
            if (f.exists()) {
                Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath());
                if (b != null) return new BitmapDrawable(c.getResources(), arrondi(b));
            }
        } catch (Exception e) { android.util.Log.i(Garde.T, "icône " + pkg + " : " + e); }
        return dessinee(c, pkg, px);
    }

    static Drawable dessinee(Context c, String pkg, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float s = px;
        switch (pkg) {
            case "com.netflix.ninja":
                k.drawColor(Color.BLACK);
                texte(k, p, "N", s * 0.5f, s * 0.80f, s * 0.86f, 0xFFE50914, Typeface.create("sans-serif-condensed", Typeface.BOLD));
                break;
            case "com.amazon.firebat":
                p.setShader(new LinearGradient(0, 0, 0, s, 0xFF1A98FF, 0xFF0F5FB8, Shader.TileMode.CLAMP));
                k.drawRect(0, 0, s, s, p);
                p.setShader(null);
                texte(k, p, "prime", s * 0.5f, s * 0.50f, s * 0.34f, Color.WHITE, Typeface.DEFAULT_BOLD);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(s * 0.06f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(Color.WHITE);
                k.drawArc(new RectF(s * 0.22f, s * 0.38f, s * 0.78f, s * 0.70f), 30, 120, false, p);
                break;
            case "com.disney.disneyplus":
                p.setShader(new LinearGradient(0, 0, s, s, 0xFF0B1E5B, 0xFF1C4FA0, Shader.TileMode.CLAMP));
                k.drawRect(0, 0, s, s, p);
                p.setShader(null);
                texte(k, p, "D+", s * 0.5f, s * 0.68f, s * 0.52f, Color.WHITE, Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
                break;
            case "com.amazon.firetv.youtube":
                k.drawColor(Color.WHITE);
                p.setColor(0xFFFF0000);
                k.drawRoundRect(new RectF(s * 0.14f, s * 0.27f, s * 0.86f, s * 0.73f), s * 0.14f, s * 0.14f, p);
                p.setColor(Color.WHITE);
                Path t = new Path();
                t.moveTo(s * 0.42f, s * 0.38f); t.lineTo(s * 0.62f, s * 0.5f); t.lineTo(s * 0.42f, s * 0.62f); t.close();
                k.drawPath(t, p);
                break;
            case "com.tubitv.ott":
                k.drawColor(0xFF7408FF);
                texte(k, p, "tubi", s * 0.5f, s * 0.64f, s * 0.40f, 0xFFFFF200, Typeface.DEFAULT_BOLD);
                break;
            default:
                try {   // autre app : son icône, recadrée au carré
                    Drawable d = c.getPackageManager().getApplicationIcon(pkg);
                    int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
                    float e = Math.max(s / w, s / h);
                    int dw = Math.round(w * e), dh = Math.round(h * e);
                    d.setBounds((px - dw) / 2, (px - dh) / 2, (px + dw) / 2, (px + dh) / 2);
                    d.draw(k);
                } catch (Exception ex) { return null; }
        }
        return new BitmapDrawable(c.getResources(), arrondi(b));
    }

    /** Coins arrondis comme une icône Android (rayon ~22 %). */
    static Bitmap arrondi(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(new android.graphics.BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        k.drawRoundRect(new RectF(0, 0, w, h), w * 0.22f, h * 0.22f, p);
        return b;
    }

    private static void texte(Canvas k, Paint p, String t, float x, float y, float taille, int coul, Typeface f) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(coul);
        p.setTypeface(f);
        p.setTextSize(taille);
        p.setTextAlign(Paint.Align.CENTER);
        k.drawText(t, x, y, p);
    }
}
