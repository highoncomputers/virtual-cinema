package com.buddyapps.virtualcinema;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** The theatre experience: 3D cinema, movement, seats, screen browser and film playback. */
public class CinemaActivity extends Activity implements BrowserOverlay.Host {

    private static final int REQ_VIDEO = 41;

    private Scene scene;
    private GLWorld world;
    private android.opengl.GLSurfaceView glView;
    private FrameLayout root;
    private FrameLayout hud;
    private BrowserOverlay browser;
    private JoystickView joystick;

    private TextView codeChip;
    private TextView statusChip;
    private TextView toastView;
    private TextView fpsView;
    private TextView sitButton;
    private TextView screenPrompt;
    private LinearLayout emoteBar;
    private View actionColumn;

    private float inputX, inputY;
    private boolean running;
    private boolean gesturesEnabled = true;
    private long lastOrbit = 0L;

    private MediaPlayer player;
    private SurfaceTexture videoST;
    private Surface videoSurface;
    private int pendingTexId = -1;
    private volatile int pendingVideoTex = -1;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean browserOpen;

    private final float[] rect = new float[4];

    private Net net;
    private Voice voice;
    private LinearLayout mediaBar;
    private android.widget.SeekBar seekBar;
    private TextView playPauseBtn;
    private TextView chatFeed;
    private float peerX, peerZ, peerYaw;
    private long lastStateAt;
    private long lastSeekTouch;
    private String currentMediaUrl = "";

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            update(1f / 60f);
            if (browserOpen) layoutBrowserOverlay();
            ui.postDelayed(this, 16);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemBars();

        scene = new Scene();
        scene.roomCode = getIntent().getStringExtra(MainActivity.EXTRA_CODE);
        if (scene.roomCode == null) scene.roomCode = "";
        String role = getIntent().getStringExtra(MainActivity.EXTRA_ROLE);
        boolean host = "host".equals(role);
        scene.me.name = getIntent().getStringExtra(MainActivity.EXTRA_NAME);
        if (scene.me.name == null) scene.me.name = Prefs.name(this);
        scene.quality = qualityIndex(Prefs.quality(this));
        scene.me.tint = host ? 0 : 1;
        scene.other.tint = host ? 1 : 0;
        scene.me.x = host ? Scene.SEAT_X0 : Scene.SEAT_X1;
        scene.me.z = 4.6f;
        scene.connection = host ? "waiting" : "connecting";

        root = new FrameLayout(this);
        glView = new android.opengl.GLSurfaceView(this);
        world = new GLWorld(this, scene);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        glView.setEGLContextClientVersion(2);
        glView.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        glView.setRenderer(world);
        glView.setRenderMode(android.opengl.GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        world.setHook(texId -> {
            pendingVideoTex = texId;
        });
        root.addView(glView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hud = new FrameLayout(this);
        root.addView(hud, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildHud();

        browser = new BrowserOverlay(this, this);
        browser.setVisibility(View.GONE);
        root.addView(browser, new FrameLayout.LayoutParams(0, 0));

        setContentView(root);
        installGestures();
        ui.post(loop);

        rebuildIdleCard();
        connect(host);
    }

    private static int qualityIndex(String q) {
        if ("low".equals(q)) return 0;
        if ("high".equals(q)) return 2;
        return 1;
    }

    // ------------------------------------------------------------------- HUD

    private void buildHud() {
        // top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 14), 0);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.gravity = Gravity.TOP;

        codeChip = chip("ROOM " + scene.roomCode, U.AMBER, 0x22E8B563);
        top.addView(codeChip);
        statusChip = chip("WAITING FOR GUEST", U.MUTED, 0x22FFFFFF);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = U.dp(this, 8);
        top.addView(statusChip, sp);

        View flex = new View(this);
        top.addView(flex, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        fpsView = chip("-- fps", 0xFF9C94A8, 0x22000000);
        top.addView(fpsView);

        TextView chatChip = chip("CHAT", U.TEXT, 0x22FFFFFF);
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chp.leftMargin = U.dp(this, 8);
        chatChip.setOnClickListener(v -> openChat());
        top.addView(chatChip, chp);

        TextView leave = chip("LEAVE", 0xFFFFD9D9, 0x33E06C6C);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = U.dp(this, 8);
        leave.setOnClickListener(v -> finish());
        top.addView(leave, lp);

        hud.addView(top, tp);

        // joystick
        joystick = new JoystickView(this);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(
                U.dp(this, 150), U.dp(this, 150));
        jp.gravity = Gravity.BOTTOM | Gravity.LEFT;
        jp.leftMargin = U.dp(this, 18);
        jp.bottomMargin = U.dp(this, 12);
        joystick.setListener(new JoystickView.Listener() {
            @Override
            public void onMove(float x, float y, boolean run) {
                inputX = x;
                inputY = y;
                running = run;
            }

            @Override
            public void onRelease() {
                inputX = 0f;
                inputY = 0f;
                running = false;
            }
        });
        hud.addView(joystick, jp);

        // action column
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.END);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        cp.rightMargin = U.dp(this, 14);
        cp.bottomMargin = U.dp(this, 12);

        sitButton = round("SIT", v -> toggleSit());
        col.addView(sitButton);
        TextView screenBtn = round("SCREEN", v -> interactWithScreen());
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp2.topMargin = U.dp(this, 8);
        col.addView(screenBtn, sp2);
        TextView filmBtn = round("FILM", v -> pickFilm());
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = U.dp(this, 8);
        col.addView(filmBtn, fp);
        TextView emoteBtn = round("EMOTE", v -> toggleEmotes());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = U.dp(this, 8);
        col.addView(emoteBtn, ep);
        TextView micBtn = round("MIC OFF", v -> toggleMic(v));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = U.dp(this, 8);
        col.addView(micBtn, mp);

        actionColumn = col;
        hud.addView(col, cp);

        // emote bar
        emoteBar = new LinearLayout(this);
        emoteBar.setOrientation(LinearLayout.HORIZONTAL);
        emoteBar.setGravity(Gravity.CENTER);
        emoteBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams ebp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        ebp.bottomMargin = U.dp(this, 96);
        String[] emotes = {"WAVE", "NOD", "THUMB", "LAUGH", "CLAP", "HEART"};
        String[] keys = {"wave", "nod", "thumb", "laugh", "clap", "heart"};
        for (int i = 0; i < emotes.length; i++) {
            final String key = keys[i];
            TextView b = round(emotes[i], v -> {
                scene.me.emote(key);
                emoteBar.setVisibility(View.GONE);
            });
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp2.rightMargin = U.dp(this, 6);
            emoteBar.addView(b, lp2);
        }
        hud.addView(emoteBar, ebp);

        // media transport bar (only while a film is loaded)
        mediaBar = new LinearLayout(this);
        mediaBar.setOrientation(LinearLayout.HORIZONTAL);
        mediaBar.setGravity(Gravity.CENTER_VERTICAL);
        mediaBar.setPadding(U.dp(this, 8), U.dp(this, 5), U.dp(this, 8), U.dp(this, 5));
        mediaBar.setBackground(U.round(this, 0xCC12101A, 18));
        mediaBar.setVisibility(View.GONE);

        playPauseBtn = round("PAUSE", v -> togglePlay());
        playPauseBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        mediaBar.addView(playPauseBtn);

        TextView restart = round("RESTART", v -> restartFilm());
        restart.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = U.dp(this, 6);
        mediaBar.addView(restart, rlp);

        seekBar = new android.widget.SeekBar(this);
        seekBar.setMax(1);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(U.dp(this, 150),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = U.dp(this, 8);
        mediaBar.addView(seekBar, slp);

        TextView closeMedia = round("✕", v -> closeFilm());
        closeMedia.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = U.dp(this, 6);
        mediaBar.addView(closeMedia, clp);

        seekBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                if (fromUser) lastSeekTouch = System.currentTimeMillis();
            }

            public void onStartTrackingTouch(android.widget.SeekBar s) {
                lastSeekTouch = System.currentTimeMillis();
            }

            public void onStopTrackingTouch(android.widget.SeekBar s) {
                if (player != null) {
                    int ms = s.getProgress() * 1000;
                    player.seekTo(ms);
                    sendMedia("seek", ms);
                }
            }
        });

        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        mbp.topMargin = U.dp(this, 52);
        hud.addView(mediaBar, mbp);

        // screen prompt
        screenPrompt = new TextView(this);        screenPrompt.setText("INTERACT WITH SCREEN");
        screenPrompt.setTextColor(0xFF16110A);
        screenPrompt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        screenPrompt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        screenPrompt.setGravity(Gravity.CENTER);
        screenPrompt.setPadding(U.dp(this, 18), U.dp(this, 12), U.dp(this, 18), U.dp(this, 12));
        screenPrompt.setBackground(U.round(this, U.AMBER, 22));
        screenPrompt.setVisibility(View.GONE);
        screenPrompt.setOnClickListener(v -> interactWithScreen());
        FrameLayout.LayoutParams spp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        spp.bottomMargin = U.dp(this, 34);
        hud.addView(screenPrompt, spp);

        // toast
        toastView = U.label(this, "", 13, U.TEXT);
        toastView.setGravity(Gravity.CENTER);
        toastView.setPadding(U.dp(this, 14), U.dp(this, 9), U.dp(this, 14), U.dp(this, 9));
        toastView.setBackground(U.round(this, 0xCC181425, 18));
        toastView.setVisibility(View.GONE);
        FrameLayout.LayoutParams ttp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        ttp.topMargin = U.dp(this, 100);
        hud.addView(toastView, ttp);
    }

    private TextView chip(String text, int color, int bg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        t.setLetterSpacing(0.12f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        t.setPadding(U.dp(this, 10), U.dp(this, 6), U.dp(this, 10), U.dp(this, 6));
        t.setBackground(U.round(this, bg, 14));
        return t;
    }

    private TextView round(String text, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(U.TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setLetterSpacing(0.08f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(U.dp(this, 16), U.dp(this, 11), U.dp(this, 16), U.dp(this, 11));
        t.setBackground(U.roundStroke(this, 0xCC12101A, 0x44FFFFFF, 14, 1));
        t.setOnClickListener(l);
        return t;
    }

    // -------------------------------------------------------------- game loop

    private void update(float dt) {
        Avatar me = scene.me;
        if (!browserOpen && me.pose != Avatar.SIT) {
            float mag = (float) Math.sqrt(inputX * inputX + inputY * inputY);
            if (mag > 0.06f) {
                float yaw = (float) Math.toRadians(scene.camYaw);
                float fx = (float) -Math.sin(yaw), fz = (float) -Math.cos(yaw);
                float rx = (float) Math.cos(yaw), rz = (float) -Math.sin(yaw);
                float dx = rx * inputX + fx * inputY;
                float dz = rz * inputX + fz * inputY;
                float len = (float) Math.sqrt(dx * dx + dz * dz);
                if (len > 0.001f) {
                    dx /= len;
                    dz /= len;
                    float speed = running ? 3.4f : 1.85f;
                    float step = speed * dt * Math.min(1f, mag);
                    me.x += dx * step;
                    me.z += dz * step;
                    float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, -dz));
                    me.yaw = lerpAngle(me.yaw, targetYaw, 1f - (float) Math.pow(0.001, dt * 6));
                    me.speed = Math.min(1f, mag + 0.15f);
                    if (System.currentTimeMillis() - lastOrbit > 1400) {
                        scene.camYaw = lerpAngle(scene.camYaw, me.yaw, 0.10f * (dt * 60f));
                    }
                }
            } else {
                me.speed = Math.max(0f, me.speed - dt * 4f);
            }
            collide();
            me.x = clamp(me.x, -8.4f, 8.4f);
            me.z = clamp(me.z, -12.9f, 9.3f);
        }

        // HUD bits
        sitButton.setText(me.pose == Avatar.SIT ? "STAND" : "SIT");
        boolean near = scene.nearScreen() && !browserOpen;
        screenPrompt.setVisibility(near ? View.VISIBLE : View.GONE);
        if (scene.quality >= 0 && world != null) {
            fpsView.setText(String.format(Locale.US, "%d fps", Math.round(world.fps())));
        }
        if (scene.toastUntil > System.currentTimeMillis()) {
            toastView.setText(scene.toast);
            toastView.setVisibility(View.VISIBLE);
        } else {
            toastView.setVisibility(View.GONE);
        }
        statusChip.setText(connectionLabel());

        if (scene.hasOther) {
            scene.other.x += (peerX - scene.other.x) * 0.22f;
            scene.other.z += (peerZ - scene.other.z) * 0.22f;
            scene.other.yaw = lerpAngle(scene.other.yaw, peerYaw, 0.22f);
            scene.other.speed = scene.other.speed > 0.05f ? scene.other.speed : 0f;
        }

        long now = System.currentTimeMillis();
        if (net != null && now - lastStateAt > 80) {
            lastStateAt = now;
            net.sendState(scene.me);
        }
        if (player != null) {
            mediaBar.setVisibility(View.VISIBLE);
            try {
                if (now - lastSeekTouch > 900) {
                    int dur = player.getDuration();
                    if (dur > 0) {
                        seekBar.setMax(Math.max(1, dur / 1000));
                        seekBar.setProgress(player.getCurrentPosition() / 1000);
                    }
                }
                playPauseBtn.setText(player.isPlaying() ? "PAUSE" : "PLAY");
            } catch (Exception ignored) {
            }
        } else {
            mediaBar.setVisibility(View.GONE);
        }
    }

    private String connectionLabel() {
        String c = scene.connection;
        switch (c) {
            case "waiting":
                return "WAITING FOR GUEST";
            case "connecting":
                return "CONNECTING…";
            case "connected":
                return "CONNECTED · DIRECT";
            case "relay":
                return "CONNECTED · RELAY";
            case "online":
                return "ONLINE";
            case "reconnecting":
                return "RECONNECTING…";
            case "full":
                return "ROOM FULL";
            default:
                return "SOLO · OFFLINE";
        }
    }

    private void collide() {
        Avatar me = scene.me;
        for (int i = 0; i < Scene.SEATS; i++) {
            float sx = scene.seatX(i), sz = Scene.SEAT_Z;
            float dx = me.x - sx, dz = me.z - sz;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            float min = 0.85f;
            if (d < min && d > 0.0001f) {
                me.x = sx + dx / d * min;
                me.z = sz + dz / d * min;
            }
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float lerpAngle(float a, float b, float t) {
        float d = ((b - a + 540f) % 360f) - 180f;
        return a + d * Math.max(0f, Math.min(1f, t));
    }

    // ----------------------------------------------------------------- touch

    private void installGestures() {
        final float[] last = new float[2];
        final boolean[] dragging = new boolean[1];
        glView.setOnTouchListener((v, e) -> {
            if (browserOpen || !gesturesEnabled) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    last[0] = e.getX();
                    last[1] = e.getY();
                    dragging[0] = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging[0]) {
                        float dx = e.getX() - last[0];
                        float dy = e.getY() - last[1];
                        scene.camYaw -= dx * 0.16f;
                        scene.camPitch = clamp(scene.camPitch - dy * 0.10f, -28f, 22f);
                        last[0] = e.getX();
                        last[1] = e.getY();
                        lastOrbit = System.currentTimeMillis();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging[0] = false;
                    return true;
            }
            return false;
        });
    }

    // ------------------------------------------------------------- interaction

    private void toggleSit() {
        Avatar me = scene.me;
        if (me.pose == Avatar.SIT) {
            me.stand();
            if (scene.quality >= 0) scene.toast("Standing");
            return;
        }
        int seat = scene.nearestSeat();
        if (seat < 0) {
            scene.toast("Walk to a seat first");
            return;
        }
        me.sitAt(seat, scene.seatX(seat), Scene.SEAT_Z - 0.05f);
        scene.camYaw = 0f;
        scene.camPitch = -4f;
        scene.toast("Seated");
    }

    private void interactWithScreen() {
        if (!scene.nearScreen()) {
            scene.toast("Walk closer to the big screen");
            return;
        }
        openBrowser();
    }

    private void toggleEmotes() {
        emoteBar.setVisibility(emoteBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private void toggleMic(View v) {
        TextView t = (TextView) v;
        if (!scene.micOn) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 31);
                return;
            }
            if (voice == null) {
                scene.toast("Voice is not available in this room yet");
                return;
            }
            boolean ok = voice.start(Prefs.sp(this).getBoolean(Prefs.ECHO_CANCEL, true),
                    Prefs.sp(this).getBoolean(Prefs.NOISE_SUPPRESS, true));
            scene.micOn = ok;
            if (ok) {
                voice.setMuted(false);
                voice.setGain(Prefs.micGain(this));
                voice.setVolume(Prefs.masterVolume(this));
                scene.toast("Microphone live — you can be heard");
            } else {
                scene.toast("Microphone could not start");
            }
        } else {
            if (voice != null) voice.stop();
            scene.micOn = false;
            scene.toast("Microphone muted");
        }
        t.setText(scene.micOn ? "MIC ON" : "MIC OFF");
        t.setTextColor(scene.micOn ? U.OK : U.TEXT);
    }

    private void openBrowser() {
        browserOpen = true;
        scene.browserOpen = true;
        browser.open();
        browser.setFullscreen(false);
        hud.setVisibility(View.GONE);
        layoutBrowserOverlay();
    }

    @Override
    public void onBrowserClosed() {
        browserOpen = false;
        scene.browserOpen = false;
        hud.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) browser.getLayoutParams();
        lp.width = 0;
        lp.height = 0;
        browser.setLayoutParams(lp);
    }

    @Override
    public void onFullscreenChanged(boolean fullscreen) {
        // toolbar hides internally; keep the overlay aligned to the screen
        layoutBrowserOverlay();
    }

    private void layoutBrowserOverlay() {
        if (browser == null) return;
        float[] r = world.screenRectPx();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) browser.getLayoutParams();
        if (r == null || r[2] <= r[0] || r[3] <= r[1]) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.leftMargin = 0;
            lp.topMargin = 0;
        } else {
            int inset = U.dp(this, 2);
            lp.leftMargin = Math.round(r[0]) + inset;
            lp.topMargin = Math.round(r[1]) + inset;
            lp.width = Math.max(U.dp(this, 120), Math.round(r[2] - r[0]) - inset * 2);
            lp.height = Math.max(U.dp(this, 90), Math.round(r[3] - r[1]) - inset * 2);
        }
        browser.setLayoutParams(lp);
    }

    // ------------------------------------------------------------------ media

    private void pickFilm() {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 20), U.dp(this, 20), U.dp(this, 20), U.dp(this, 16));
        box.setBackground(U.roundStroke(this, U.PANEL, 0x33FFFFFF, 20, 1));
        box.addView(U.title(this, "NOW SHOWING", 18));
        TextView h = U.label(this, "Pick a film for the big screen. Both seats see the same "
                + "frame, and play/pause/seek stay in sync.", 12, U.MUTED);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = U.dp(this, 8);
        box.addView(h, hp);

        TextView file = U.button(this, "FROM THIS DEVICE", true);
        file.setOnClickListener(v -> {
            d.dismiss();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(i, REQ_VIDEO);
            } catch (Exception e) {
                scene.toast("No file picker available");
            }
        });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = U.dp(this, 14);
        box.addView(file, fp);

        TextView demo = U.button(this, "DEMO FILM (Big Buck Bunny, CC-BY)", false);
        demo.setOnClickListener(v -> {
            d.dismiss();
            playUrl(DEMO_URL, 0, false, "Big Buck Bunny (CC-BY, Blender Foundation)");
        });
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.topMargin = U.dp(this, 10);
        box.addView(demo, dp);

        TextView cancel = U.button(this, "CANCEL", false);
        cancel.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = U.dp(this, 10);
        box.addView(cancel, cp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setLayout(U.dp(this, 360), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    static final String DEMO_URL =
            "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4";

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VIDEO && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            playLocal(u);
        }
    }

    private void ensureScreen() {
        if (videoST == null && pendingVideoTex >= 0) {
            videoST = new SurfaceTexture(pendingVideoTex);
            videoSurface = new Surface(videoST);
            world.setVideoSurfaceTexture(videoST);
        }
    }

    private void playLocal(Uri uri) {
        if (pendingVideoTex < 0) {
            scene.toast("Screen not ready yet, try again");
            return;
        }
        ensureScreen();
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setSurface(videoSurface);
            player.setDataSource(this, uri);
            String title = uri.getLastPathSegment() == null ? "film" : uri.getLastPathSegment();
            currentMediaUrl = "";
            prepare(title, 0, false);
        } catch (Exception e) {
            scene.toast("Could not open that film: " + e.getClass().getSimpleName());
        }
    }

    private void playUrl(String url, long startMs, boolean remote, String title) {
        if (pendingVideoTex < 0) {
            scene.toast("Screen not ready yet, try again");
            return;
        }
        ensureScreen();
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setSurface(videoSurface);
            player.setDataSource(url);
            currentMediaUrl = url;
            prepare(title, startMs, remote);
        } catch (Exception e) {
            scene.toast("Could not open that stream: " + e.getClass().getSimpleName());
        }
    }

    private void prepare(String title, long startMs, boolean remote) {
        final long start = Math.max(0, startMs);
        player.setOnPreparedListener(mp -> {
            int w = mp.getVideoWidth();
            int h = mp.getVideoHeight();
            if (w > 0 && h > 0) scene.mediaAspect = (float) w / h;
            scene.mediaDurationMs = mp.getDuration();
            scene.mediaTitle = title;
            mp.setVolume(1f, 1f);
            if (start > 0) mp.seekTo((int) start);
            mp.start();
            scene.mediaPlaying = true;
            scene.toast(remote ? "Guest started a film" : "Now showing on the big screen");
            rebuildIdleCard();
        });
        player.setOnErrorListener((mp, what, extra) -> {
            scene.toast("This film could not be played (" + what + ")");
            return true;
        });
        player.setOnCompletionListener(mp -> {
            scene.mediaPlaying = false;
            if (playPauseBtn != null) playPauseBtn.setText("PLAY");
        });
        player.prepareAsync();
    }

    private void togglePlay() {
        if (player == null) return;
        try {
            if (player.isPlaying()) {
                player.pause();
                sendMedia("pause", player.getCurrentPosition());
            } else {
                player.start();
                sendMedia("play", player.getCurrentPosition());
            }
        } catch (Exception ignored) {
        }
    }

    private void restartFilm() {
        if (player == null) return;
        try {
            player.seekTo(0);
            player.start();
            sendMedia("seek", 0);
        } catch (Exception ignored) {
        }
    }

    private void closeFilm() {
        releasePlayer();
        scene.mediaAspect = 0f;
        scene.mediaDurationMs = 0;
        scene.mediaTitle = "";
        currentMediaUrl = "";
        rebuildIdleCard();
        sendMedia("stop", 0);
    }

    private void sendMedia(String cmd, long pos) {
        if (net == null) return;
        net.sendMedia(cmd, pos, scene.mediaAspect,
                currentMediaUrl.isEmpty() ? null : currentMediaUrl, scene.mediaTitle);
    }

    private void applyRemoteMedia(org.json.JSONObject m) {
        String cmd = m.optString("cmd", "");
        long pos = m.optLong("pos", 0);
        String url = m.optString("url", "");
        String title = m.optString("title", "film");
        float aspect = (float) m.optDouble("aspect", 0);
        switch (cmd) {
            case "load":
                if (!url.isEmpty()) {
                    playUrl(url, pos, true, title);
                } else {
                    scene.toast("Guest loaded a film from their own device");
                }
                break;
            case "play":
                if (player != null) {
                    try {
                        player.seekTo((int) pos);
                        player.start();
                    } catch (Exception ignored) {
                    }
                }
                break;
            case "pause":
                if (player != null) {
                    try {
                        player.pause();
                    } catch (Exception ignored) {
                    }
                }
                break;
            case "seek":
                if (player != null) {
                    try {
                        player.seekTo((int) pos);
                    } catch (Exception ignored) {
                    }
                }
                break;
            case "stop":
                releasePlayer();
                scene.mediaAspect = 0f;
                scene.mediaDurationMs = 0;
                rebuildIdleCard();
                break;
            default:
                break;
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
        scene.mediaPlaying = false;
    }

    // ---------------------------------------------------------------- network

    private void connect(boolean host) {
        net = new Net(new Net.Listener() {
            @Override
            public void onStatus(String status, String detail) {
                scene.connection = status;
                if (detail != null && !detail.isEmpty()) scene.toast(detail);
                if ("connected".equals(status) || "relay".equals(status)) rebuildIdleCard();
            }

            @Override
            public void onPeerState(org.json.JSONObject s) {
                scene.hasOther = true;
                scene.other.name = s.optString("name", scene.other.name);
                float x = (float) s.optDouble("x", 0);
                float z = (float) s.optDouble("z", 0);
                float yaw = (float) s.optDouble("yaw", 0);
                int pose = s.optInt("pose", 0);
                int seat = s.optInt("seat", -1);
                String emote = s.optString("emote", "");
                float dx = x - scene.other.x, dz = z - scene.other.z;
                scene.other.speed = Math.min(1f, (float) Math.sqrt(dx * dx + dz * dz) * 14f);
                peerX = x;
                peerZ = z;
                peerYaw = yaw;
                scene.other.pose = pose;
                scene.other.seat = seat;
                if (!emote.isEmpty() && !emote.equals(scene.other.emote)) scene.other.emote(emote);
            }

            @Override
            public void onPeerJoined(String name) {
                scene.hasOther = true;
                if (name != null && !name.isEmpty()) scene.other.name = name;
                rebuildIdleCard();
                scene.toast(name + " joined the theatre");
            }

            @Override
            public void onPeerLeft() {
                scene.hasOther = false;
                scene.toast("Your guest left the theatre");
                rebuildIdleCard();
            }

            @Override
            public void onChat(String text) {
                scene.toast(scene.other.name + ": " + text);
                if (chatFeed != null) chatFeed.setText(text);
            }

            @Override
            public void onMedia(org.json.JSONObject m) {
                applyRemoteMedia(m);
            }

            @Override
            public void onVoice(byte[] pcm, int len) {
                if (voice != null) voice.play(pcm, len);
            }

            @Override
            public void onInvite(String code, String address) {
                showInvite(code, address);
            }
        });
        net.setName(scene.me.name);

        String relay = Prefs.relay(this);
        if (!relay.isEmpty()) {
            net.joinRelay(relay, scene.roomCode);
        } else if (host) {
            net.host(scene.roomCode);
        } else if (Rooms.isDirectAddress(scene.roomCode)) {
            net.joinDirect(Rooms.hostOf(scene.roomCode), Rooms.portOf(scene.roomCode));
        } else {
            scene.connection = "solo";
            scene.toast("To join by code, set a theatre server in Settings. "
                    + "On the same Wi-Fi, enter host:port instead.");
        }

        voice = new Voice(net, new Voice.Listener() {
            @Override
            public void onLevel(float rms) {
                scene.micLevel = rms;
            }

            @Override
            public void onError(String msg) {
                scene.toast(msg);
            }
        });
        voice.setGain(Prefs.micGain(this));
        voice.setVolume(Prefs.masterVolume(this));
    }

    private void showInvite(String code, String address) {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 22), U.dp(this, 22), U.dp(this, 22), U.dp(this, 18));
        box.setBackground(U.roundStroke(this, U.PANEL, 0x33FFFFFF, 20, 1));
        box.addView(U.title(this, "YOUR INVITATION", 18));

        TextView codeView = U.title(this, code, 40);
        codeView.setLetterSpacing(0.3f);
        codeView.setGravity(Gravity.CENTER);
        codeView.setTextColor(U.AMBER);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = U.dp(this, 12);
        box.addView(codeView, cp);

        TextView addr = U.label(this, "Same Wi-Fi: " + address, 13, U.MUTED);
        addr.setGravity(Gravity.CENTER);
        box.addView(addr);

        String relay = Prefs.relay(this);
        TextView how = U.label(this, relay.isEmpty()
                ? "On the same Wi-Fi, your guest taps JOIN and enters the address above.\n"
                + "To join from anywhere, add a theatre server in Settings (see docs/HOSTING.md)."
                : "Your guest taps JOIN and enters the code above. You are both going through "
                + relay + ".", 12, U.MUTED);
        how.setLineSpacing(U.dp(this, 3), 1f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = U.dp(this, 12);
        box.addView(how, hp);

        TextView copy = U.button(this, "COPY CODE", true);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("invitation", code));
            scene.toast("Invitation code copied");
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.topMargin = U.dp(this, 14);
        box.addView(copy, op);

        TextView ok = U.button(this, "BACK TO THE THEATRE", false);
        ok.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        okp.topMargin = U.dp(this, 10);
        box.addView(ok, okp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setLayout(U.dp(this, 360), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private void openChat() {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 20), U.dp(this, 18), U.dp(this, 20), U.dp(this, 16));
        box.setBackground(U.roundStroke(this, U.PANEL, 0x33FFFFFF, 20, 1));
        box.addView(U.title(this, "WHISPER", 18));

        final android.widget.EditText in = new android.widget.EditText(this);
        in.setHint("Say something to your guest");
        in.setTextColor(U.TEXT);
        in.setHintTextColor(0xFF6B6580);
        in.setSingleLine(false);
        in.setBackground(U.roundStroke(this, 0xFF0E0C14, 0x33FFFFFF, 12, 1));
        in.setPadding(U.dp(this, 12), U.dp(this, 10), U.dp(this, 12), U.dp(this, 10));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = U.dp(this, 12);
        box.addView(in, ip);

        TextView send = U.button(this, "SEND", true);
        send.setOnClickListener(v -> {
            String t = in.getText().toString().trim();
            if (!t.isEmpty()) {
                net.sendChat(t);
                scene.toast("You: " + t);
                d.dismiss();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = U.dp(this, 12);
        box.addView(send, sp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setLayout(U.dp(this, 340), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
        in.requestFocus();
    }

    // ------------------------------------------------------------------ misc

    private void rebuildIdleCard() {
        String title = scene.roomCode.isEmpty() ? "No room" : scene.roomCode;
        String sub = scene.connection.equals("online") || scene.connection.equals("connected")
                ? "Both seats taken — press FILM or SCREEN"
                : "Waiting for your guest…";
        Bitmap b = GLWorld.makeIdleCard(1600, 670, scene.roomCode, title, sub);
        world.setIdleCard(b);
    }

    private void hideSystemBars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(android.view.WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        glView.onResume();
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        glView.onPause();
        if (player != null && player.isPlaying()) player.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacks(loop);
        releasePlayer();
        if (voice != null) voice.stop();
        if (net != null) net.bye();
        if (browser != null) browser.destroy();
        if (videoSurface != null) videoSurface.release();
        if (videoST != null) videoST.release();
    }

    @Override
    public void onBackPressed() {
        if (browserOpen) {
            browser.close();
            return;
        }
        if (scene.me.pose == Avatar.SIT) {
            scene.me.stand();
            return;
        }
        super.onBackPressed();
    }
}
