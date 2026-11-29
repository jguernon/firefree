package ca.jg.accueil;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.service.notification.NotificationListenerService;
import android.util.Log;

import java.util.List;

/** Ce qui joue sur la télé (titre annoncé par l'app, quand elle le fait). Autorisé par l'installateur. */
public final class Ecoute extends NotificationListenerService {
    private MediaSessionManager msm;
    private final MediaSessionManager.OnActiveSessionsChangedListener l = this::sessions;

    @Override public void onListenerConnected() {
        try {
            msm = getSystemService(MediaSessionManager.class);
            ComponentName moi = new ComponentName(this, Ecoute.class);
            msm.addOnActiveSessionsChangedListener(l, moi);
            sessions(msm.getActiveSessions(moi));
        } catch (Throwable e) { Log.w(Garde.T, "écoute", e); }
    }

    @Override public void onListenerDisconnected() {
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(l); } catch (Throwable ignored) { }
    }

    private void sessions(List<MediaController> l) {
        if (l == null) return;
        for (MediaController m : l) {
            journal(m);
            m.registerCallback(new MediaController.Callback() {
                @Override public void onMetadataChanged(MediaMetadata md) { journal(m); }
                @Override public void onPlaybackStateChanged(android.media.session.PlaybackState p) { debut(m, p); noter(m); }
            });
            noter(m);
        }
    }

    private static final java.util.Map<String, Long> notes = new java.util.HashMap<>();
    /** Netflix n'annonce pas ce qui joue : le titre sélectionné juste avant le début de la lecture. */
    private static String nfEnLecture;
    private static boolean nfJoue;

    private static void debut(MediaController m, android.media.session.PlaybackState p) {
        if (!"com.netflix.ninja".equals(m.getPackageName()) || p == null) return;
        boolean joue = p.getState() == android.media.session.PlaybackState.STATE_PLAYING;
        if (joue && !nfJoue) {
            String t = Garde.netflixTitre;
            nfEnLecture = t != null && System.currentTimeMillis() - Garde.netflixQuand < 15 * 60_000 ? t : null;
            Log.i(Garde.T, "netflix joue : " + nfEnLecture);
        }
        nfJoue = joue;
    }

    /** En lecture depuis au moins une minute : on le note (au plus une fois par 10 min par titre). */
    private void noter(MediaController m) {
        android.media.session.PlaybackState p = m.getPlaybackState();
        if (p == null || p.getState() != android.media.session.PlaybackState.STATE_PLAYING || p.getPosition() < 60_000) return;
        MediaMetadata md = m.getMetadata();
        if (md == null) md = new MediaMetadata.Builder().build();
        String id = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        String gti = id != null && id.matches("amzn1\\.dv\\.gti\\.[0-9a-f-]{36}") ? id : null;
        String titre = null;
        if (gti == null) {
            for (String k : new String[]{MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE}) {
                String t = md.getString(k);
                if (t != null && !t.trim().isEmpty()) { titre = t.trim(); break; }
            }
            if (titre == null && "com.netflix.ninja".equals(m.getPackageName())) titre = nfEnLecture;
            if (titre == null) return;
        }
        String cle = gti != null ? gti : titre;
        Long avant = notes.get(cle);
        if (avant != null && System.currentTimeMillis() - avant < 10 * 60_000) return;
        notes.put(cle, System.currentTimeMillis());
        Log.i(Garde.T, "vu " + m.getPackageName() + " : " + cle);
        Synchro.vu(this, gti, titre, m.getPackageName(), () -> {
            Accueil a = Accueil.courant;
            if (a != null && a.ecran != null) a.ecran.recentsChanges();
        });
    }

    private void journal(MediaController m) {
        MediaMetadata md = m.getMetadata();
        StringBuilder s = new StringBuilder("lecture " + m.getPackageName() + " :");
        if (md != null) for (String k : md.keySet()) {
            Object v = md.getString(k);
            if (v == null) try { v = md.getLong(k); } catch (Throwable ignored) { }
            s.append(" [").append(k).append("=").append(v).append("]");
        }
        Log.i(Garde.T, s.toString());
    }
}
