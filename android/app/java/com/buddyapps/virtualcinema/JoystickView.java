package com.buddyapps.virtualcinema;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** Floating thumb stick: reports x (strafe) and y (forward) in -1..1. */
class JoystickView extends View {

    interface Listener {
        void onMove(float x, float y, boolean running);
        void onRelease();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private float cx, cy, radius, knobX, knobY;
    private int pointer = -1;
    private boolean active;
    private final float[] hsv = new float[3];

    JoystickView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void setListener(Listener l) {
        this.listener = l;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        radius = Math.min(w, h) * 0.42f;
        cx = w * 0.5f;
        cy = h * 0.5f;
        knobX = cx;
        knobY = cy;
    }

    @Override
    protected void onDraw(Canvas c) {
        // base
        paint.setShader(new RadialGradient(cx, cy, radius * 1.25f,
                new int[]{0x22FFFFFF, 0x14E8B563, 0x00000000},
                new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius * 1.25f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(U.dp(getContext(), 1.4f));
        paint.setColor(active ? 0x88E8B563 : 0x44FFFFFF);
        c.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x11FFFFFF);
        c.drawCircle(cx, cy, radius, paint);

        // knob
        float kx = knobX, ky = knobY;
        paint.setShader(new RadialGradient(kx, ky - radius * 0.25f, radius * 0.9f,
                new int[]{0xFFF3D7A4, 0xFFE8B563, 0xFF8A6A38},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(kx, ky, radius * 0.36f, paint);
        paint.setShader(null);
        paint.setColor(0x22000000);
        c.drawCircle(kx, ky + radius * 0.12f, radius * 0.32f, paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (pointer != -1) return false;
                pointer = e.getPointerId(0);
                active = true;
                update(e.getX(), e.getY());
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int idx = e.findPointerIndex(pointer);
                if (idx < 0) return false;
                update(e.getX(idx), e.getY(idx));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                pointer = -1;
                active = false;
                knobX = cx;
                knobY = cy;
                invalidate();
                if (listener != null) listener.onRelease();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    private void update(float x, float y) {
        float dx = x - cx, dy = y - cy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float max = radius * 0.95f;
        float k = len > max ? max / len : 1f;
        knobX = cx + dx * k;
        knobY = cy + dy * k;
        invalidate();
        float nx = (dx * k) / max;
        float ny = -(dy * k) / max;
        float mag = (float) Math.sqrt(nx * nx + ny * ny);
        if (mag < 0.0001f) {
            if (listener != null) listener.onMove(0f, 0f, false);
            return;
        }
        if (listener != null) listener.onMove(clamp(nx), clamp(ny), mag > 0.88f);
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }
}
