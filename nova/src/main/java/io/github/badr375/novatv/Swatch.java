package io.github.badr375.novatv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;

/** A wallpaper choice in NovaTV Settings: a rounded thumbnail that grows and gets a white ring when focused. */
final class Swatch extends View {
    final String id;
    private Bitmap thumb;
    private boolean chosen;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final float radius;

    Swatch(Context c, String id, CharSequence name) {
        super(c);
        this.id = id;
        radius = Ui.dp(c, 10);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0xFFFFFFFF);
        fill.setColor(0xFF2C2C2E);
        setFocusable(true);
        setClickable(true);
        setContentDescription(name);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                v.animate().scaleX(has ? 1.1f : 1f).scaleY(has ? 1.1f : 1f)
                        .translationZ(has ? Ui.dp(getContext(), 10) : 0).setDuration(160).start();
                invalidate();
            }
        });
    }

    void setThumb(Bitmap b) {
        thumb = b;
        invalidate();
    }

    void setChosen(boolean on) {
        chosen = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        dst.set(0, 0, w, h);
        if (thumb != null && !thumb.isRecycled()) {
            src.set(0, 0, thumb.getWidth(), thumb.getHeight());
            canvas.drawBitmap(thumb, src, dst, bitmapPaint);
        } else {
            canvas.drawRect(dst, fill);
        }
        if (chosen) {
            // The chosen wallpaper wears a ring in the label colour; focus is shown by lift, not by a ring.
            float stroke = Ui.dp(getContext(), 2.5f);
            ring.setColor(Look.get().light ? 0xFF1C1C1E : 0xFFFFFFFF);
            ring.setStrokeWidth(stroke);
            dst.inset(stroke / 2f, stroke / 2f);
            canvas.drawRoundRect(dst, radius - stroke / 2f, radius - stroke / 2f, ring);
        }
    }
}
