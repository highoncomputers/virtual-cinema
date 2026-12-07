package com.buddyapps.virtualcinema;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.SystemClock;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * The 3D theatre: room, giant screen, two seats, two characters.
 * Plain OpenGL ES 2.0, geometry generated in code (no external models needed).
 */
class GLWorld implements GLSurfaceView.Renderer {

    interface Hook {
        void onVideoTexture(int texId);
    }

    private static final int CUBE_STRIDE = 8;

    private final Context ctx;
    final Scene scene;
    private Hook hook;

    private int width = 1, height = 1;
    private final float[] proj = new float[16];
    private final float[] view = new float[16];
    private final float[] vp = new float[16];

    private int pLit, pTex, pExt;
    private int litMVP, litModel, litColor, litLight, litLightColor, litAmbient, litCam, litEmissive;
    private int texMVP, texTexM, texSampler, texTint;
    private int extMVP, extTexM, extSampler, extTint;

    private FloatBuffer cubeVerts, quadVerts;
    private ShortBuffer cubeIdx, quadIdx;
    private int videoTexId = 0;
    private volatile SurfaceTexture videoSurfaceTexture;
    private volatile boolean videoFrameAvailable = false;
    private final float[] videoTexMatrix = new float[16];
    private volatile boolean hasVideoFrame = false;

    private volatile Bitmap idleCard;
    private boolean idleCardDirty = true;
    private int idleTexId = 0;

    // reused matrices
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] root = new float[16];
    private final float[] part = new float[16];
    private final float[] tmp = new float[16];

    private long lastFrameNs = 0L;
    private volatile float fps = 0f;
    private float time = 0f;

    GLWorld(Context c, Scene s) {
        this.ctx = c.getApplicationContext();
        this.scene = s;
    }

    void setHook(Hook h) {
        this.hook = h;
    }

    void setVideoSurfaceTexture(SurfaceTexture st) {
        this.videoSurfaceTexture = st;
        this.hasVideoFrame = false;
    }

    void setIdleCard(Bitmap b) {
        this.idleCard = b;
        this.idleCardDirty = true;
    }

    float fps() {
        return fps;
    }

    // ---------------------------------------------------------------- GL setup

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        GLES20.glClearColor(0.015f, 0.013f, 0.02f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glCullFace(GLES20.GL_BACK);

        pLit = buildProgram(LIT_VS, LIT_FS);
        litMVP = GLES20.glGetUniformLocation(pLit, "uMVP");
        litModel = GLES20.glGetUniformLocation(pLit, "uModel");
        litColor = GLES20.glGetUniformLocation(pLit, "uColor");
        litLight = GLES20.glGetUniformLocation(pLit, "uLightPos");
        litLightColor = GLES20.glGetUniformLocation(pLit, "uLightColor");
        litAmbient = GLES20.glGetUniformLocation(pLit, "uAmbient");
        litCam = GLES20.glGetUniformLocation(pLit, "uCamPos");
        litEmissive = GLES20.glGetUniformLocation(pLit, "uEmissive");

        pTex = buildProgram(TEX_VS, TEX_FS);
        texMVP = GLES20.glGetUniformLocation(pTex, "uMVP");
        texTexM = GLES20.glGetUniformLocation(pTex, "uTexM");
        texSampler = GLES20.glGetUniformLocation(pTex, "uTex");
        texTint = GLES20.glGetUniformLocation(pTex, "uTint");

        pExt = buildProgram(EXT_VS, EXT_FS);
        extMVP = GLES20.glGetUniformLocation(pExt, "uMVP");
        extTexM = GLES20.glGetUniformLocation(pExt, "uTexM");
        extSampler = GLES20.glGetUniformLocation(pExt, "uTex");
        extTint = GLES20.glGetUniformLocation(pExt, "uTint");

        cubeVerts = buildCube();
        cubeIdx = buildCubeIndices();
        quadVerts = buildQuad();
        quadIdx = buildQuadIndices();

        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        videoTexId = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoTexId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        if (hook != null) hook.onVideoTexture(videoTexId);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);
        float aspect = (float) width / height;
        Matrix.perspectiveM(proj, 0, 62f, aspect, 0.08f, 80f);
    }

    // ------------------------------------------------------------------ frame

    @Override
    public void onDrawFrame(GL10 unused) {
        long now = SystemClock.elapsedRealtimeNanos();
        if (lastFrameNs != 0) {
            float dt = (now - lastFrameNs) / 1e9f;
            if (dt > 0.0001f) fps = 0.9f * fps + 0.1f * (1f / dt);
        }
        lastFrameNs = now;
        time += 1f / 60f;

        SurfaceTexture st = videoSurfaceTexture;
        if (st != null) {
            try {
                st.updateTexImage();
                st.getTransformMatrix(videoTexMatrix);
                hasVideoFrame = true;
            } catch (Exception ignored) {
            }
        }

        GLES20.glUseProgram(pLit);
        updateCamera();

        if (scene.browserOpen) computeScreenRect();

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUniform3f(litLight, 0f, Scene.SCREEN_Y, Scene.SCREEN_Z + 0.4f);
        GLES20.glUniform3f(litLightColor, 0.95f, 0.86f, 0.72f);
        float amb = scene.quality == 0 ? 0.10f : scene.quality == 1 ? 0.085f : 0.075f;
        GLES20.glUniform3f(litAmbient, amb, amb * 0.98f, amb * 1.12f);

        drawRoom();
        drawScreen();
        drawSeats();
        drawAvatar(scene.me, scene.quality, false);
        if (scene.hasOther) drawAvatar(scene.other, scene.quality, true);
        drawGlow();
    }

    private void updateCamera() {
        if (scene.browserOpen) {
            // Parked right in front of the screen so the browser overlay lines up exactly.
            Matrix.setLookAtM(view, 0, 0f, 3.35f, -5.35f,
                    0f, Scene.SCREEN_Y, Scene.SCREEN_Z, 0f, 1f, 0f);
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
            GLES20.glUniform3f(litCam, 0f, 3.35f, -5.35f);
            return;
        }
        Avatar me = scene.me;
        float yaw = (float) Math.toRadians(scene.camYaw);
        float pitch = (float) Math.toRadians(scene.camPitch);
        float dist = scene.camDist;
        float headY = me.pose == Avatar.SIT ? 1.25f : 1.55f;
        float fx = (float) (-Math.sin(yaw) * Math.cos(pitch));
        float fy = (float) (Math.sin(pitch));
        float fz = (float) (-Math.cos(yaw) * Math.cos(pitch));
        float ex = me.x - fx * dist;
        float ey = headY + 0.35f - fy * dist;
        float ez = me.z - fz * dist;
        Matrix.setLookAtM(view, 0, ex, ey, ez,
                me.x, headY, me.z,
                0f, 1f, 0f);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        GLES20.glUniform3f(litCam, ex, ey, ez);
    }

    private volatile float[] screenRect = null;
    private final float[] pin = new float[4];
    private final float[] pout = new float[4];

    /** Projects the cinema screen to window pixels, so the browser overlay can sit exactly on it. */
    private void computeScreenRect() {
        float hw = Scene.SCREEN_W * 0.5f;
        float hh = Scene.SCREEN_H * 0.5f;
        float[] xs = {-hw, hw, hw, -hw};
        float[] ys = {-hh, -hh, hh, hh};
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            pin[0] = xs[i];
            pin[1] = Scene.SCREEN_Y + ys[i];
            pin[2] = Scene.SCREEN_Z;
            pin[3] = 1f;
            Matrix.multiplyMV(pout, 0, vp, 0, pin, 0);
            if (pout[3] <= 0.0001f) return;
            float nx = pout[0] / pout[3];
            float ny = pout[1] / pout[3];
            float px = (nx * 0.5f + 0.5f) * width;
            float py = (1f - (ny * 0.5f + 0.5f)) * height;
            minX = Math.min(minX, px);
            maxX = Math.max(maxX, px);
            minY = Math.min(minY, py);
            maxY = Math.max(maxY, py);
        }
        screenRect = new float[]{minX, minY, maxX, maxY};
    }

    float[] screenRectPx() {
        return screenRect;
    }

    // ------------------------------------------------------------------- room

    private void drawRoom() {
        // floor
        box(0f, -0.1f, -2f, 18.4f, 0.2f, 24.4f, 0xFF2A1B20);
        // ceiling
        box(0f, 8.05f, -2f, 18.4f, 0.2f, 24.4f, 0xFF0C0A11);
        // side walls
        box(-9.1f, 4f, -2f, 0.25f, 8f, 24.4f, 0xFF191420);
        box(9.1f, 4f, -2f, 0.25f, 8f, 24.4f, 0xFF191420);
        // front wall (behind screen)
        box(0f, 4f, -14.1f, 18.4f, 8.2f, 0.25f, 0xFF120F18);
        // back wall
        box(0f, 4f, 10.1f, 18.4f, 8.2f, 0.25f, 0xFF141019);

        // acoustic panels on the side walls
        for (int i = 0; i < 5; i++) {
            float z = -10f + i * 4f;
            box(-8.9f, 4.0f, z, 0.12f, 4.6f, 2.2f, 0xFF1E1826);
            box(8.9f, 4.0f, z, 0.12f, 4.6f, 2.2f, 0xFF1E1826);
        }

        // curtains framing the screen
        box(-8.15f, 4.2f, -13.5f, 1.5f, 7.6f, 0.5f, 0xFF3A1219);
        box(8.15f, 4.2f, -13.5f, 1.5f, 7.6f, 0.5f, 0xFF3A1219);

        // aisle floor lights
        for (int i = 0; i < 9; i++) {
            float z = 8.5f - i * 2.4f;
            emissive(-3.9f, 0.03f, z, 0.18f, 0.04f, 0.7f, 0xFFE8B563);
            emissive(3.9f, 0.03f, z, 0.18f, 0.04f, 0.7f, 0xFFE8B563);
        }

        // wall sconces
        for (int i = 0; i < 3; i++) {
            float z = -6f + i * 6f;
            emissive(-8.85f, 3.2f, z, 0.1f, 0.28f, 0.28f, 0xFFF0C070);
            emissive(8.85f, 3.2f, z, 0.1f, 0.28f, 0.28f, 0xFFF0C070);
        }

        // ceiling spots
        for (int i = 0; i < 4; i++) {
            float z = 6f - i * 5f;
            emissive(-4f, 7.95f, z, 0.5f, 0.05f, 0.5f, 0xFF6C5A7A);
            emissive(4f, 7.95f, z, 0.5f, 0.05f, 0.5f, 0xFF6C5A7A);
        }

        // low stage lip in front of the screen
        box(0f, 0.15f, -13.1f, 17.6f, 0.32f, 1.1f, 0xFF1B1622);
    }

    private void drawScreen() {
        // black frame around the screen
        box(0f, Scene.SCREEN_Y, Scene.SCREEN_Z - 0.03f,
                Scene.SCREEN_W + 0.5f, Scene.SCREEN_H + 0.5f, 0.12f, 0xFF08060A);
        // screen backdrop (always black, so letterboxing looks intentional)
        drawScreenQuad(Scene.SCREEN_W, Scene.SCREEN_H, 0f);

        float aspect = scene.mediaAspect;
        if (aspect > 0.05f && hasVideoFrame) {
            float sw = Scene.SCREEN_W, sh = sw / aspect;
            if (sh > Scene.SCREEN_H) {
                sh = Scene.SCREEN_H;
                sw = sh * aspect;
            }
            drawScreenQuad(sw, sh, 0.01f);
        } else if (idleTexId != 0) {
            drawScreenQuad(Scene.SCREEN_W, Scene.SCREEN_H, 0.01f);
        }
    }

    private void drawScreenQuad(float w, float h, float zOff) {
        boolean video = scene.mediaAspect > 0.05f && hasVideoFrame;
        int prog = video ? pExt : pTex;
        GLES20.glUseProgram(prog);
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, 0f, Scene.SCREEN_Y, Scene.SCREEN_Z + zOff);
        Matrix.scaleM(model, 0, w, h, 1f);
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
        GLES20.glUniformMatrix4fv(video ? extMVP : texMVP, 1, false, mvp, 0);
        if (video) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoTexId);
            GLES20.glUniform1i(extSampler, 0);
            GLES20.glUniformMatrix4fv(extTexM, 1, false, videoTexMatrix, 0);
            GLES20.glUniform4f(extTint, 1f, 1f, 1f, 1f);
        } else {
            if (idleCardDirty && idleCard != null) uploadIdleCard();
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, idleTexId);
            GLES20.glUniform1i(texSampler, 0);
            Matrix.setIdentityM(tmp, 0);
            GLES20.glUniformMatrix4fv(texTexM, 1, false, tmp, 0);
            GLES20.glUniform4f(texTint, 1f, 1f, 1f, 1f);
        }
        bindQuad();
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, 6, GLES20.GL_UNSIGNED_SHORT, quadIdx);
        GLES20.glUseProgram(pLit);
    }

    private void uploadIdleCard() {
        Bitmap b = idleCard;
        if (b == null) return;
        if (idleTexId == 0) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            idleTexId = t[0];
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, idleTexId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        idleCardDirty = false;
    }

    /** Builds the idle "welcome" card shown on the screen before a film starts. */
    static Bitmap makeIdleCard(int w, int h, String roomCode, String title, String subtitle) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xFF141021, 0xFF0B0912, 0xFF1B1320}, null, null));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // faint screen glare
        p.setColor(0x14E8B563);
        c.drawCircle(w * 0.5f, h * 0.1f, w * 0.55f, p);

        p.setColor(0xFFE8B563);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextSize(h * 0.085f);
        p.setLetterSpacing(0.3f);
        c.drawText("VIRTUAL CINEMA", w * 0.5f, h * 0.40f, p);

        p.setColor(0xFFF4F0E8);
        p.setTextSize(h * 0.20f);
        p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        c.drawText(title, w * 0.5f, h * 0.60f, p);

        p.setColor(0xFF9C94A8);
        p.setTextSize(h * 0.058f);
        c.drawText(subtitle, w * 0.5f, h * 0.72f, p);

        if (roomCode != null && !roomCode.isEmpty()) {
            p.setColor(0x66E8B563);
            p.setTextSize(h * 0.045f);
            c.drawText("ROOM  " + roomCode, w * 0.5f, h * 0.86f, p);
        }
        return b;
    }

    // ------------------------------------------------------------------ seats

    private void drawSeats() {
        for (int i = 0; i < Scene.SEATS; i++) {
            float x = scene.seatX(i);
            // base
            box(x, 0.28f, Scene.SEAT_Z, 1.15f, 0.55f, 1.05f, 0xFF241A1E);
            // cushion
            box(x, 0.62f, Scene.SEAT_Z, 1.05f, 0.18f, 0.95f, 0xFF5A2028);
            // back rest
            box(x, 1.05f, Scene.SEAT_Z + 0.47f, 1.1f, 1.0f, 0.22f, 0xFF5A2028);
            // head rest
            box(x, 1.62f, Scene.SEAT_Z + 0.44f, 0.95f, 0.28f, 0.26f, 0xFF6A2730);
            // arm rests
            box(x - 0.62f, 0.78f, Scene.SEAT_Z, 0.16f, 0.14f, 1.0f, 0xFF2E2026);
            box(x + 0.62f, 0.78f, Scene.SEAT_Z, 0.16f, 0.14f, 1.0f, 0xFF2E2026);
            // legs
            box(x - 0.45f, 0.06f, Scene.SEAT_Z - 0.2f, 0.12f, 0.12f, 0.7f, 0xFF16121A);
            box(x + 0.45f, 0.06f, Scene.SEAT_Z - 0.2f, 0.12f, 0.12f, 0.7f, 0xFF16121A);
        }
    }

    // ---------------------------------------------------------------- avatars

    private void drawAvatar(Avatar av, int quality, boolean isOther) {
        int skin = isOther ? 0xFFC98E6A : 0xFFD9A17C;
        if (av.tint == 1) skin = 0xFF8D5B3F;
        int shirt = isOther ? 0xFF3C5A8A : 0xFF8A4B4B;
        int pants = isOther ? 0xFF232B3C : 0xFF2C2634;
        int shoe = 0xFF14121A;

        float t = time;
        boolean sitting = av.pose == Avatar.SIT;
        String emote = av.activeEmote();
        float et = av.emoteT();

        float bobY = 0f;
        float legSwing = 0f;
        float armSwing = 0f;
        if (av.moving()) {
            av.walkPhase += 0.22f;
            legSwing = (float) Math.sin(av.walkPhase) * 26f;
            armSwing = (float) Math.sin(av.walkPhase) * 22f;
            bobY = Math.abs((float) Math.sin(av.walkPhase)) * 0.035f;
        }

        Matrix.setIdentityM(root, 0);
        Matrix.translateM(root, 0, av.x, bobY, av.z);
        Matrix.rotateM(root, 0, av.yaw, 0f, 1f, 0f);
        // NOTE: avatar is modelled facing -Z; yaw 0 faces the screen.

        float hipY = sitting ? 0.62f : 0.86f;
        float torsoH = 0.62f;
        float shoulderY = hipY + torsoH * 0.62f;
        float headY = hipY + torsoH + 0.19f;

        // legs
        float kneeY = hipY - 0.42f;
        if (sitting) {
            drawLimb(root, -0.13f, hipY, 0f, -78f, 0.42f, 0.17f, pants, false);
            drawLimb(root, 0.13f, hipY, 0f, -78f, 0.42f, 0.17f, pants, false);
            // shins down from knees
            boxLocal(root, -0.13f, hipY - 0.18f, -0.40f, 0.16f, 0.42f, 0.16f, pants);
            boxLocal(root, 0.13f, hipY - 0.18f, -0.40f, 0.16f, 0.42f, 0.16f, pants);
            boxLocal(root, -0.13f, hipY - 0.40f, -0.44f, 0.18f, 0.10f, 0.30f, shoe);
            boxLocal(root, 0.13f, hipY - 0.40f, -0.44f, 0.18f, 0.10f, 0.30f, shoe);
        } else {
            drawLimb(root, -0.13f, hipY, legSwing, 0f, 0.78f, 0.17f, pants, true);
            drawLimb(root, 0.13f, hipY, -legSwing, 0f, 0.78f, 0.17f, pants, true);
            boxLocal(root, -0.13f, 0.05f, -0.02f, 0.19f, 0.10f, 0.28f, shoe);
            boxLocal(root, 0.13f, 0.05f, -0.02f, 0.19f, 0.10f, 0.28f, shoe);
        }

        // hips
        boxLocal(root, 0f, hipY + 0.02f, 0f, 0.40f, 0.22f, 0.26f, pants);

        // torso
        boxLocal(root, 0f, hipY + torsoH * 0.5f + 0.06f, 0f, 0.48f, torsoH, 0.28f, shirt);
        // collar
        boxLocal(root, 0f, hipY + torsoH + 0.03f, 0f, 0.32f, 0.06f, 0.24f, 0xFF2C2634);

        // head
        float headPitch = 0f;
        float headYawOsc = 0f;
        if (emote.equals("nod")) {
            headPitch = (float) Math.sin(et * Math.PI * 6f) * 12f;
        } else if (emote.equals("laugh")) {
            headPitch = (float) Math.sin(et * Math.PI * 10f) * 5f - 6f;
        }
        Matrix.setIdentityM(part, 0);
        Matrix.translateM(part, 0, 0f, headY, 0f);
        Matrix.rotateM(part, 0, headYawOsc, 0f, 1f, 0f);
        Matrix.rotateM(part, 0, headPitch, 1f, 0f, 0f);
        boxLocal(part, 0f, 0.02f, 0f, 0.25f, 0.28f, 0.24f, skin);
        // hair
        boxLocal(part, 0f, 0.13f, 0.005f, 0.27f, 0.10f, 0.26f, 0xFF2A1F1B);
        boxLocal(part, 0f, 0.06f, 0.10f, 0.26f, 0.16f, 0.06f, 0xFF2A1F1B);
        // face: eyes + mouth (stylised, readable at distance)
        boxLocal(part, -0.06f, 0.035f, -0.13f, 0.045f, 0.045f, 0.02f, 0xFF191218);
        boxLocal(part, 0.06f, 0.035f, -0.13f, 0.045f, 0.045f, 0.02f, 0xFF191218);
        boxLocal(part, 0f, -0.06f, -0.13f, 0.09f, 0.022f, 0.02f, 0xFF5A2E32);

        // arms
        float armAngleL = armSwing;
        float armAngleR = -armSwing;
        float armOutL = 0f, armOutR = 0f;
        if (emote.equals("wave")) {
            armAngleR = 0f;
            armOutR = 145f + (float) Math.sin(et * Math.PI * 8f) * 18f;
        } else if (emote.equals("thumb")) {
            armAngleR = -55f;
            armOutR = 60f;
        } else if (emote.equals("clap")) {
            armAngleL = -70f;
            armAngleR = -70f;
            armOutL = 18f + (float) Math.sin(et * Math.PI * 16f) * 14f;
            armOutR = -armOutL;
        } else if (emote.equals("heart")) {
            armAngleL = -10f;
            armAngleR = -10f;
            armOutL = 150f;
            armOutR = -150f;
        } else if (emote.equals("laugh")) {
            armAngleL = -60f;
            armAngleR = -60f;
            armOutL = 10f;
            armOutR = -10f;
        } else if (sitting) {
            armAngleL = -62f;
            armAngleR = -62f;
            armOutL = 6f;
            armOutR = -6f;
        }

        drawArm(root, -0.29f, shoulderY, armAngleL, armOutL, 0.55f, 0.14f, shirt, skin);
        drawArm(root, 0.29f, shoulderY, armAngleR, armOutR, 0.55f, 0.14f, shirt, skin);

        if (sitting) {
            // hands resting on the lap
        }
    }

    /** Draws a two-segment limb hanging down from a pivot. */
    private void drawLimb(float[] parent, float px, float py, float swing, float outward,
                          float len, float thick, int color, boolean addShoe) {
        Matrix.setIdentityM(part, 0);
        Matrix.translateM(part, 0, px, py, 0f);
        Matrix.rotateM(part, 0, outward, 0f, 1f, 0f);
        Matrix.rotateM(part, 0, swing, 1f, 0f, 0f);
        Matrix.multiplyMM(tmp, 0, parent, 0, part, 0);
        boxLocal(tmp, 0f, -len * 0.5f, 0f, thick, len, thick, color);
    }

    private void drawArm(float[] parent, float px, float py, float swing, float outward,
                         float len, float thick, int sleeve, int skin) {
        Matrix.setIdentityM(part, 0);
        Matrix.translateM(part, 0, px, py, 0f);
        Matrix.rotateM(part, 0, outward, 0f, 0f, 1f);
        Matrix.rotateM(part, 0, swing, 1f, 0f, 0f);
        Matrix.multiplyMM(tmp, 0, parent, 0, part, 0);
        boxLocal(tmp, 0f, -len * 0.5f, 0f, thick, len, thick, sleeve);
        boxLocal(tmp, 0f, -len - 0.05f, 0f, thick * 0.92f, 0.12f, thick * 0.92f, skin);
    }

    private void boxLocal(float[] parent, float cx, float cy, float cz,
                          float sx, float sy, float sz, int color) {
        Matrix.setIdentityM(part, 0);
        Matrix.translateM(part, 0, cx, cy, cz);
        Matrix.multiplyMM(tmp, 0, parent, 0, part, 0);
        Matrix.scaleM(tmp, 0, sx, sy, sz);
        drawCubeLit(tmp, color, false);
    }

    // -------------------------------------------------------------- draw prims

    private void box(float cx, float cy, float cz, float sx, float sy, float sz, int color) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, cx, cy, cz);
        Matrix.scaleM(model, 0, sx, sy, sz);
        drawCubeLit(model, color, false);
    }

    private void emissive(float cx, float cy, float cz, float sx, float sy, float sz, int color) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, cx, cy, cz);
        Matrix.scaleM(model, 0, sx, sy, sz);
        drawCubeLit(model, color, true);
    }

    private void drawCubeLit(float[] m, int argb, boolean emissive) {
        fillColor(argb);
        GLES20.glUniform1f(litEmissive, emissive ? 1f : 0f);
        GLES20.glUniformMatrix4fv(litModel, 1, false, m, 0);
        Matrix.multiplyMM(mvp, 0, vp, 0, m, 0);
        GLES20.glUniformMatrix4fv(litMVP, 1, false, mvp, 0);
        bindCube();
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, 36, GLES20.GL_UNSIGNED_SHORT, cubeIdx);
    }

    private float[] colorBuf = new float[4];

    private void fillColor(int argb) {
        colorBuf[0] = Color.red(argb) / 255f;
        colorBuf[1] = Color.green(argb) / 255f;
        colorBuf[2] = Color.blue(argb) / 255f;
        GLES20.glUniform3fv(litColor, 1, colorBuf, 0);
    }

    private void bindCube() {
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, CUBE_STRIDE * 4, cubeVerts);
        GLES20.glEnableVertexAttribArray(2);
        cubeVerts.position(3);
        GLES20.glVertexAttribPointer(2, 3, GLES20.GL_FLOAT, false, CUBE_STRIDE * 4, cubeVerts);
        cubeVerts.position(0);
    }

    private void bindQuad() {
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 5 * 4, quadVerts);
        GLES20.glEnableVertexAttribArray(1);
        quadVerts.position(3);
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 5 * 4, quadVerts);
        quadVerts.position(0);
    }

    private void drawGlow() {
        if (scene.quality == 0) return;
        GLES20.glUseProgram(pTex);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE);
        GLES20.glDepthMask(false);
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, 0f, Scene.SCREEN_Y, Scene.SCREEN_Z + 0.35f);
        Matrix.scaleM(model, 0, Scene.SCREEN_W * 1.06f, Scene.SCREEN_H * 1.12f, 1f);
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
        GLES20.glUniformMatrix4fv(texMVP, 1, false, mvp, 0);
        Matrix.setIdentityM(tmp, 0);
        GLES20.glUniformMatrix4fv(texTexM, 1, false, tmp, 0);
        GLES20.glUniform1i(texSampler, 0);
        GLES20.glUniform4f(texTint, 1f, 1f, 1f, hasVideoFrame ? 0.10f : 0.05f);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, idleTexId);
        bindQuad();
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, 6, GLES20.GL_UNSIGNED_SHORT, quadIdx);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(pLit);
    }

    // ---------------------------------------------------------------- geometry

    private static FloatBuffer buildCube() {
        // normal, u axis, v axis — u×v must equal the normal so faces wind outward (CCW)
        float[][] faces = {
                {1, 0, 0, 0, 0, -1, 0, 1, 0},    // +X
                {-1, 0, 0, 0, 0, 1, 0, 1, 0},    // -X
                {0, 1, 0, 1, 0, 0, 0, 0, -1},    // +Y
                {0, -1, 0, 1, 0, 0, 0, 0, 1},    // -Y
                {0, 0, 1, 1, 0, 0, 0, 1, 0},     // +Z
                {0, 0, -1, -1, 0, 0, 0, 1, 0},   // -Z
        };
        float[] v = new float[24 * 8];
        int o = 0;
        float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        float[][] uvs = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (float[] f : faces) {
            float nx = f[0], ny = f[1], nz = f[2];
            float ux = f[3], uy = f[4], uz = f[5];
            float vx = f[6], vy = f[7], vz = f[8];
            float cx = nx * 0.5f, cy = ny * 0.5f, cz = nz * 0.5f;
            for (int i = 0; i < 4; i++) {
                v[o++] = cx + ux * corners[i][0] * 0.5f + vx * corners[i][1] * 0.5f;
                v[o++] = cy + uy * corners[i][0] * 0.5f + vy * corners[i][1] * 0.5f;
                v[o++] = cz + uz * corners[i][0] * 0.5f + vz * corners[i][1] * 0.5f;
                v[o++] = nx;
                v[o++] = ny;
                v[o++] = nz;
                v[o++] = uvs[i][0];
                v[o++] = uvs[i][1];
            }
        }
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }

    private static ShortBuffer buildCubeIndices() {
        short[] idx = new short[36];
        for (int f = 0; f < 6; f++) {
            int b = f * 4;
            int o = f * 6;
            idx[o] = (short) (b);
            idx[o + 1] = (short) (b + 1);
            idx[o + 2] = (short) (b + 2);
            idx[o + 3] = (short) (b);
            idx[o + 4] = (short) (b + 2);
            idx[o + 5] = (short) (b + 3);
        }
        ShortBuffer b = ByteBuffer.allocateDirect(idx.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        b.put(idx).position(0);
        return b;
    }

    private static FloatBuffer buildQuad() {
        float[] v = {
                -0.5f, -0.5f, 0f, 0f, 1f,
                0.5f, -0.5f, 0f, 1f, 1f,
                0.5f, 0.5f, 0f, 1f, 0f,
                -0.5f, 0.5f, 0f, 0f, 0f
        };
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }

    private static ShortBuffer buildQuadIndices() {
        short[] idx = {0, 1, 2, 0, 2, 3};
        ShortBuffer b = ByteBuffer.allocateDirect(idx.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        b.put(idx).position(0);
        return b;
    }

    // ----------------------------------------------------------------- shaders

    private static int buildProgram(String vs, String fs) {
        int v = compile(GLES20.GL_VERTEX_SHADER, vs);
        int f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glBindAttribLocation(p, 0, "aPos");
        GLES20.glBindAttribLocation(p, 1, "aUV");
        GLES20.glBindAttribLocation(p, 2, "aNrm");
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            throw new RuntimeException("link failed: " + GLES20.glGetProgramInfoLog(p));
        }
        return p;
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            throw new RuntimeException("shader: " + GLES20.glGetShaderInfoLog(s));
        }
        return s;
    }

    private static final String LIT_VS =
            "uniform mat4 uMVP;\n"
                    + "uniform mat4 uModel;\n"
                    + "attribute vec3 aPos;\n"
                    + "attribute vec3 aNrm;\n"
                    + "varying vec3 vN;\n"
                    + "varying vec3 vW;\n"
                    + "void main() {\n"
                    + "  vec4 wp = uModel * vec4(aPos, 1.0);\n"
                    + "  vW = wp.xyz;\n"
                    + "  vN = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNrm;\n"
                    + "  gl_Position = uMVP * vec4(aPos, 1.0);\n"
                    + "}\n";

    private static final String LIT_FS =
            "precision mediump float;\n"
                    + "uniform vec3 uColor;\n"
                    + "uniform vec3 uLightPos;\n"
                    + "uniform vec3 uLightColor;\n"
                    + "uniform vec3 uAmbient;\n"
                    + "uniform vec3 uCamPos;\n"
                    + "uniform float uEmissive;\n"
                    + "varying vec3 vN;\n"
                    + "varying vec3 vW;\n"
                    + "void main() {\n"
                    + "  if (uEmissive > 0.5) { gl_FragColor = vec4(uColor, 1.0); return; }\n"
                    + "  vec3 n = normalize(vN);\n"
                    + "  vec3 L = uLightPos - vW;\n"
                    + "  float d = length(L);\n"
                    + "  L /= max(d, 0.001);\n"
                    + "  float ndl = max(dot(n, L), 0.0);\n"
                    + "  float atten = 1.0 / (1.0 + d * d * 0.0045);\n"
                    + "  vec3 col = uColor * (uAmbient + uLightColor * ndl * atten);\n"
                    + "  float fog = smoothstep(16.0, 42.0, length(uCamPos - vW));\n"
                    + "  col = mix(col, vec3(0.015, 0.013, 0.022), fog);\n"
                    + "  gl_FragColor = vec4(col, 1.0);\n"
                    + "}\n";

    private static final String TEX_VS =
            "uniform mat4 uMVP;\n"
                    + "uniform mat4 uTexM;\n"
                    + "attribute vec3 aPos;\n"
                    + "attribute vec2 aUV;\n"
                    + "varying vec2 vUV;\n"
                    + "void main() {\n"
                    + "  vUV = (uTexM * vec4(aUV, 0.0, 1.0)).xy;\n"
                    + "  gl_Position = uMVP * vec4(aPos, 1.0);\n"
                    + "}\n";

    private static final String TEX_FS =
            "precision mediump float;\n"
                    + "uniform sampler2D uTex;\n"
                    + "uniform vec4 uTint;\n"
                    + "varying vec2 vUV;\n"
                    + "void main() {\n"
                    + "  vec4 c = texture2D(uTex, vUV);\n"
                    + "  gl_FragColor = vec4(c.rgb * uTint.rgb, c.a * uTint.a);\n"
                    + "}\n";

    private static final String EXT_VS = TEX_VS;

    private static final String EXT_FS =
            "#extension GL_OES_EGL_image_external : require\n"
                    + "precision mediump float;\n"
                    + "uniform samplerExternalOES uTex;\n"
                    + "uniform vec4 uTint;\n"
                    + "varying vec2 vUV;\n"
                    + "void main() {\n"
                    + "  vec4 c = texture2D(uTex, vUV);\n"
                    + "  gl_FragColor = vec4(c.rgb * uTint.rgb, c.a * uTint.a);\n"
                    + "}\n";

    // Bitmap helper: Paint.setLetterSpacing doesn't exist on Paint, use TextPaint fallback.
    private static final class PaintSpacing {
    }
}
