package io.github.badr375.novatv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * A 214 x 120 card of the sidebar screens (artwork, backdrops, wallpapers, imported images), with its title and
 * meta underneath. Focused, the card grows 1.1x on a deep shadow with a sheen, and its caption steps down 8 px, as in
 * the approved designs. A "tool" card (Import Images, Search Movies) is frosted with an icon and a label instead.
 */
final class Card extends FrameLayout {
    static final float W = 214f;
    static final float H = 120f;
    static final float PITCH_X = 240f;

    private final Face face;
    final TextView title;
    final TextView meta;
    private final FrameLayout caption;
    private ValueAnimator anim;
    private float amount;

    Card(Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
        face = new Face(c);
        addView(face, new LayoutParams(Px.i(W), Px.i(H)));
        caption = new FrameLayout(c);
        title = Ui.label(c, 15, Ui.SEMIBOLD, 0xFFFFFFFF);
        meta = Ui.label(c, 13, Ui.MEDIUM, 0x99FFFFFF);
        title.setEllipsize(TextUtils.TruncateAt.END);
        caption.addView(title, new LayoutParams(Px.i(W), Px.i(19)));
        LayoutParams ml = new LayoutParams(Px.i(W), Px.i(17));
        ml.topMargin = Px.i(21);
        caption.addView(meta, ml);
        LayoutParams cl = new LayoutParams(Px.i(W), Px.i(40));
        cl.topMargin = Px.i(H + 8);
        addView(caption, cl);
        caption.setAlpha(0.82f);
        face.setFocusable(true);
        face.setClickable(true);
        face.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                animateTo(has ? 1f : 0f);
                if (focusListener != null) focusListener.onFocusChange(Card.this, has);
            }
        });
    }

    private View.OnFocusChangeListener focusListener;

    /** Focus changes of the card itself (the face is what takes focus). */
    void onFocus(View.OnFocusChangeListener l) {
        focusListener = l;
    }

    void onClick(View.OnClickListener l) {
        face.setOnClickListener(l);
    }

    /** The view that takes focus. */
    View focusTarget() {
        return face;
    }

    Card image(Bitmap b) {
        face.bitmap = b;
        face.invalidate();
        return this;
    }

    Card tool(String[] icon, CharSequence label) {
        face.tool = new Icon(icon, 0xFFFFFFFF);
        face.toolLabel = label == null ? "" : label.toString();
        face.invalidate();
        return this;
    }

    Card placeholder(int color) {
        face.placeholder = color;
        face.invalidate();
        return this;
    }

    Card ticked(boolean on) {
        face.tick = on;
        face.invalidate();
        return this;
    }

    Card text(CharSequence t, CharSequence m) {
        title.setText(t);
        meta.setText(m);
        meta.setVisibility(m == null || m.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    Card metaColor(int color) {
        meta.setTextColor(color);
        return this;
    }

    /** Caption under the card, or none (the backdrops of Movie Search have only a small meta line). */
    Card captionVisible(boolean on) {
        caption.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(amount, target);
        anim.setDuration(Look.get().ms(280));
        anim.setInterpolator(Look.EASE_OUT);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                apply((float) a.getAnimatedValue());
            }
        });
        anim.start();
    }

    private void apply(float f) {
        amount = f;
        float s = 1f + 0.1f * f;
        face.setScaleX(s);
        face.setScaleY(s);
        face.setTranslationZ(Look.get().shadows ? Px.f(20) * f : 0f);
        face.invalidate();
        caption.setTranslationY(Px.f(8) * f);
        caption.setAlpha(0.82f + 0.18f * f);
        // Above its neighbours while it grows.
        setTranslationZ(f > 0 ? 1f : 0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    /** The card face: image cover-cropped, or the frosted tool face; tick, sheen. */
    private final class Face extends View {
        Bitmap bitmap;
        Icon tool;
        String toolLabel = "";
        int placeholder = 0xFF222222;
        boolean tick;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private final Icon check = new Icon(Icons.CHECK, GlassButton.DARK);

        Face(Context c) {
            super(c);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Px.f(11));
                }
            });
            setClipToOutline(true);
            if (Build.VERSION.SDK_INT >= 28) {
                setOutlineSpotShadowColor(0xFF000000);
                setOutlineAmbientShadowColor(0xFF000000);
            }
            text.setTypeface(Ui.font(c, Ui.SEMIBOLD, false));
            text.setTextSize(Px.f(15));
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            // 150 degrees: from the top-left corner, white 28% fading out by 42% of the way.
            sheen.setShader(new LinearGradient(0, 0, w * 0.5f, h * 0.866f,
                    new int[]{0x47FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.42f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (tool != null) {
                paint.setColor(0x29FFFFFF);
                c.drawRect(0, 0, w, h, paint);
                int s = Px.i(30);
                int l = (w - s) / 2, t = Math.round(h / 2f - s - Px.f(4));
                tool.setBounds(l, t, l + s, t + s);
                tool.draw(c);
                c.drawText(toolLabel, w / 2f, h / 2f + Px.f(22), text);
            } else if (bitmap != null && !bitmap.isRecycled()) {
                float bw = bitmap.getWidth(), bh = bitmap.getHeight();
                float scale = Math.max(w / bw, h / bh);
                float sw = w / scale, sh = h / scale;
                int sx = Math.round((bw - sw) / 2f), sy = Math.round((bh - sh) / 2f);
                src.set(sx, sy, sx + Math.round(sw), sy + Math.round(sh));
                dst.set(0, 0, w, h);
                c.drawBitmap(bitmap, src, dst, bitmapPaint);
            } else {
                paint.setColor(placeholder);
                c.drawRect(0, 0, w, h, paint);
            }
            if (tick) {
                float r = Px.f(12), cx = w - Px.f(8) - r, cy = Px.f(8) + r;
                paint.setColor(0xFFFFFFFF);
                c.drawCircle(cx, cy, r, paint);
                int s = Px.i(14);
                check.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f),
                        Math.round(cy + s / 2f));
                check.draw(c);
            }
            if (amount > 0.01f) {
                sheen.setAlpha(Math.round(255 * amount));
                c.drawRect(0, 0, w, h, sheen);
            }
        }
    }
}
