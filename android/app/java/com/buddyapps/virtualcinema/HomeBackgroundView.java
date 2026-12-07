package com.buddyapps.virtualcinema;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Painted backdrop for the home screen: a dark auditorium with a glowing screen. */
final class HomeBackgroundView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    HomeBackgroundView(Context c) {
        super(c);
        setBackgroundColor(U.BG);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        // Vertical room gradient
        p.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A0910, 0xFF14111C, 0xFF07060A},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Glow behind the screen
        float sx = w * 0.5f, sy = h * 0.30f;
        p.setShader(new RadialGradient(sx, sy, w * 0.62f,
                new int[]{0x55E8B563, 0x220F0B14, 0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(sx, sy, w * 0.62f, p);
        p.setShader(null);

        // Screen
        float sw = w * 0.62f, sh = sw / 2.39f;
        RectF screen = new RectF(sx - sw / 2f, sy - sh / 2f, sx + sw / 2f, sy + sh / 2f);
        p.setColor(0xFF26202F);
        p.setShadowLayer(U.dp(getContext(), 18), 0, 0, 0x99E8B563);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        cv.drawRoundRect(screen, U.dp(getContext(), 3), U.dp(getContext(), 3), p);
        p.clearShadowLayer();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(U.dp(getContext(), 1.2f));
        p.setColor(0x88E8B563);
        cv.drawRoundRect(screen, U.dp(getContext(), 3), U.dp(getContext(), 3), p);
        p.setStyle(Paint.Style.FILL);

        // Faint film-strip light inside the screen
        p.setShader(new LinearGradient(screen.left, screen.top, screen.right, screen.bottom,
                new int[]{0x1AE8B563, 0x08FFFFFF, 0x1A8FA8E8},
                null, Shader.TileMode.CLAMP));
        cv.drawRoundRect(screen, U.dp(getContext(), 3), U.dp(getContext(), 3), p);
        p.setShader(null);

        // Two seat silhouettes
        p.setColor(0xFF191620);
        float baseY = h * 0.74f;
        float seatW = w * 0.20f, seatH = h * 0.10f;
        drawSeat(cv, sx - seatW * 0.85f, baseY, seatW, seatH);
        drawSeat(cv, sx + seatW * 0.85f, baseY, seatW, seatH);

        // Floor light strips
        p.setColor(0x33E8B563);
        cv.drawRect(0, baseY + seatH * 0.4f, w, baseY + seatH * 0.4f + U.dp(getContext(), 1), p);

        // Vignette
        p.setShader(new RadialGradient(sx, h * 0.45f, Math.max(w, h) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0xAA000000},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private void drawSeat(Canvas cv, float cx, float baseY, float w, float h) {
        path.reset();
        float left = cx - w / 2f, right = cx + w / 2f;
        path.moveTo(left, baseY);
        path.lineTo(right, baseY);
        path.lineTo(right, baseY - h * 0.55f);
        path.quadTo(right, baseY - h * 0.8f, cx, baseY - h * 0.8f);
        path.quadTo(left, baseY - h * 0.8f, left, baseY - h * 0.55f);
        path.close();
        cv.drawPath(path, p);
        // headrest
        cv.drawRoundRect(new RectF(cx - w * 0.30f, baseY - h * 1.5f, cx + w * 0.30f, baseY - h * 0.75f),
                w * 0.12f, w * 0.12f, p);
    }
}
