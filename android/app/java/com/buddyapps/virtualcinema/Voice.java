package com.buddyapps.virtualcinema;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Process;

/**
 * Live two-person voice over the same socket as the theatre sync.
 * Raw 16 kHz mono PCM, 20 ms frames. Nothing is ever written to storage.
 */
class Voice {
    static final int RATE = 16000;
    static final int FRAME_SAMPLES = 320;  // 20 ms
    static final int FRAME_BYTES = FRAME_SAMPLES * 2;

    interface Listener {
        void onLevel(float rms);
        void onError(String msg);
    }

    private final Net net;
    private final Listener listener;
    private AudioRecord record;
    private AudioTrack track;
    private AcousticEchoCanceler aec;
    private NoiseSuppressor ns;
    private Thread thread;
    private volatile boolean running;
    private volatile boolean muted = true;
    private volatile float gain = 0.7f;
    private volatile float volume = 1f;

    Voice(Net net, Listener l) {
        this.net = net;
        this.listener = l;
    }

    boolean isRunning() {
        return running;
    }

    void setMuted(boolean m) {
        muted = m;
    }

    boolean isMuted() {
        return muted;
    }

    void setGain(int percent) {
        gain = Math.max(0f, Math.min(2f, percent / 100f));
    }

    void setVolume(int percent) {
        volume = Math.max(0f, Math.min(1f, percent / 100f));
        if (track != null) {
            try {
                track.setVolume(volume);
            } catch (Exception ignored) {
            }
        }
    }

    boolean start(boolean echoCancel, boolean noiseSuppress) {
        if (running) return true;
        int minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) minBuf = FRAME_BYTES * 8;
        try {
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf, FRAME_BYTES * 4));
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                listener.onError("Microphone could not start");
                release();
                return false;
            }
            try {
                if (echoCancel && AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(record.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
            } catch (Exception ignored) {
            }
            try {
                if (noiseSuppress && NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(record.getAudioSessionId());
                    if (ns != null) ns.setEnabled(true);
                }
            } catch (Exception ignored) {
            }

            int trackBuf = Math.max(
                    AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT), FRAME_BYTES * 6);
            track = new AudioTrack(AudioManager.STREAM_MUSIC, RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    trackBuf, AudioTrack.MODE_STREAM);
            track.setVolume(volume);
            track.play();

            record.startRecording();
            running = true;
            thread = new Thread(this::loop, "vc-voice");
            thread.start();
            return true;
        } catch (Exception e) {
            listener.onError("Voice failed: " + e.getClass().getSimpleName());
            release();
            return false;
        }
    }

    private void loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        byte[] buf = new byte[FRAME_BYTES];
        while (running) {
            int n = record.read(buf, 0, FRAME_BYTES);
            if (n <= 0) continue;
            float rms = 0f;
            for (int i = 0; i < n - 1; i += 2) {
                short s = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
                rms += (float) s * s;
            }
            rms = (float) Math.sqrt(rms / Math.max(1, n / 2)) / 32768f;
            listener.onLevel(rms);
            if (muted) continue;
            if (gain != 1f) {
                for (int i = 0; i < n - 1; i += 2) {
                    short s = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
                    int v = (int) (s * gain);
                    v = Math.max(-32768, Math.min(32767, v));
                    buf[i] = (byte) (v & 0xFF);
                    buf[i + 1] = (byte) ((v >> 8) & 0xFF);
                }
            }
            net.sendVoice(buf, n);
        }
    }

    void play(byte[] pcm, int len) {
        AudioTrack t = track;
        if (t == null || pcm == null || len <= 0) return;
        try {
            t.write(pcm, 0, len);
        } catch (Exception ignored) {
        }
    }

    void stop() {
        running = false;
        release();
        listener.onLevel(0f);
    }

    private void release() {
        try {
            if (record != null) {
                try {
                    record.stop();
                } catch (Exception ignored) {
                }
                record.release();
            }
        } catch (Exception ignored) {
        }
        record = null;
        try {
            if (aec != null) {
                aec.setEnabled(false);
                aec.release();
            }
        } catch (Exception ignored) {
        }
        aec = null;
        try {
            if (ns != null) {
                ns.setEnabled(false);
                ns.release();
            }
        } catch (Exception ignored) {
        }
        ns = null;
        try {
            if (track != null) {
                track.stop();
                track.release();
            }
        } catch (Exception ignored) {
        }
        track = null;
    }
}
