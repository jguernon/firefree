package ca.jg.accueil;

import android.media.AudioFormat;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.TextToSpeechService;
import android.speech.tts.Voice;
import android.util.Log;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Moteur de voix muet. Netflix lit son écran à voix haute quand un lecteur d'écran est actif :
 * ce qu'il veut dire arrive ici, et on le passe à Garde (titre Netflix pour « À reprendre ») au lieu de le prononcer.
 */
public class Voix extends TextToSpeechService {
    
    String[] langue = {"eng", "USA", ""};

    @Override protected int onIsLanguageAvailable(String lang, String country, String variant) {
        Log.d(Garde.T, "voix: dispo? " + lang + "-" + country);
        return TextToSpeech.LANG_COUNTRY_AVAILABLE;
    }
    @Override protected String[] onGetLanguage() { Log.d(Garde.T, "voix: langue?"); return langue; }
    @Override protected int onLoadLanguage(String lang, String country, String variant) {
        langue = new String[]{lang == null ? "eng" : lang, country == null ? "" : country, ""};
        return TextToSpeech.LANG_COUNTRY_AVAILABLE;
    }
    @Override protected void onStop() {}

    static final Locale[] LOCALES = {Locale.US, Locale.CANADA_FRENCH, Locale.UK, Locale.FRANCE, Locale.CANADA};

    static Voice voix(Locale l) {
        return new Voice("firefree-" + l.toLanguageTag(), l, Voice.QUALITY_NORMAL, Voice.LATENCY_LOW, false, new HashSet<>());
    }

    @Override public List<Voice> onGetVoices() {
        Log.d(Garde.T, "voix: liste des voix?");
        List<Voice> v = new ArrayList<>();
        for (Locale l : LOCALES) v.add(voix(l));
        return v;
    }
    @Override public String onGetDefaultVoiceNameFor(String lang, String country, String variant) {
        Log.d(Garde.T, "voix: défaut pour " + lang + "-" + country);
        Locale l = country == null || country.isEmpty() ? new Locale(lang) : new Locale(lang, country);
        for (Locale x : LOCALES) if (x.getISO3Language().equals(l.getISO3Language())
                && (country == null || country.isEmpty() || x.getISO3Country().equals(l.getISO3Country()))) return "firefree-" + x.toLanguageTag();
        return "cotes-en-US";
    }
    @Override public int onIsValidVoiceName(String name) { return TextToSpeech.SUCCESS; }
    @Override public int onLoadVoice(String name) { Log.d(Garde.T, "voix: charger " + name); return TextToSpeech.SUCCESS; }

    @Override protected void onSynthesizeText(SynthesisRequest req, SynthesisCallback cb) {
        CharSequence t = req.getCharSequenceText();
        String texte = t == null ? "" : t.toString();
        Log.d(Garde.T, "voix [" + req.getCallerUid() + "] " + texte);
        Garde c = Garde.instance;
        if (c != null && !texte.isEmpty()) c.voix(texte);
        cb.start(16000, AudioFormat.ENCODING_PCM_16BIT, 1);   // silence
        cb.done();
    }
}
