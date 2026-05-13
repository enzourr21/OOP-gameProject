package pressurepop;

import java.util.*;

/**
 * Generates and holds the current set of tiles.
 * Handles tile placement (scatter), difficulty-based composition,
 * and the "what should I tap next" query.
 */
public class Board {

    // ── Difficulty config ────────────────────────────────────────────────────
    public enum Diff {
        EASY, MEDIUM, HARD, EXTREME
    }

    public record DiffConfig(
            String label, int scoreBase, float mult,
            int tileCount, float clearBonus, int clearPts) {
    }

    public static final Map<Diff, DiffConfig> CONFIGS = Map.of(
            Diff.EASY, new DiffConfig("Easy", 14, 1.0f, 4, 6f, 80),
            Diff.MEDIUM, new DiffConfig("Medium", 16, 1.5f, 5, 4f, 120),
            Diff.HARD, new DiffConfig("Hard", 24, 2.0f, 6, 2.5f, 180),
            Diff.EXTREME, new DiffConfig("Extreme", 35, 3.0f, 6, 2f, 280));

    // ── Fields ───────────────────────────────────────────────────────────────
    private final List<Tile> tiles = new ArrayList<>();
    private final Random rng = new Random();

    private int boardW = 400, boardH = 480;
    private int boardCount = 0; // how many boards have been generated

    // ── Public API ───────────────────────────────────────────────────────────

    public void setSize(int w, int h) {
        boardW = w;
        boardH = h;
    }

    public List<Tile> getTiles() {
        return tiles;
    }

    /**
     * Clears old tiles and generates a fresh board for the given difficulty.
     */
    public void generate(Diff diff, int score) {
        tiles.clear();
        boardCount++;

        DiffConfig cfg = CONFIGS.get(diff);
        int[] counts = specialCounts(diff, boardCount); // [badCount, mystCount]
        int badCount = counts[0];
        int mystCount = counts[1];
        int sortable = Math.max(2, cfg.tileCount() - badCount - mystCount);

        List<String> vtypes = valueTypes(diff);
        Set<Integer> used = new HashSet<>();

        for (int i = 0; i < sortable; i++) {
            String vtype = pick(vtypes);
            tiles.add(makeSortable(vtype, diff, used));
        }
        for (int i = 0; i < badCount; i++)
            tiles.add(Tile.makeBad());
        for (int i = 0; i < mystCount; i++)
            tiles.add(Tile.makeMystery());

        // Shuffle and scatter positions
        Collections.shuffle(tiles);
        scatterPositions();
    }

    /**
     * Returns the sortable tiles (non-bad, non-mystery, not gone),
     * sorted ascending by value — the first one is the "correct next tap".
     */
    public List<Tile> sortedSortable() {
        return tiles.stream()
                .filter(t -> t.value != Integer.MIN_VALUE && !t.gone)
                .sorted(Comparator.comparingInt(t -> t.value))
                .toList();
    }

    /** True if all sortable tiles have been cleared. */
    public boolean isCleared() {
        return tiles.stream()
                .noneMatch(t -> t.value != Integer.MIN_VALUE && !t.gone);
    }

    /** Returns the tile at screen coords (x,y), or null. */
    public Tile tileAt(int x, int y) {
        // iterate in reverse so top-drawn tile is hit first
        for (int i = tiles.size() - 1; i >= 0; i--) {
            Tile t = tiles.get(i);
            if (!t.gone && t.contains(x, y))
                return t;
        }
        return null;
    }

    // ── Difficulty helpers ───────────────────────────────────────────────────

    public static Diff diffForScore(int score) {
        if (score < 3000)
            return Diff.EASY;
        if (score < 9000)
            return Diff.MEDIUM;
        if (score < 20000)
            return Diff.HARD;
        return Diff.EXTREME;
    }

    private int[] specialCounts(Diff d, int bc) {
        int bad = 0, myst = 0;
        switch (d) {
            case EASY -> {
                if (bc > 0 && bc % 3 == 0)
                    bad = 1;
                if (bc > 0 && bc % 8 == 0)
                    myst = 1;
            }
            case MEDIUM -> {
                // bad added conditionally after vtypes are known — handled in generate()
                if (bc > 0 && bc % 10 == 0)
                    myst = 1;
            }
            case HARD -> {
                bad = 1 + (rng.nextFloat() < .3f ? 1 : 0);
                if (bc > 0 && bc % 12 == 0)
                    myst = 1;
            }
            case EXTREME -> {
                bad = 2 + (rng.nextFloat() < .5f ? 1 : 0);
                if (bc > 0 && bc % 15 == 0)
                    myst = 1;
            }
        }
        return new int[] { bad, myst };
    }

    private List<String> valueTypes(Diff d) {
        List<String> types = new ArrayList<>();
        switch (d) {
            case EASY -> {
                types.add("integer");
                if (rng.nextFloat() < .25f)
                    types.add("dice");
            }
            case MEDIUM -> {
                types.add("integer");
                types.add("dice");
                if (rng.nextFloat() < .4f)
                    types.add(rng.nextFloat() < .5f ? "roman" : "greek");
            }
            case HARD -> {
                types.add("integer");
                types.add("dice");
                types.add(rng.nextFloat() < .5f ? "roman" : "greek");
                if (rng.nextFloat() < .3f && !types.contains("greek"))
                    types.add("greek");
            }
            case EXTREME -> {
                types.add("integer");
                types.add("dice");
                types.add("roman");
                types.add("greek");
            }
        }
        return types;
    }

    // ── Tile factory ─────────────────────────────────────────────────────────

    private Tile makeSortable(String vtype, Diff diff, Set<Integer> used) {
        return switch (vtype) {
            case "dice" -> makeDice(used);
            case "roman" -> makeRoman(used);
            case "greek" -> makeGreek(used);
            default -> makeInteger(diff, used);
        };
    }

    private Tile makeInteger(Diff diff, Set<Integer> used) {
        boolean neg = (diff == Diff.HARD && rng.nextFloat() < .25f)
                || (diff == Diff.EXTREME && rng.nextFloat() < .35f);
        int val;
        do {
            val = neg ? -(rng.nextInt(99) + 1) : rng.nextInt(97) + 3;
        } while (used.contains(val));
        used.add(val);
        return Tile.makeInteger(val);
    }

    private Tile makeDice(Set<Integer> used) {
        int val;
        do {
            val = rng.nextInt(6) + 1;
        } while (used.contains(val));
        used.add(val);
        return Tile.makeDice(val);
    }

    private Tile makeRoman(Set<Integer> used) {
        int val;
        do {
            val = rng.nextInt(100) + 1;
        } while (used.contains(val));
        used.add(val);
        return Tile.makeRoman(val);
    }

    private Tile makeGreek(Set<Integer> used) {
        int val;
        do {
            val = rng.nextInt(10) + 1;
        } while (used.contains(val));
        used.add(val);
        return Tile.makeGreek(val);
    }

    private <T> T pick(List<T> list) {
        return list.get(rng.nextInt(list.size()));
    }

    // ── Scatter placement ────────────────────────────────────────────────────
    // Best-of-N random placement — same algorithm as the JS version

    private void scatterPositions() {
        int pad = 66;
        int n = tiles.size();
        List<int[]> placed = new ArrayList<>();

        for (Tile tile : tiles) {
            int bestX = 0, bestY = 0;
            double bestDist = -1;
            for (int attempt = 0; attempt < 260; attempt++) {
                int x = pad + rng.nextInt(Math.max(1, boardW - pad * 2));
                int y = pad + rng.nextInt(Math.max(1, boardH - pad * 2));
                double minD = placed.isEmpty() ? 999 : Double.MAX_VALUE;
                for (int[] p : placed) {
                    double dx = p[0] - x, dy = p[1] - y;
                    minD = Math.min(minD, Math.sqrt(dx * dx + dy * dy));
                }
                if (minD > bestDist) {
                    bestDist = minD;
                    bestX = x;
                    bestY = y;
                }
                if (minD > Tile.SIZE * 2.1)
                    break;
            }
            tile.cx = bestX;
            tile.cy = bestY;
            placed.add(new int[] { bestX, bestY });
        }
    }
}