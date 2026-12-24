package com.momen.heyecho;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.util.Set;

/**
 * Decides whether the wake phrase, and nothing else, was said. Two checks must agree:
 * 1. a short word list hears the phrase alone: silence before it, a pause after it, no other word around it;
 * 2. the full dictionary, which can hear any English word, hears the same phrase in the same sound.
 * The first check alone forces similar sounds into the phrase, which woke the phone during meetings.
 */
final class WakeWord implements AutoCloseable {
    private static final int RATE = EchoService.RATE, GUESSES = 5;

    private final Model model;
    private final String phrase;
    private final Set<String> taught;      // how the full dictionary writes the phrase in the user's own voice
    private final Recognizer list;
    private final byte[] recent = new byte[RATE * 2 * 5];
    private long total;                    // bytes heard so far
    private double peak;
    private int quiet;
    private boolean refused;               // this utterance was already checked and refused
    /** What the full dictionary wrote for the last sound that passed the first check. */
    String heardAs = "";
    /** Whether the last sound that passed the first check also passed the second. */
    boolean agreed;

    WakeWord(Model model, String phrase, Set<String> taught) throws IOException {
        this.model = model;
        this.phrase = phrase;
        this.taught = taught;
        list = new Recognizer(model, RATE, EchoService.grammar(phrase));
        list.setWords(true);
        list.setPartialWords(true);
    }

    /** Takes the next bit of sound. 0 = nothing, 1 = the phrase, 2 = the phrase and "eyes up"; then see agreed. */
    int hear(byte[] pcm, int n) throws JSONException, IOException {
        for (int i = 0; i < n; i++) recent[(int) ((total + i) % recent.length)] = pcm[i];
        total += n;
        boolean fin = list.acceptWaveForm(pcm, n);
        double loud = EchoService.loudness(pcm, n);
        peak = Math.max(peak * 0.97, loud);
        quiet = loud < peak * 0.25 ? quiet + 1 : 0;
        if (!fin && quiet < 3) return 0;   // still talking: more words may follow
        JSONObject res = new JSONObject(fin ? list.getResult() : list.getPartialResult());
        JSONArray words = res.optJSONArray(fin ? "result" : "partial_result");
        boolean skip = refused;
        if (fin) refused = false;
        if (skip) return 0;
        int kind = EchoService.match(words, phrase);
        if (kind == 0) { if (fin) EchoService.nearMiss(res, phrase); return 0; }
        agreed = secondCheck(words.optJSONObject(0).optDouble("start"));
        if (!agreed) refused = !fin;
        return kind;
    }

    private boolean secondCheck(double start) throws JSONException, IOException {
        long from = Math.max(Math.max(0, total - recent.length), (long) ((start - 0.5) * RATE) * 2);
        byte[] sound = new byte[(int) (total - from)];
        for (int i = 0; i < sound.length; i++) sound[i] = recent[(int) ((from + i) % recent.length)];
        try (Recognizer full = new Recognizer(model, RATE)) {
            full.setMaxAlternatives(GUESSES);
            full.acceptWaveForm(sound, sound.length);
            JSONArray guesses = new JSONObject(full.getFinalResult()).optJSONArray("alternatives");
            heardAs = "";
            for (int i = 0; guesses != null && i < guesses.length(); i++) {
                String t = guesses.optJSONObject(i).optString("text").trim();
                if (i == 0) heardAs = t;
                if (t.equals(phrase) || t.startsWith(phrase + " eyes") || (i == 0 && taught.contains(t))) return true;
            }
        }
        Log.i(EchoService.TAG, "sounded like the wake phrase, but the second check did not agree");
        return false;
    }

    @Override public void close() { list.close(); }
}
