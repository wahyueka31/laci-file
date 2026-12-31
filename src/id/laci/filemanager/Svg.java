package id.laci.filemanager;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort SVG renderer for custom hover-button icons.
 * Supports the common icon subset: <path> (M L H V C S Q T A Z, absolute and
 * relative), <rect>, <circle>, <ellipse>, <line>, <polyline>, <polygon>,
 * fill / stroke / stroke-width / opacity attributes and viewBox scaling.
 * Gradients, transforms on groups, text and filters are NOT supported;
 * such files fall back to whatever shapes could be drawn.
 */
public class Svg {
    public static Bitmap render(String svg, int sizePx) {
        float vbX = 0, vbY = 0, vbW = 24, vbH = 24;
        Matcher m = Pattern.compile("viewBox\\s*=\\s*\"([^\"]+)\"").matcher(svg);
        if (m.find()) {
            String[] p = m.group(1).trim().split("[\\s,]+");
            if (p.length == 4) {
                vbX = f(p[0]); vbY = f(p[1]); vbW = f(p[2]); vbH = f(p[3]);
            }
        } else {
            Matcher w = Pattern.compile("\\bwidth\\s*=\\s*\"([0-9.]+)").matcher(svg);
            Matcher h = Pattern.compile("\\bheight\\s*=\\s*\"([0-9.]+)").matcher(svg);
            if (w.find()) vbW = f(w.group(1));
            if (h.find()) vbH = f(h.group(1));
        }
        if (vbW <= 0) vbW = 24;
        if (vbH <= 0) vbH = 24;

        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float scale = Math.min(sizePx / vbW, sizePx / vbH);
        canvas.translate((sizePx - vbW * scale) / 2f, (sizePx - vbH * scale) / 2f);
        canvas.scale(scale, scale);
        canvas.translate(-vbX, -vbY);

        Pattern tag = Pattern.compile("<(path|rect|circle|ellipse|line|polyline|polygon)\\b([^>]*?)/?>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher tm = tag.matcher(svg);
        boolean drew = false;
        while (tm.find()) {
            String kind = tm.group(1).toLowerCase();
            String attrs = tm.group(2);
            Paint fill = paintFor(attrs, true);
            Paint stroke = paintFor(attrs, false);
            Path path = shapePath(kind, attrs);
            if (path == null) continue;
            if (fill != null) { canvas.drawPath(path, fill); drew = true; }
            if (stroke != null) { canvas.drawPath(path, stroke); drew = true; }
        }
        return drew ? bmp : null;
    }

    private static float f(String s) {
        try { return Float.parseFloat(s); } catch (Exception e) { return 0; }
    }

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").matcher(attrs);
        if (m.find()) return m.group(1);
        // style="fill:#fff;stroke:#000"
        Matcher sm = Pattern.compile("style\\s*=\\s*\"([^\"]*)\"").matcher(attrs);
        if (sm.find()) {
            Matcher vm = Pattern.compile(name + "\\s*:\\s*([^;]+)").matcher(sm.group(1));
            if (vm.find()) return vm.group(1).trim();
        }
        return null;
    }

    private static Paint paintFor(String attrs, boolean isFill) {
        String color = attr(attrs, isFill ? "fill" : "stroke");
        if (color == null) {
            if (!isFill) return null;
            color = "#000000"; // SVG default fill
        }
        if (color.equalsIgnoreCase("none") || color.startsWith("url(")) return null;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(isFill ? Paint.Style.FILL : Paint.Style.STROKE);
        p.setColor(parseColor(color));
        String op = attr(attrs, isFill ? "fill-opacity" : "stroke-opacity");
        if (op == null) op = attr(attrs, "opacity");
        if (op != null) {
            try { p.setAlpha(Math.round(255 * Float.parseFloat(op))); } catch (Exception ignored) { }
        }
        if (!isFill) {
            String w = attr(attrs, "stroke-width");
            p.setStrokeWidth(w == null ? 1f : f(w));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        return p;
    }

    private static int parseColor(String c) {
        c = c.trim().toLowerCase();
        try {
            if (c.startsWith("#")) {
                if (c.length() == 4) {
                    return Color.rgb(
                            Integer.parseInt("" + c.charAt(1) + c.charAt(1), 16),
                            Integer.parseInt("" + c.charAt(2) + c.charAt(2), 16),
                            Integer.parseInt("" + c.charAt(3) + c.charAt(3), 16));
                }
                return Color.parseColor(c);
            }
            if (c.startsWith("rgb")) {
                Matcher m = Pattern.compile("(\\d+)\\D+(\\d+)\\D+(\\d+)").matcher(c);
                if (m.find()) return Color.rgb(
                        Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)));
            }
            return Color.parseColor(c);
        } catch (Exception e) {
            return Color.BLACK;
        }
    }

    private static Path shapePath(String kind, String attrs) {
        Path path = new Path();
        try {
            if (kind.equals("path")) {
                String d = attr(attrs, "d");
                if (d == null) return null;
                parsePathData(d, path);
            } else if (kind.equals("rect")) {
                float x = f(attr(attrs, "x")), y = f(attr(attrs, "y"));
                float w = f(attr(attrs, "width")), h = f(attr(attrs, "height"));
                float rx = f(attr(attrs, "rx"));
                path.addRoundRect(new RectF(x, y, x + w, y + h), rx, rx, Path.Direction.CW);
            } else if (kind.equals("circle")) {
                path.addCircle(f(attr(attrs, "cx")), f(attr(attrs, "cy")),
                        f(attr(attrs, "r")), Path.Direction.CW);
            } else if (kind.equals("ellipse")) {
                float cx = f(attr(attrs, "cx")), cy = f(attr(attrs, "cy"));
                float rx = f(attr(attrs, "rx")), ry = f(attr(attrs, "ry"));
                path.addOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW);
            } else if (kind.equals("line")) {
                path.moveTo(f(attr(attrs, "x1")), f(attr(attrs, "y1")));
                path.lineTo(f(attr(attrs, "x2")), f(attr(attrs, "y2")));
            } else { // polyline / polygon
                String pts = attr(attrs, "points");
                if (pts == null) return null;
                List<Float> nums = numbers(pts);
                for (int i = 0; i + 1 < nums.size(); i += 2) {
                    if (i == 0) path.moveTo(nums.get(i), nums.get(i + 1));
                    else path.lineTo(nums.get(i), nums.get(i + 1));
                }
                if (kind.equals("polygon")) path.close();
            }
        } catch (Exception e) {
            return null;
        }
        return path;
    }

    private static List<Float> numbers(String s) {
        List<Float> out = new ArrayList<Float>();
        Matcher m = Pattern.compile("-?\\d*\\.?\\d+(?:e[-+]?\\d+)?").matcher(s);
        while (m.find()) out.add(Float.parseFloat(m.group()));
        return out;
    }

    private static void parsePathData(String d, Path path) {
        List<Object> tokens = new ArrayList<Object>();
        Matcher m = Pattern.compile("[MmLlHhVvCcSsQqTtAaZz]|-?\\d*\\.?\\d+(?:e[-+]?\\d+)?").matcher(d);
        while (m.find()) {
            String t = m.group();
            if (t.length() == 1 && Character.isLetter(t.charAt(0))) tokens.add(t.charAt(0));
            else tokens.add(Float.parseFloat(t));
        }
        float cx = 0, cy = 0, sx = 0, sy = 0, pcx = 0, pcy = 0;
        char cmd = 0, prev = 0;
        int i = 0;
        while (i < tokens.size()) {
            Object tok = tokens.get(i);
            if (tok instanceof Character) {
                cmd = (Character) tok;
                i++;
                if (cmd == 'Z' || cmd == 'z') {
                    path.close(); cx = sx; cy = sy; prev = cmd; continue;
                }
                if (i >= tokens.size()) break;
            }
            boolean rel = Character.isLowerCase(cmd);
            char c = Character.toUpperCase(cmd);
            switch (c) {
                case 'M': {
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x += cx; y += cy; }
                    path.moveTo(x, y); cx = sx = x; cy = sy = y;
                    cmd = rel ? 'l' : 'L';
                    break;
                }
                case 'L': {
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x += cx; y += cy; }
                    path.lineTo(x, y); cx = x; cy = y;
                    break;
                }
                case 'H': {
                    float x = num(tokens, i++);
                    if (rel) x += cx;
                    path.lineTo(x, cy); cx = x;
                    break;
                }
                case 'V': {
                    float y = num(tokens, i++);
                    if (rel) y += cy;
                    path.lineTo(cx, y); cy = y;
                    break;
                }
                case 'C': {
                    float x1 = num(tokens, i++), y1 = num(tokens, i++);
                    float x2 = num(tokens, i++), y2 = num(tokens, i++);
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    pcx = x2; pcy = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = num(tokens, i++), y2 = num(tokens, i++);
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = (prev == 'C' || prev == 'S' || prev == 'c' || prev == 's')
                            ? 2 * cx - pcx : cx;
                    float y1 = (prev == 'C' || prev == 'S' || prev == 'c' || prev == 's')
                            ? 2 * cy - pcy : cy;
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    pcx = x2; pcy = y2; cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = num(tokens, i++), y1 = num(tokens, i++);
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    pcx = x1; pcy = y1; cx = x; cy = y;
                    break;
                }
                case 'T': {
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x += cx; y += cy; }
                    float x1 = (prev == 'Q' || prev == 'T' || prev == 'q' || prev == 't')
                            ? 2 * cx - pcx : cx;
                    float y1 = (prev == 'Q' || prev == 'T' || prev == 'q' || prev == 't')
                            ? 2 * cy - pcy : cy;
                    path.quadTo(x1, y1, x, y);
                    pcx = x1; pcy = y1; cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = num(tokens, i++), ry = num(tokens, i++);
                    num(tokens, i++); // x-axis-rotation (ignored)
                    float large = num(tokens, i++), sweep = num(tokens, i++);
                    float x = num(tokens, i++), y = num(tokens, i++);
                    if (rel) { x += cx; y += cy; }
                    arcTo(path, cx, cy, rx, ry, large != 0, sweep != 0, x, y);
                    cx = x; cy = y;
                    break;
                }
                default:
                    i++;
                    break;
            }
            prev = cmd;
        }
    }

    private static float num(List<Object> tokens, int i) {
        if (i >= tokens.size() || !(tokens.get(i) instanceof Float)) return 0;
        return (Float) tokens.get(i);
    }

    private static void arcTo(Path path, float x1, float y1, float rx, float ry,
                              boolean large, boolean sweep, float x2, float y2) {
        if (rx == 0 || ry == 0) { path.lineTo(x2, y2); return; }
        rx = Math.abs(rx); ry = Math.abs(ry);
        float dx = (x1 - x2) / 2f, dy = (y1 - y2) / 2f;
        float lambda = dx * dx / (rx * rx) + dy * dy / (ry * ry);
        if (lambda > 1) { float s = (float) Math.sqrt(lambda); rx *= s; ry *= s; }
        float sign = (large != sweep) ? 1 : -1;
        float num = rx * rx * ry * ry - rx * rx * dy * dy - ry * ry * dx * dx;
        float den = rx * rx * dy * dy + ry * ry * dx * dx;
        float co = den == 0 ? 0 : sign * (float) Math.sqrt(Math.max(0, num / den));
        float cxp = co * rx * dy / ry, cyp = -co * ry * dx / rx;
        float cx = cxp + (x1 + x2) / 2f, cy = cyp + (y1 + y2) / 2f;
        float start = (float) Math.toDegrees(Math.atan2((y1 - cy) / ry, (x1 - cx) / rx));
        float end = (float) Math.toDegrees(Math.atan2((y2 - cy) / ry, (x2 - cx) / rx));
        float sweepAngle = end - start;
        if (sweep && sweepAngle < 0) sweepAngle += 360;
        if (!sweep && sweepAngle > 0) sweepAngle -= 360;
        path.arcTo(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), start, sweepAngle, false);
    }
}
