package com.colorpencil.escape.audio;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.colorpencil.escape.data.SaveManager;

/** Tiny procedural audio engine (no asset files): short synthesized effects + looping background melody. */
public final class Sfx {
    public static final int TAP = 0, ESCAPE = 1, BLOCKED = 2, WIN = 3, COIN = 4, TICK = 5, FAIL = 6;
    private static final int RATE = 22050;
    private final SaveManager save; private final Vibrator vib; private final Handler h = new Handler(Looper.getMainLooper());
    private final short[][] cache = new short[7][];
    private AudioTrack music;

    public Sfx(Context c, SaveManager s) {
        save = s; vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        cache[TAP] = tone(new double[]{660}, new double[]{0.05}, 0.35);
        cache[ESCAPE] = tone(new double[]{440, 587, 784}, new double[]{0.06, 0.06, 0.1}, 0.4);
        cache[BLOCKED] = tone(new double[]{150, 120}, new double[]{0.09, 0.12}, 0.45);
        cache[WIN] = tone(new double[]{523, 659, 784, 1047}, new double[]{0.12, 0.12, 0.12, 0.3}, 0.45);
        cache[COIN] = tone(new double[]{988, 1319}, new double[]{0.06, 0.14}, 0.35);
        cache[TICK] = tone(new double[]{900}, new double[]{0.02}, 0.25);
        cache[FAIL] = tone(new double[]{392, 330, 262}, new double[]{0.15, 0.15, 0.3}, 0.45);
    }

    private static short[] tone(double[] f, double[] d, double vol) {
        int total = 0; for (double x : d) total += (int) (x * RATE);
        short[] out = new short[total]; int pos = 0;
        for (int n = 0; n < f.length; n++) {
            int len = (int) (d[n] * RATE);
            for (int i = 0; i < len; i++) {
                double env = Math.min(1, i / 120.0) * Math.min(1, (len - i) / 400.0);
                out[pos++] = (short) (Math.sin(2 * Math.PI * f[n] * i / RATE) * env * vol * Short.MAX_VALUE);
            }
        }
        return out;
    }

    public void play(int id) {
        if (!save.sound()) return;
        final short[] pcm = cache[id];
        try {
            final AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, pcm.length * 2, AudioTrack.MODE_STATIC);
            t.write(pcm, 0, pcm.length); t.play();
            h.postDelayed(() -> { try { t.release(); } catch (Exception ignored) {} }, pcm.length * 1000L / RATE + 300);
        } catch (Exception ignored) {}
    }

    public void buzz(long ms) {
        if (!save.vibration() || vib == null || !vib.hasVibrator()) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            else vib.vibrate(ms);
        } catch (Exception ignored) {}
    }

    // ---- music ----
    public void startMusic() {
        if (!save.music() || music != null) return;
        double[] notes = {523, 587, 659, 784, 659, 587, 523, 392, 440, 523, 587, 523, 440, 392, 330, 392};
        double[] bass = {131, 131, 98, 98, 110, 110, 98, 98};
        int step = (int) (0.34 * RATE); short[] pcm = new short[notes.length * step];
        for (int n = 0; n < notes.length; n++)
            for (int i = 0; i < step; i++) {
                double env = Math.min(1, i / 300.0) * Math.exp(-i / (step * 0.55));
                double v = Math.sin(2 * Math.PI * notes[n] * i / RATE) * 0.5 * env
                         + Math.sin(2 * Math.PI * bass[n / 2] * (n * step + i) / RATE) * 0.35;
                pcm[n * step + i] = (short) (v * 0.12 * Short.MAX_VALUE);
            }
        try {
            music = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, pcm.length * 2, AudioTrack.MODE_STATIC);
            music.write(pcm, 0, pcm.length);
            music.setLoopPoints(0, pcm.length, -1);
            music.play();
        } catch (Exception e) { music = null; }
    }
    public void stopMusic() { if (music != null) { try { music.stop(); music.release(); } catch (Exception ignored) {} music = null; } }
    public void pauseMusic() { if (music != null) try { music.pause(); } catch (Exception ignored) {} }
    public void resumeMusic() { if (music != null) try { music.play(); } catch (Exception ignored) {} else startMusic(); }
}
