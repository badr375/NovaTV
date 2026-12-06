package io.github.badr375.novatv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;

/**
 * A line icon of the approved designs, drawn from its SVG path data on a 24-unit grid (see {@link Icons}). Paths are
 * parsed once and shared; drawing is a scaled stroke, crisp at any size, with no image memory.
 */
final class Icon extends Drawable {
    private static final Map<String, Path> PATHS = new HashMap<>();

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String[] spec;

    /** {@code spec}: {stroke path, fill path or null, stroke width} from {@link Icons}. */
    Icon(String[] spec, int color) {
        this.spec = spec;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    void setSpec(String[] s) {
        if (spec == s) return;
        spec = s;
        invalidateSelf();
    }

    void setColor(int color) {
        stroke.setColor(color);
        fill.setColor(color);
        invalidateSelf();
    }

    static synchronized Path path(String d) {
        Path p = PATHS.get(d);
        if (p != null) return p;
        p = new Path();
        float[] ops = SvgPath.parse(d);
        int i = 0;
        while (i < ops.length) {
            int op = (int) ops[i++];
            if (op == (int) SvgPath.MOVE) {
                p.moveTo(ops[i], ops[i + 1]);
                i += 2;
            } else if (op == (int) SvgPath.LINE) {
                p.lineTo(ops[i], ops[i + 1]);
                i += 2;
            } else if (op == (int) SvgPath.CUBIC) {
                p.cubicTo(ops[i], ops[i + 1], ops[i + 2], ops[i + 3], ops[i + 4], ops[i + 5]);
                i += 6;
            } else {
                p.close();
            }
        }
        PATHS.put(d, p);
        return p;
    }

    @Override
    public void draw(Canvas c) {
        if (spec == null) return;
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height());
        if (s <= 0) return;
        int save = c.save();
        c.translate(b.left + (b.width() - s) / 2f, b.top + (b.height() - s) / 2f);
        c.scale(s / 24f, s / 24f);
        if (spec[1] != null) c.drawPath(path(spec[1]), fill);
        if (spec[0] != null) {
            stroke.setStrokeWidth(spec.length > 2 && spec[2] != null ? Float.parseFloat(spec[2]) : 2f);
            c.drawPath(path(spec[0]), stroke);
        }
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf);
        fill.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
