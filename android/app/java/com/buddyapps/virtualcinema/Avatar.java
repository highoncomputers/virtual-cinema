package com.buddyapps.virtualcinema;

/** One character in the theatre. Purely local state; orientation is degrees around Y. */
class Avatar {
    static final int IDLE = 0, WALK = 1, SIT = 2;

    String name = "Guest";
    int tint = 0;              // 0 = warm, 1 = cool
    float x = 0f, z = 4f;
    float yaw = 0f;            // 0 = facing the screen (-Z)
    float speed = 0f;          // 0..1 walk cycle weight
    int pose = IDLE;
    int seat = -1;             // 0 or 1 when sitting
    String emote = "";
    long emoteStart = 0L;
    long emoteUntil = 0L;
    float walkPhase = 0f;
    float bob = 0f;

    void emote(String e) {
        emote = e;
        emoteStart = System.currentTimeMillis();
        emoteUntil = emoteStart + 2400L;
    }

    String activeEmote() {
        if (emote.isEmpty()) return "";
        if (System.currentTimeMillis() > emoteUntil) {
            emote = "";
            return "";
        }
        return emote;
    }

    float emoteT() {
        if (emote.isEmpty()) return 0f;
        return Math.min(1f, (System.currentTimeMillis() - emoteStart) / 2400f);
    }

    boolean moving() {
        return pose != SIT && speed > 0.02f;
    }

    void sitAt(int seatIndex, float sx, float sz) {
        pose = SIT;
        seat = seatIndex;
        x = sx;
        z = sz;
        yaw = 0f;
        speed = 0f;
    }

    void stand() {
        pose = IDLE;
        seat = -1;
        z += 0.55f;
    }
}
