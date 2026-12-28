package com.blackhole.app;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Records raw audio so words can be shown while you're still talking: every few seconds the
 * newest stretch (cut at a pause) is sent to Groq and the words come back to the listener.
 * When you stop, the whole recording is saved as one WAV for the final, tidied transcription.
 */
final class LiveRecorder {
    interface Listener { void onLive(String textSoFar); }

    static final int RATE = 16000;                  // 16 kHz mono 16-bit = 32,000 bytes a second
    private static final int BPS = RATE * 2;
    private static final int CHUNK = 4 * BPS;        // send roughly every 4 s of speech
    private static final int MIN_CHUNK = 2 * BPS;
    private static final int QUIET = 500;

    private final Handler main;
    private final File dir;
    private final String key, vocab;
    private final boolean english;
    private final Listener listener;
    private final ExecutorService net = Executors.newSingleThreadExecutor();

    private AudioRecord ar;
    private Thread reader;
    private volatile boolean running;
    private volatile int amp;
    private volatile boolean liveOn;
    private byte[] data = new byte[BPS * 30];
    private int len;          // guarded by this
    private int lastCut;      // main thread only
    private int gen;          // main thread only; bumps when stopped so late answers are ignored
    private int pieces;
    private final StringBuilder live = new StringBuilder();
    /** Filter out the phone's own vibration, which sits below the voice. */
    boolean steady;
    private final double[] hp = new double[8];

    private static final double F = Math.tan(Math.PI * 230 / RATE);

    /** Two gentle low cuts in a row at 230 Hz; speech stays clear, the motor's hum goes. */
    private void cutHum(byte[] b, int n) {
        for (int i = 0; i + 1 < n; i += 2) {
            double x = (short) ((b[i] & 0xFF) | (b[i + 1] << 8));
            for (int k = 0; k < 2; k++) {
                double qf = k == 0 ? 0.541 : 1.307, norm = 1 / (1 + F / qf + F * F);
                int o = k * 4;
                double y = norm * (x - 2 * hp[o] + hp[o + 1]) - 2 * (F * F - 1) * norm * hp[o + 2] - (1 - F / qf + F * F) * norm * hp[o + 3];
                hp[o + 1] = hp[o]; hp[o] = x;
                hp[o + 3] = hp[o + 2]; hp[o + 2] = y;
                x = y;
            }
            int s = (int) Math.max(-32768, Math.min(32767, Math.round(x)));
            b[i] = (byte) s;
            b[i + 1] = (byte) (s >> 8);
        }
    }

    LiveRecorder(Handler main, File dir, String key, boolean english, String vocab, boolean showLive, Listener l) {
        this.main = main;
        this.dir = dir;
        this.key = key;
        this.english = english;
        this.vocab = vocab == null ? "" : vocab.trim();
        this.liveOn = showLive;
        this.listener = l;
    }

    @SuppressLint("MissingPermission") // the caller checks RECORD_AUDIO first
    boolean start() {
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, BPS));
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) { release(); return false; }
            ar.startRecording();
        } catch (RuntimeException e) {
            release();
            return false;
        }
        running = true;
        reader = new Thread(this::loop, "voice-type-mic");
        reader.start();
        if (liveOn) main.postDelayed(tick, 1000);
        return true;
    }

    private void loop() {
        byte[] buf = new byte[BPS / 10];
        while (running) {
            int n;
            try { n = ar.read(buf, 0, buf.length); } catch (RuntimeException e) { break; }
            if (n <= 0) continue;
            if (steady) cutHum(buf, n);
            int pk = 0;
            for (int i = 0; i + 1 < n; i += 2) {
                int s = Math.abs((short) ((buf[i] & 0xFF) | (buf[i + 1] << 8)));
                if (s > pk) pk = s;
            }
            if (pk > amp) amp = pk;
            synchronized (this) {
                if (len + n > data.length) {
                    byte[] bigger = new byte[Math.max(data.length * 2, len + n)];
                    System.arraycopy(data, 0, bigger, 0, len);
                    data = bigger;
                }
                System.arraycopy(buf, 0, data, len, n);
                len += n;
            }
        }
    }

    /** The loudest sample since the last call (like MediaRecorder.getMaxAmplitude). */
    int takeAmp() {
        int a = amp;
        amp = 0;
        return a;
    }

    String liveText() { return live.toString(); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running || !liveOn) return;
            int size;
            synchronized (LiveRecorder.this) { size = len; }
            if (size - lastCut >= CHUNK) {
                int cut = quietestPoint(Math.max(lastCut + MIN_CHUNK, size - BPS), size);
                byte[] piece;
                synchronized (LiveRecorder.this) {
                    piece = new byte[cut - lastCut];
                    System.arraycopy(data, lastCut, piece, 0, piece.length);
                }
                lastCut = cut;
                if (peak(piece) > QUIET) send(piece, gen);
            }
            main.postDelayed(this, 500);
        }
    };

    /** The quietest 25 ms between from and to (byte offsets), so pieces end in a pause, not mid-word. */
    private int quietestPoint(int from, int to) {
        int frame = BPS / 40;
        int best = to, bestE = Integer.MAX_VALUE;
        synchronized (this) {
            for (int f = (from / 2) * 2; f + frame <= to; f += frame) {
                long e = 0;
                for (int i = f; i + 1 < f + frame; i += 2) {
                    e += Math.abs((short) ((data[i] & 0xFF) | (data[i + 1] << 8)));
                }
                if (e < bestE) { bestE = (int) Math.min(Integer.MAX_VALUE, e); best = f + frame / 2; }
            }
        }
        return (best / 2) * 2;
    }

    private void send(byte[] piece, int myGen) {
        String context = live.length() > 200 ? live.substring(live.length() - 200) : live.toString();
        String prompt = (vocab + " " + context).trim();
        int n = ++pieces;
        net.execute(() -> {
            File f = new File(dir, "live_" + n + ".wav");
            try {
                writeWav(f, piece, 0, piece.length);
                String words = Groq.transcribe(f, key, english, prompt).trim();
                main.post(() -> {
                    if (myGen != gen || !running || words.isEmpty()) return;
                    if (live.length() > 0) live.append(' ');
                    live.append(words);
                    listener.onLive(live.toString());
                });
            } catch (IOException e) {
                // Hit the free limit or no connection: stop showing live words; the final pass still runs.
                if (e.getMessage() != null && e.getMessage().contains("limit")) liveOn = false;
            } finally {
                f.delete();
            }
        });
    }

    /** Stops and writes everything to one WAV. False if nothing was recorded. */
    boolean stop(File out) {
        running = false;
        gen++;
        main.removeCallbacks(tick);
        try { if (ar != null) ar.stop(); } catch (RuntimeException ignored) { }
        try { if (reader != null) reader.join(400); } catch (InterruptedException ignored) { }
        release();
        net.shutdown();
        if (out == null) return false;
        synchronized (this) {
            if (len < BPS / 4) return false;
            try {
                writeWav(out, data, 0, len);
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    private void release() {
        if (ar != null) {
            try { ar.release(); } catch (RuntimeException ignored) { }
            ar = null;
        }
    }

    private static int peak(byte[] b) {
        int pk = 0;
        for (int i = 0; i + 1 < b.length; i += 2) {
            int s = Math.abs((short) ((b[i] & 0xFF) | (b[i + 1] << 8)));
            if (s > pk) pk = s;
        }
        return pk;
    }

    static void writeWav(File f, byte[] pcm, int off, int n) throws IOException {
        try (OutputStream o = new FileOutputStream(f)) {
            byte[] h = new byte[44];
            put(h, 0, "RIFF");
            le(h, 4, 36 + n);
            put(h, 8, "WAVEfmt ");
            le(h, 16, 16);
            h[20] = 1;                 // PCM
            h[22] = 1;                 // mono
            le(h, 24, RATE);
            le(h, 28, BPS);
            h[32] = 2;                 // block align
            h[34] = 16;                // bits
            put(h, 36, "data");
            le(h, 40, n);
            o.write(h);
            o.write(pcm, off, n);
        }
    }

    private static void put(byte[] b, int at, String s) {
        for (int i = 0; i < s.length(); i++) b[at + i] = (byte) s.charAt(i);
    }

    private static void le(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >> 8);
        b[at + 2] = (byte) (v >> 16);
        b[at + 3] = (byte) (v >> 24);
    }
}
