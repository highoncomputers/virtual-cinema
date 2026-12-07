package com.buddyapps.virtualcinema;

/** Shared, mutable theatre state that the UI thread writes and the GL thread reads. */
class Scene {
    static final int SEATS = 2;
    static final float SEAT_X0 = -2.35f;
    static final float SEAT_X1 = 2.35f;
    static final float SEAT_Z = 1.55f;

    // Screen geometry (metres). 2.39:1 physical screen.
    static final float SCREEN_W = 16.0f;
    static final float SCREEN_H = SCREEN_W / 2.39f;
    static final float SCREEN_Y = 4.1f;
    static final float SCREEN_Z = -13.85f;

    final Avatar me = new Avatar();
    final Avatar other = new Avatar();
    volatile boolean hasOther = false;

    volatile float camYaw = 0f;     // orbit around the player, degrees
    volatile float camPitch = -6f;  // look up/down, degrees
    volatile float camDist = 4.4f;

    volatile String roomCode = "";
    volatile String connection = "offline";
    volatile boolean browserOpen = false;
    volatile boolean cameraOn = false;
    volatile boolean micOn = false;
    volatile float micLevel = 0f;

    // Media
    volatile float mediaAspect = 0f;    // 0 = nothing loaded, idle card instead
    volatile boolean mediaPlaying = false;
    volatile long mediaPositionMs = 0L;
    volatile long mediaDurationMs = 0L;
    volatile String mediaTitle = "";

    volatile String toast = "";
    volatile long toastUntil = 0L;

    void toast(String msg) {
        toast = msg;
        toastUntil = System.currentTimeMillis() + 2600L;
    }

    void setQuality(int q) {
        this.quality = q;
    }

    volatile int quality = 1;

    float seatX(int i) {
        return i == 0 ? SEAT_X0 : SEAT_X1;
    }

    /** Distance from the player to the screen plane, in metres. */
    float distanceToScreen() {
        return Math.abs(me.z - SCREEN_Z);
    }

    boolean nearScreen() {
        return me.z < -6.5f && Math.abs(me.x) < 9.5f;
    }

    int nearestSeat() {
        float best = 1.6f;
        int idx = -1;
        for (int i = 0; i < SEATS; i++) {
            float dx = me.x - seatX(i);
            float dz = me.z - SEAT_Z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < best) {
                best = d;
                idx = i;
            }
        }
        return idx;
    }
}
