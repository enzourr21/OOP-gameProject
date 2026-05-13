package pressurepop;

import java.awt.*;
import java.awt.geom.GeneralPath;

/**
 * Represents a single hexagonal tile on the board.
 * Each tile has a type, a numeric value (for sorting), display text,
 * a color, and a screen position (cx, cy = center x/y).
 */
public class Tile {

    // ── Tile types ───────────────────────────────────────────────────────────
    public enum Type {
        INTEGER, DICE, ROMAN, GREEK, BAD, MYSTERY
    }

    // ── Constants ────────────────────────────────────────────────────────────
    public static final int SIZE = 54; // radius from center to flat edge (hex "radius")

    // Colors per type
    static final Color[] INT_COLORS = { new Color(0x3cb54a), new Color(0xc0392b),
            new Color(0x1a7abf), new Color(0x8e6bbf) };
    static final Color DICE_COLOR = new Color(0x2196f3);
    static final Color ROMAN_COLOR = new Color(0xe07820);
    static final Color GREEK_COLOR = new Color(0x17a589);
    static final Color BAD_COLOR = new Color(0xe74c3c);
    static final Color MYST_COLOR = new Color(0x9b59b6);

    static final String[] GREEK_NAMES = {
            "Mono", "Di", "Tri", "Tetra", "Penta", "Hexa", "Hepta", "Octa", "Nona", "Deca"
    };

    // ── Fields ───────────────────────────────────────────────────────────────
    public final Type type;
    public final int value; // numeric value used for sort order
    public final String display; // text shown on tile (null = use dice dots)
    public final Color color;

    public int cx, cy; // center position on board
    public boolean gone = false; // vanished from board
    public boolean shaking = false;

    // Animation state for pop-out
    public boolean animating = false;
    public float animScale = 1f; // shrinks 1→0 on removal
    public long animStart = 0;
    static final int ANIM_DURATION = 220; // ms

    // ── Constructor ──────────────────────────────────────────────────────────
    public Tile(Type type, int value, String display, Color color) {
        this.type = type;
        this.value = value;
        this.display = display;
        this.color = color;
    }

    // ── Factory methods ──────────────────────────────────────────────────────

    public static Tile makeInteger(int val) {
        Color c = INT_COLORS[Math.abs(val) % INT_COLORS.length];
        return new Tile(Type.INTEGER, val, String.valueOf(val), c);
    }

    public static Tile makeDice(int val) {
        // display is null — we'll draw dots manually
        return new Tile(Type.DICE, val, null, DICE_COLOR);
    }

    public static Tile makeRoman(int val) {
        return new Tile(Type.ROMAN, val, toRoman(val), ROMAN_COLOR);
    }

    public static Tile makeGreek(int val) {
        return new Tile(Type.GREEK, val, GREEK_NAMES[val - 1], GREEK_COLOR);
    }

    public static Tile makeBad() {
        return new Tile(Type.BAD, Integer.MIN_VALUE, "!", BAD_COLOR);
    }

    public static Tile makeMystery() {
        return new Tile(Type.MYSTERY, Integer.MIN_VALUE, "?", MYST_COLOR);
    }

    // ── Roman numeral converter ───────────────────────────────────────────────
    public static String toRoman(int n) {
        int[] vals = { 100, 90, 50, 40, 10, 9, 5, 4, 1 };
        String[] syms = { "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I" };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vals.length; i++) {
            while (n >= vals[i]) {
                sb.append(syms[i]);
                n -= vals[i];
            }
        }
        return sb.toString();
    }

    // ── Geometry ─────────────────────────────────────────────────────────────

    /**
     * Returns the 6 corner points of this flat-top hexagon centered at (cx, cy),
     * scaled by `scale` (used for pop-out animation).
     */
    public int[] hexPoints(float scale) {
        int r = (int) (SIZE * scale);
        // flat-top hex: angles 0,60,120,180,240,300 degrees
        int[] xs = new int[6], ys = new int[6];
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(60 * i);
            xs[i] = cx + (int) (r * Math.cos(angle));
            ys[i] = cy + (int) (r * Math.sin(angle));
        }
        return interleave(xs, ys);
    }

    // Returns true if point (px,py) is inside this hex
    public boolean contains(int px, int py) {
        if (gone && !animating)
            return false;
        // Use bounding circle for quick reject, then polygon test
        int dx = px - cx, dy = py - cy;
        if (dx * dx + dy * dy > SIZE * SIZE)
            return false;
        // Point-in-polygon (ray casting)
        int[] pts = hexPoints(1f);
        int[] xs = new int[6], ys = new int[6];
        for (int i = 0; i < 6; i++) {
            xs[i] = pts[i * 2];
            ys[i] = pts[i * 2 + 1];
        }
        return pointInPolygon(px, py, xs, ys);
    }

    private boolean pointInPolygon(int px, int py, int[] xs, int[] ys) {
        boolean inside = false;
        int n = xs.length;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            if (((ys[i] > py) != (ys[j] > py)) &&
                    (px < (xs[j] - xs[i]) * (py - ys[i]) / (double) (ys[j] - ys[i]) + xs[i])) {
                inside = !inside;
            }
        }
        return inside;
    }

    // Convenience: interleave two int arrays into [x0,y0,x1,y1,...]
    private static int[] interleave(int[] xs, int[] ys) {
        int[] out = new int[xs.length * 2];
        for (int i = 0; i < xs.length; i++) {
            out[i * 2] = xs[i];
            out[i * 2 + 1] = ys[i];
        }
        return out;
    }

    // Separate xPoints / yPoints for Polygon drawing
    public int[] xPoints(float scale) {
        int r = (int) (SIZE * scale);
        int[] xs = new int[6];
        for (int i = 0; i < 6; i++)
            xs[i] = cx + (int) (r * Math.cos(Math.toRadians(60 * i)));
        return xs;
    }

    public int[] yPoints(float scale) {
        int r = (int) (SIZE * scale);
        int[] ys = new int[6];
        for (int i = 0; i < 6; i++)
            ys[i] = cy + (int) (r * Math.sin(Math.toRadians(60 * i)));
        return ys;
    }

    // ── Dice dot pattern ─────────────────────────────────────────────────────
    // Returns list of (row, col) pairs for dots — same as the JS version
    private static final int[][][] DICE_PATTERNS = {
            {}, // 0 (unused)
            { { 1, 1 } }, // 1
            { { 0, 0 }, { 2, 2 } }, // 2
            { { 0, 0 }, { 1, 1 }, { 2, 2 } }, // 3
            { { 0, 0 }, { 0, 2 }, { 2, 0 }, { 2, 2 } }, // 4
            { { 0, 0 }, { 0, 2 }, { 1, 1 }, { 2, 0 }, { 2, 2 } }, // 5
            { { 0, 0 }, { 0, 2 }, { 1, 0 }, { 1, 2 }, { 2, 0 }, { 2, 2 } } // 6
    };

    public int[][] diceDots() {
        return DICE_PATTERNS[value];
    }
}