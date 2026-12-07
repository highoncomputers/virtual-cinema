package com.buddyapps.virtualcinema;

import android.content.Context;
import android.content.SharedPreferences;

/** All persisted user preferences. No personal data beyond a display name. */
final class Prefs {
    private static final String FILE = "vc_prefs";

    static final String NAME = "name";
    static final String QUALITY = "quality";          // low | medium | high
    static final String MASTER_VOL = "master_vol";    // 0..100
    static final String MIC_GAIN = "mic_gain";        // 0..100
    static final String VOICE_ON = "voice_on";
    static final String ECHO_CANCEL = "echo_cancel";
    static final String NOISE_SUPPRESS = "noise_suppress";
    static final String CAMERA_ON = "camera_on";
    static final String RELAY_URL = "relay_url";
    static final String LAST_VIDEO = "last_video";

    static final String DEFAULT_RELAY = "";  // empty = LAN-only / direct

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String name(Context c) {
        String n = sp(c).getString(NAME, "");
        if (n == null || n.trim().isEmpty()) return "Guest";
        return n.trim();
    }

    static void setName(Context c, String n) {
        sp(c).edit().putString(NAME, n.trim()).apply();
    }

    static String quality(Context c) {
        return sp(c).getString(QUALITY, "medium");
    }

    static int masterVolume(Context c) {
        return sp(c).getInt(MASTER_VOL, 80);
    }

    static int micGain(Context c) {
        return sp(c).getInt(MIC_GAIN, 70);
    }

    static boolean voiceOn(Context c) {
        return sp(c).getBoolean(VOICE_ON, true);
    }

    static String relay(Context c) {
        String r = sp(c).getString(RELAY_URL, DEFAULT_RELAY);
        return r == null ? "" : r.trim();
    }

    static String lastVideo(Context c) {
        return sp(c).getString(LAST_VIDEO, "");
    }
}
