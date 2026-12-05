package io.github.badr375.novatv;

import java.util.ArrayList;
import java.util.List;

/**
 * SVG path data ("M3 4h18v15H3Z", arcs included) turned into absolute moves, lines and cubic curves, so the icons of the
 * approved designs are drawn from the very same paths. Pure Java and unit-tested; {@link Icon} feeds the result to an
 * android.graphics.Path.
 */
final class SvgPath {
    static final float MOVE = 0;
    static final float LINE = 1;
    static final float CUBIC = 2;
    static final float CLOSE = 3;

    private SvgPath() {
    }

    /** Opcodes and their points: MOVE x y, LINE x y, CUBIC x1 y1 x2 y2 x y, CLOSE. */
    static float[] parse(String d) {
        Out out = new Out();
        Lexer in = new Lexer(d);
        char cmd = 0;
        float x = 0, y = 0, startX = 0, startY = 0;
        float lastCx = 0, lastCy = 0;
        char prev = 0;
        while (in.more()) {
            if (in.isCommand()) cmd = in.command();
            else if (cmd == 0) throw new IllegalArgumentException("path must start with a command");
            boolean rel = Character.isLowerCase(cmd);
            char c = Character.toUpperCase(cmd);
            float ox = rel ? x : 0, oy = rel ? y : 0;
            switch (c) {
                case 'M':
                    x = ox + in.num();
                    y = oy + in.num();
                    startX = x;
                    startY = y;
                    out.op(MOVE, x, y);
                    // Further pairs after a move are lines.
                    cmd = rel ? 'l' : 'L';
                    break;
                case 'L':
                    x = ox + in.num();
                    y = oy + in.num();
                    out.op(LINE, x, y);
                    break;
                case 'H':
                    x = ox + in.num();
                    out.op(LINE, x, y);
                    break;
                case 'V':
                    y = oy + in.num();
                    out.op(LINE, x, y);
                    break;
                case 'C': {
                    float x1 = ox + in.num(), y1 = oy + in.num();
                    float x2 = ox + in.num(), y2 = oy + in.num();
                    x = ox + in.num();
                    y = oy + in.num();
                    out.op(CUBIC, x1, y1, x2, y2, x, y);
                    lastCx = x2;
                    lastCy = y2;
                    break;
                }
                case 'S': {
                    boolean smooth = prev == 'C' || prev == 'S';
                    float x1 = smooth ? 2 * x - lastCx : x, y1 = smooth ? 2 * y - lastCy : y;
                    float x2 = ox + in.num(), y2 = oy + in.num();
                    x = ox + in.num();
                    y = oy + in.num();
                    out.op(CUBIC, x1, y1, x2, y2, x, y);
                    lastCx = x2;
                    lastCy = y2;
                    break;
                }
                case 'Q': {
                    float qx = ox + in.num(), qy = oy + in.num();
                    float ex = ox + in.num(), ey = oy + in.num();
                    out.op(CUBIC, x + 2f / 3f * (qx - x), y + 2f / 3f * (qy - y),
                            ex + 2f / 3f * (qx - ex), ey + 2f / 3f * (qy - ey), ex, ey);
                    x = ex;
                    y = ey;
                    break;
                }
                case 'A': {
                    float rx = in.num(), ry = in.num(), rot = in.num();
                    boolean large = in.flag(), sweep = in.flag();
                    float ex = ox + in.num(), ey = oy + in.num();
                    arc(out, x, y, rx, ry, rot, large, sweep, ex, ey);
                    x = ex;
                    y = ey;
                    break;
                }
                case 'Z':
                    out.op(CLOSE);
                    x = startX;
                    y = startY;
                    break;
                default:
                    throw new IllegalArgumentException("unsupported command " + cmd);
            }
            prev = c;
        }
        return out.toArray();
    }

    /** An elliptical arc as cubic Bezier segments of at most 90 degrees (SVG 1.1, appendix F.6). */
    private static void arc(Out out, float x0, float y0, float rx, float ry, float angle, boolean large,
                            boolean sweep, float x, float y) {
        if (x0 == x && y0 == y) return;
        if (rx == 0 || ry == 0) {
            out.op(LINE, x, y);
            return;
        }
        double phi = Math.toRadians(angle);
        double cos = Math.cos(phi), sin = Math.sin(phi);
        double dx = (x0 - x) / 2.0, dy = (y0 - y) / 2.0;
        double x1 = cos * dx + sin * dy, y1 = -sin * dx + cos * dy;
        double a = Math.abs(rx), b = Math.abs(ry);
        double lambda = (x1 * x1) / (a * a) + (y1 * y1) / (b * b);
        if (lambda > 1) {
            a *= Math.sqrt(lambda);
            b *= Math.sqrt(lambda);
        }
        double num = a * a * b * b - a * a * y1 * y1 - b * b * x1 * x1;
        double den = a * a * y1 * y1 + b * b * x1 * x1;
        double k = Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
        double cx1 = k * a * y1 / b, cy1 = -k * b * x1 / a;
        double cx = cos * cx1 - sin * cy1 + (x0 + x) / 2.0, cy = sin * cx1 + cos * cy1 + (y0 + y) / 2.0;
        double t1 = angle((x1 - cx1) / a, (y1 - cy1) / b);
        double dt = angle((x1 - cx1) / a, (y1 - cy1) / b, (-x1 - cx1) / a, (-y1 - cy1) / b);
        if (!sweep && dt > 0) dt -= 2 * Math.PI;
        else if (sweep && dt < 0) dt += 2 * Math.PI;
        int segments = (int) Math.ceil(Math.abs(dt) / (Math.PI / 2) - 1e-6);
        double step = dt / segments;
        double kappa = 4.0 / 3.0 * Math.tan(step / 4);
        double t = t1;
        for (int i = 0; i < segments; i++) {
            double c1 = Math.cos(t), s1 = Math.sin(t), c2 = Math.cos(t + step), s2 = Math.sin(t + step);
            double ex1 = c1 - kappa * s1, ey1 = s1 + kappa * c1;
            double ex2 = c2 + kappa * s2, ey2 = s2 - kappa * c2;
            out.op(CUBIC,
                    (float) (cx + a * ex1 * cos - b * ey1 * sin), (float) (cy + a * ex1 * sin + b * ey1 * cos),
                    (float) (cx + a * ex2 * cos - b * ey2 * sin), (float) (cy + a * ex2 * sin + b * ey2 * cos),
                    i == segments - 1 ? x : (float) (cx + a * c2 * cos - b * s2 * sin),
                    i == segments - 1 ? y : (float) (cy + a * c2 * sin + b * s2 * cos));
            t += step;
        }
    }

    private static double angle(double ux, double uy) {
        return Math.atan2(uy, ux);
    }

    private static double angle(double ux, double uy, double vx, double vy) {
        return Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
    }

    private static final class Out {
        private final List<Float> list = new ArrayList<>();

        void op(float code, float... points) {
            list.add(code);
            for (float p : points) list.add(p);
        }

        float[] toArray() {
            float[] a = new float[list.size()];
            for (int i = 0; i < a.length; i++) a[i] = list.get(i);
            return a;
        }
    }

    private static final class Lexer {
        private final String s;
        private int i;

        Lexer(String s) {
            this.s = s;
        }

        private void skip() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') i++;
                else break;
            }
        }

        boolean more() {
            skip();
            return i < s.length();
        }

        boolean isCommand() {
            skip();
            char c = s.charAt(i);
            return Character.isLetter(c) && c != 'e' && c != 'E';
        }

        char command() {
            return s.charAt(i++);
        }

        boolean flag() {
            skip();
            char c = s.charAt(i++);
            if (c != '0' && c != '1') throw new IllegalArgumentException("bad arc flag at " + (i - 1));
            return c == '1';
        }

        float num() {
            skip();
            int start = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false, digits = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') {
                    digits = true;
                    i++;
                } else if (c == '.' && !dot) {
                    dot = true;
                    i++;
                } else {
                    break;
                }
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                i++;
                if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            if (!digits) throw new IllegalArgumentException("number expected at " + start);
            return Float.parseFloat(s.substring(start, i));
        }
    }
}
