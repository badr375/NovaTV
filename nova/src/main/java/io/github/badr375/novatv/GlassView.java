package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Simulated Liquid Glass without a real-time blur. The wallpaper is blurred once, at a tiny size, whenever it changes
 * ({@link #setFrost}); each glass surface then draws the part of that bitmap that lies behind it, scaled up with
 * bilinear filtering, plus a white tint and a bright rim. One textured round rect per surface: as cheap as a plain
 * colour fill on the TV's GPU.
 */
class GlassView extends FrameLayout {
    private static final Set<GlassView> ALL = Collections.newSetFromMap(new WeakHashMap<>());
    private static Bitmap frost;
    private static int screenW = 1;
    private static int screenH = 1;

    private final Paint frostPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private final int[] loc = new int[2];
    private BitmapShader shader;
    private Bitmap shaderBitmap;
    private float radius;
    private int tint = 0x24FFFFFF;
    private float rimStrength = 1f;

    GlassView(Context c, float radiusDp) {
        super(c);
        radius = Ui.dp(c, radiusDp);
        setWillNotDraw(false);
        setClipToPadding(false);
        setClipChildren(false);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1f, Ui.density(c)));
        tintPaint.setColor(tint);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerFor(view.getWidth(), view.getHeight()));
            }
        });
        ALL.add(this);
    }

    /** The blurred wallpaper all glass samples from, and the size of the window it stands for. */
    static void setFrost(Bitmap blurred, int windowW, int windowH) {
        frost = blurred;
        screenW = Math.max(1, windowW);
        screenH = Math.max(1, windowH);
        for (GlassView g : ALL.toArray(new GlassView[0])) {
            if (g != null) g.invalidate();
        }
    }

    /** The corner radius, never more than half the short side: a "round" control is a true pill or circle. */
    private float cornerFor(float w, float h) {
        return Math.min(radius, Math.min(w, h) / 2f);
    }

    void setRadius(float px) {
        radius = px;
        invalidateOutline();
        invalidate();
    }

    float radius() {
        return radius;
    }

    /** White tint over the frost: about 14% at rest; close to opaque white for a focused control, as on tvOS. */
    void setTint(int argb) {
        if (tint == argb) return;
        tint = argb;
        tintPaint.setColor(argb);
        invalidate();
    }

    void setRimStrength(float strength) {
        rimStrength = strength;
        updateShaders(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateShaders(w, h);
    }

    private void updateShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        int top = Colors.withAlpha(0xFFFFFF, Math.round(120 * rimStrength));
        int bottom = Colors.withAlpha(0xFFFFFF, Math.round(18 * rimStrength));
        rimPaint.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
        // A soft specular sheen across the upper half, the "liquid" highlight.
        sheenPaint.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                new int[]{0x1FFFFFFF, 0x06FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        rect.set(0, 0, w, h);
        float r = cornerFor(w, h);
        Bitmap f = frost;
        if (f != null && !f.isRecycled()) {
            if (shaderBitmap != f) {
                shader = new BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shaderBitmap = f;
                frostPaint.setShader(shader);
            }
            getLocationInWindow(loc);
            matrix.setScale(screenW / (float) f.getWidth(), screenH / (float) f.getHeight());
            matrix.postTranslate(-loc[0], -loc[1]);
            // The view may be scaled (focus): undo it so the frost stays put behind the glass.
            float sx = getScaleX(), sy = getScaleY();
            if (sx != 1f || sy != 1f) {
                matrix.postScale(1f / sx, 1f / sy);
            }
            shader.setLocalMatrix(matrix);
            canvas.drawRoundRect(rect, r, r, frostPaint);
        }
        canvas.drawRoundRect(rect, r, r, tintPaint);
        canvas.drawRoundRect(rect, r, r, sheenPaint);
        float inset = rimPaint.getStrokeWidth() / 2f;
        rect.inset(inset, inset);
        canvas.drawRoundRect(rect, r - inset, r - inset, rimPaint);
    }
}
