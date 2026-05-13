package pressurepop;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/**
 * The main Swing panel. Handles:
 * - Rendering all screens (start, game, end) via paintComponent()
 * - Mouse input
 * - The game timer (javax.swing.Timer fires every 16ms → ~60fps repaint,
 * and every 1000ms we decrement timeLeft)
 * - All game-state transitions
 */
public class GamePanel extends JPanel implements MouseListener {

    // ── Screens ──────────────────────────────────────────────────────────────
    enum Screen {
        START, GAME, PAUSED, END
    }

    private Screen screen = Screen.START;

    // ── Game state ───────────────────────────────────────────────────────────
    private int score = 0;
    private int timeLeft = 70;
    private int streak = 0;

    private final Board board = new Board();
    private final BuffManager buffs = new BuffManager();

    // Timer: fires every 16ms for smooth animation; we count real ms for 1-second
    // ticks
    private final javax.swing.Timer repaintTimer;
    private long lastSecondAt = 0; // System.currentTimeMillis() of last second tick

    // ── Toast notification ───────────────────────────────────────────────────
    private String toastText = "";
    private String toastType = "good"; // "good" | "bad" | "mystery"
    private long toastUntil = 0; // hide after this timestamp

    // ── Streak flash ─────────────────────────────────────────────────────────
    private String streakText = "";
    private long streakUntil = 0;

    // ── Shake animation ──────────────────────────────────────────────────────
    private Tile shakeTile = null;
    private long shakeUntil = 0;
    private int shakeOffsetX = 0;

    // ── Fonts ─────────────────────────────────────────────────────────────────
    private Font fontTitle, fontHUD, fontTile, fontTileSm, fontTileMd, fontBig;

    // ── Colors ───────────────────────────────────────────────────────────────
    private static final Color BG_DARK = new Color(0x0f2519);
    private static final Color BG_BOARD = new Color(0x1a3a2a);
    private static final Color GOLD = new Color(0xf0c040);
    private static final Color TEXT_DIM = new Color(255, 255, 255, 120);
    private static final Color OVERLAY_BG = new Color(0, 0, 0, 180);

    // HUD layout constants
    private static final int HUD_H = 54;
    private static final int PAD = 16;

    // ── Clickable regions (computed each paint) ───────────────────────────────
    private Rectangle btnPlay;
    private Rectangle btnResume, btnExit;
    private Rectangle btnPlayAgain, btnMenu;

    // ── Mystery effects ──────────────────────────────────────────────────────
    private static final String[] MYSTERY_DESCS = {
            "+10 seconds!", "+15 seconds!", "2× score 8s!",
            "3× score 5s!", "Timer frozen 5s!", "+25 bonus pts!",
            "+50 bonus pts!", "Fresh board!"
    };

    // ── Constructor ──────────────────────────────────────────────────────────
    public GamePanel() {
        setBackground(BG_BOARD);
        setPreferredSize(new Dimension(420, 780));
        addMouseListener(this);
        initFonts();

        // ~60fps repaint loop
        repaintTimer = new javax.swing.Timer(16, e -> {
            updateAnimations();
            if (screen == Screen.GAME)
                checkSecondTick();
            repaint();
        });
        repaintTimer.start();
    }

    private void initFonts() {
        // Derive from Dialog (always available in JVM) — bold, clean
        Font base = new Font("Dialog", Font.BOLD, 12);
        fontTitle = base.deriveFont(Font.BOLD, 36f);
        fontBig = base.deriveFont(Font.BOLD, 28f);
        fontHUD = base.deriveFont(Font.BOLD, 18f);
        fontTile = base.deriveFont(Font.BOLD, 24f);
        fontTileMd = base.deriveFont(Font.BOLD, 18f);
        fontTileSm = base.deriveFont(Font.BOLD, 14f);
    }

    // ── Timer tick ───────────────────────────────────────────────────────────
    private void checkSecondTick() {
        if (buffs.timerFrozen())
            return;
        long now = System.currentTimeMillis();
        if (lastSecondAt == 0) {
            lastSecondAt = now;
            return;
        }
        if (now - lastSecondAt >= 1000) {
            lastSecondAt += 1000;
            timeLeft--;
            if (timeLeft <= 0) {
                timeLeft = 0;
                endGame();
            }
        }
    }

    // ── Animation updates ────────────────────────────────────────────────────
    private void updateAnimations() {
        long now = System.currentTimeMillis();

        List<Tile> snapshot = new ArrayList<>(board.getTiles());
        for (Tile t : snapshot) {
            if (t.animating) {
                float progress = (float) (now - t.animStart) / Tile.ANIM_DURATION;
                if (progress >= 1f) {
                    t.animating = false;
                    t.gone = true;
                    t.animScale = 0f;
                } else {
                    // Ease-out scale: 1 → 0 with a slight overshoot at 0.55
                    if (progress < 0.55f) {
                        t.animScale = 1f + 0.2f * (progress / 0.55f); // grow briefly
                    } else {
                        t.animScale = 1.2f * (1f - (progress - 0.55f) / 0.45f); // shrink to 0
                    }
                }
            }
        }

        // Shake animation
        if (shakeTile != null && now < shakeUntil) {
            long elapsed = now - (shakeUntil - 320);
            double phase = (elapsed / 320.0) * Math.PI * 4;
            shakeOffsetX = (int) (8 * Math.sin(phase) * (1 - elapsed / 320.0));
        } else {
            shakeTile = null;
            shakeOffsetX = 0;
        }
    }

    private void startVanish(Tile t) {
        t.animating = true;
        t.animStart = System.currentTimeMillis();
        t.animScale = 1f;
    }

    // ── Paint ────────────────────────────────────────────────────────────────
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int W = getWidth(), H = getHeight();

        switch (screen) {
            case START -> drawStart(g, W, H);
            case GAME -> drawGame(g, W, H);
            case PAUSED -> {
                drawGame(g, W, H);
                drawPauseOverlay(g, W, H);
            }
            case END -> drawEnd(g, W, H);
        }
    }

    // ── START SCREEN ─────────────────────────────────────────────────────────
    private void drawStart(Graphics2D g, int W, int H) {
        g.setColor(BG_BOARD);
        g.fillRect(0, 0, W, H);

        int cy = 80;

        // Title
        g.setFont(fontTitle);
        String t1 = "Pressure ", t2 = "Pop";
        int tw1 = g.getFontMetrics().stringWidth(t1);
        int tw2 = g.getFontMetrics().stringWidth(t2);
        int tx = (W - tw1 - tw2) / 2;
        g.setColor(Color.WHITE);
        g.drawString(t1, tx, cy);
        g.setColor(GOLD);
        g.drawString(t2, tx + tw1, cy);

        // Subtitle
        cy += 28;
        g.setFont(fontHUD.deriveFont(13f));
        g.setColor(TEXT_DIM);
        drawCenteredString(g, "Tap tiles smallest to largest.", W, cy);
        cy += 18;
        drawCenteredString(g, "Clear the board for bonus time!", W, cy);
        cy += 30;

        // Legend grid (2 columns)
        Object[][] legend = {
                { "42", new Color(0x3cb54a), "Integer", "A plain number" },
                { "⚄", new Color(0x2196f3), "Dice", "Count the dots" },
                { "VII", new Color(0xe07820), "Roman", "Roman numerals" },
                { "Tri", new Color(0x17a589), "Greek", "Greek prefix 1-10" },
                { "!", new Color(0xe74c3c), "Bad tile", "Steals your time" },
                { "?", new Color(0x9b59b6), "Mystery", "A random buff" },
        };
        int cols = 2, cellW = (W - PAD * 3) / cols, cellH = 54, rows = legend.length / cols;
        for (int i = 0; i < legend.length; i++) {
            int col = i % cols, row = i / cols;
            int lx = PAD + col * (cellW + PAD);
            int ly = cy + row * (cellH + 8);
            drawLegendItem(g, lx, ly, cellW, cellH, legend[i]);
        }
        cy += rows * (cellH + 8) + 24;

        // Play button
        int bw = 180, bh = 46;
        int bx = (W - bw) / 2;
        btnPlay = new Rectangle(bx, cy, bw, bh);
        drawRoundButton(g, btnPlay, new Color(0x3cb54a), "Play", Color.WHITE, fontBig);
    }

    private void drawLegendItem(Graphics2D g, int x, int y, int w, int h, Object[] data) {
        // Background card
        g.setColor(new Color(255, 255, 255, 18));
        g.fillRoundRect(x, y, w, h, 14, 14);
        g.setColor(new Color(255, 255, 255, 30));
        g.drawRoundRect(x, y, w, h, 14, 14);

        // Mini hex
        int hx = x + 24, hy = y + h / 2;
        drawMiniHex(g, hx, hy, 18, (Color) data[1], (String) data[0]);

        // Text
        g.setFont(fontHUD.deriveFont(Font.BOLD, 12f));
        g.setColor(Color.WHITE);
        g.drawString((String) data[2], x + 50, y + h / 2 - 4);
        g.setFont(fontHUD.deriveFont(10f));
        g.setColor(TEXT_DIM);
        g.drawString((String) data[3], x + 50, y + h / 2 + 12);
    }

    private void drawMiniHex(Graphics2D g, int cx, int cy, int r, Color fill, String label) {
        int[] xs = new int[6], ys = new int[6];
        for (int i = 0; i < 6; i++) {
            xs[i] = cx + (int) (r * Math.cos(Math.toRadians(60 * i)));
            ys[i] = cy + (int) (r * Math.sin(Math.toRadians(60 * i)));
        }
        g.setColor(fill);
        g.fillPolygon(xs, ys, 6);
        g.setFont(fontHUD.deriveFont(Font.BOLD, 10f));
        g.setColor(Color.WHITE);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, cx - fm.stringWidth(label) / 2, cy + fm.getAscent() / 2 - 1);
    }

    // ── GAME SCREEN ──────────────────────────────────────────────────────────
    private void drawGame(Graphics2D g, int W, int H) {
        // HUD bar
        g.setColor(BG_DARK);
        g.fillRect(0, 0, W, HUD_H);
        drawHUD(g, W);

        // Board background
        g.setColor(BG_BOARD);
        g.fillRect(0, HUD_H, W, H - HUD_H);

        // Tiles — do NOT call board.setSize() here; size is set before generate()
        for (Tile t : board.getTiles()) {
            if (t.gone && !t.animating)
                continue;
            drawTile(g, t);
        }

        // Toast
        if (System.currentTimeMillis() < toastUntil)
            drawToast(g, W);

        // Streak flash
        if (System.currentTimeMillis() < streakUntil)
            drawStreakFlash(g, W);
    }

    private void drawHUD(Graphics2D g, int W) {
        int midY = HUD_H / 2;

        // Timer
        g.setFont(fontHUD);
        String timeStr = String.format("%02d:%02d", timeLeft / 60, timeLeft % 60);
        Color timeCol = timeLeft <= 10 ? Color.RED : GOLD;
        g.setColor(timeCol);
        g.drawString(timeStr, PAD + 80, midY + 7);

        // Score
        g.setColor(new Color(255, 255, 255, 120));
        g.setFont(fontHUD.deriveFont(12f));
        g.drawString("Score", PAD + 148, midY);
        g.setFont(fontHUD);
        g.setColor(Color.WHITE);
        g.drawString(String.valueOf(score), PAD + 148, midY + 16);

        // Diff badge (right side)
        Board.Diff diff = Board.diffForScore(score);
        Board.DiffConfig c = Board.CONFIGS.get(diff);
        Color diffColor = diffColor(diff);
        drawPill(g, W - PAD - 70, midY - 10, 68, 20, diffColor, c.label(), Color.WHITE,
                fontHUD.deriveFont(Font.BOLD, 11f));

        // Buff tags
        String buffStr = buffs.statusText();
        if (!buffStr.isEmpty()) {
            g.setFont(fontHUD.deriveFont(Font.BOLD, 11f));
            g.setColor(GOLD);
            g.drawString(buffStr, W - PAD - 110, midY + 18);
        }

        // Pause button (left)
        g.setColor(new Color(255, 255, 255, 40));
        g.fillOval(PAD, midY - 14, 28, 28);
        g.setColor(new Color(255, 255, 255, 120));
        g.drawOval(PAD, midY - 14, 28, 28);
        g.setFont(fontHUD.deriveFont(14f));
        g.setColor(Color.WHITE);
        drawCenteredString(g, "⏸", PAD + 28 / 2 + (screen == Screen.PAUSED ? 1 : 0), PAD + 28 / 2 + 6, 28, 0);

        // Help button
        g.setColor(new Color(255, 255, 255, 40));
        g.fillOval(PAD + 34, midY - 14, 28, 28);
        g.setColor(new Color(255, 255, 255, 120));
        g.drawOval(PAD + 34, midY - 14, 28, 28);
        g.setFont(fontHUD.deriveFont(14f));
        g.setColor(Color.WHITE);
        drawCenteredString(g, "?", PAD + 34 + 14, midY + 5, 0, 0);
    }

    private void drawTile(Graphics2D g, Tile t) {
        float scale = t.animating ? t.animScale : 1f;
        if (scale <= 0)
            return;

        // Shake offset
        int ox = (t == shakeTile) ? shakeOffsetX : 0;

        AffineTransform saved = g.getTransform();
        if (ox != 0)
            g.translate(ox, 0);

        // Tile center in screen space (tile coords are relative to board area)
        int tx = t.cx;
        int ty = t.cy + HUD_H;

        // Hex fill
        int[] xs = scaleHexX(tx, ty, scale);
        int[] ys = scaleHexY(tx, ty, scale);
        g.setColor(t.color);
        g.fillPolygon(xs, ys, 6);

        // Sheen overlay
        g.setColor(new Color(255, 255, 255, 38));
        g.fillPolygon(xs, ys, 6);
        // Re-fill center slightly smaller to trim sheen to top edge only
        int shrinkR = (int) (Tile.SIZE * scale * 0.78f);
        int[] sxs = hexXY(tx, ty, shrinkR, true);
        int[] sys = hexXY(tx, ty, shrinkR, false);
        g.setColor(t.color);
        g.fillPolygon(sxs, sys, 6);

        // Content
        if (t.type == Tile.Type.DICE) {
            drawDiceDots(g, tx, ty, scale, t);
        } else {
            String label = t.display != null ? t.display : "?";
            Font f = chooseTileFont(label);
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            int lx = tx - fm.stringWidth(label) / 2;
            int ly = ty + fm.getAscent() / 2 - 2;
            g.setColor(new Color(0, 0, 0, 80));
            g.drawString(label, lx + 1, ly + 2);
            g.setColor(Color.WHITE);
            g.drawString(label, lx, ly);
        }

        g.setTransform(saved);
    }

    private Font chooseTileFont(String label) {
        int len = label.length();
        if (len >= 5)
            return fontTileSm;
        if (len >= 3)
            return fontTileMd;
        return fontTile;
    }

    private void drawDiceDots(Graphics2D g, int cx, int cy, float scale, Tile t) {
        int[][] dots = t.diceDots();
        int dotSize = (int) (9 * scale);
        int dotSpacing = (int) (14 * scale);
        int gridStart = dotSpacing * -1; // offset from center

        for (int[] dot : dots) {
            int row = dot[0], col = dot[1];
            int dx = cx + (col - 1) * dotSpacing - dotSize / 2;
            int dy = cy + (row - 1) * dotSpacing - dotSize / 2;
            g.setColor(new Color(0, 0, 0, 60));
            g.fillOval(dx + 1, dy + 2, dotSize, dotSize);
            g.setColor(Color.WHITE);
            g.fillOval(dx, dy, dotSize, dotSize);
        }
    }

    // ── PAUSE OVERLAY ────────────────────────────────────────────────────────
    private void drawPauseOverlay(Graphics2D g, int W, int H) {
        g.setColor(OVERLAY_BG);
        g.fillRect(0, 0, W, H);

        int cy = H / 2 - 60;
        g.setFont(fontBig.deriveFont(28f));
        g.setColor(Color.WHITE);
        drawCenteredString(g, "Paused", W, cy);
        cy += 44;

        int bw = 180, bh = 44;
        int bx = (W - bw) / 2;
        btnResume = new Rectangle(bx, cy, bw, bh);
        drawRoundButton(g, btnResume, new Color(0x3cb54a), "Resume", Color.WHITE, fontHUD);
        cy += bh + 12;

        btnExit = new Rectangle(bx, cy, bw, bh);
        drawRoundButton(g, btnExit, new Color(255, 255, 255, 0), "Exit to Menu",
                new Color(255, 255, 255, 140), fontHUD.deriveFont(14f), true);
    }

    // ── END SCREEN ───────────────────────────────────────────────────────────
    private void drawEnd(Graphics2D g, int W, int H) {
        g.setColor(BG_BOARD);
        g.fillRect(0, 0, W, H);

        int cy = H / 2 - 140;
        Board.Diff diff = Board.diffForScore(score);
        int idx = diff == Board.Diff.EASY ? 0 : diff == Board.Diff.MEDIUM ? 1 : diff == Board.Diff.HARD ? 2 : 3;
        String[] titles = { "Time's Up!", "Nice Run!", "Impressive!", "EXTREME!" };
        String[] msgs = { "Keep going — reach Medium!", "Push for Hard next!", "Chase Extreme!", "Legendary!" };

        g.setFont(fontBig.deriveFont(26f));
        g.setColor(Color.WHITE);
        drawCenteredString(g, titles[idx], W, cy);
        cy += 36;

        g.setFont(fontTitle.deriveFont(56f));
        g.setColor(new Color(0x2ecc71));
        drawCenteredString(g, String.valueOf(score), W, cy);
        cy += 20;

        g.setFont(fontHUD.deriveFont(13f));
        g.setColor(TEXT_DIM);
        drawCenteredString(g, msgs[idx], W, cy);
        cy += 32;

        // Progress bar
        int barW = W - PAD * 4, barH = 8, barX = PAD * 2, barY = cy;
        String[] labels = { "Easy", "Medium", "Hard", "Extreme" };
        g.setFont(fontHUD.deriveFont(10f));
        g.setColor(TEXT_DIM);
        for (int i = 0; i < 4; i++) {
            int lx = barX + i * barW / 3;
            g.drawString(labels[i], lx, barY - 4);
        }
        g.setColor(new Color(255, 255, 255, 30));
        g.fillRoundRect(barX, barY, barW, barH, barH, barH);
        Color[] diffColors = { new Color(0x3cb54a), new Color(0xe07820), new Color(0xe74c3c), new Color(0x9b59b6) };
        float pct = Math.min(1f, score / 20000f);
        g.setColor(diffColors[idx]);
        g.fillRoundRect(barX, barY, (int) (barW * pct), barH, barH, barH);
        cy += barH + 28;

        int bw = 200, bh = 44, bx = (W - bw) / 2;
        btnPlayAgain = new Rectangle(bx, cy, bw, bh);
        drawRoundButton(g, btnPlayAgain, new Color(0x2ecc71), "Play Again", Color.WHITE, fontHUD);
        cy += bh + 10;

        btnMenu = new Rectangle(bx, cy, bw, bh);
        drawRoundButton(g, btnMenu, new Color(255, 255, 255, 0), "Main Menu",
                new Color(255, 255, 255, 140), fontHUD.deriveFont(14f), true);
    }

    // ── Toast / streak ────────────────────────────────────────────────────────
    private void drawToast(Graphics2D g, int W) {
        Color bg = switch (toastType) {
            case "bad" -> new Color(0xe74c3c);
            case "mystery" -> GOLD;
            default -> new Color(0x2ecc71);
        };
        Color fg = toastType.equals("mystery") ? new Color(0x3a2500) : Color.WHITE;
        g.setFont(fontHUD.deriveFont(Font.BOLD, 13f));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(toastText) + 28;
        int th = 30;
        int tx = (W - tw) / 2, ty = HUD_H + 10;
        g.setColor(bg);
        g.fillRoundRect(tx, ty, tw, th, th, th);
        g.setColor(fg);
        g.drawString(toastText, tx + 14, ty + th / 2 + fm.getAscent() / 2 - 2);
    }

    private void drawStreakFlash(Graphics2D g, int W) {
        g.setFont(fontHUD.deriveFont(Font.BOLD, 18f));
        g.setColor(GOLD);
        FontMetrics fm = g.getFontMetrics();
        int tx = (W - fm.stringWidth(streakText)) / 2;
        g.drawString(streakText, tx, HUD_H + 80);
    }

    // ── Draw helpers ─────────────────────────────────────────────────────────
    private void drawRoundButton(Graphics2D g, Rectangle r, Color bg, String label, Color fg, Font f) {
        drawRoundButton(g, r, bg, label, fg, f, false);
    }

    private void drawRoundButton(Graphics2D g, Rectangle r, Color bg, String label, Color fg, Font f, boolean outline) {
        if (outline) {
            g.setColor(new Color(255, 255, 255, 50));
            g.drawRoundRect(r.x, r.y, r.width, r.height, r.height, r.height);
        } else {
            g.setColor(bg);
            g.fillRoundRect(r.x, r.y, r.width, r.height, r.height, r.height);
        }
        g.setFont(f);
        g.setColor(fg);
        FontMetrics fm = g.getFontMetrics();
        int tx = r.x + (r.width - fm.stringWidth(label)) / 2;
        int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
        g.drawString(label, tx, ty);
    }

    private void drawCenteredString(Graphics2D g, String s, int W, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void drawCenteredString(Graphics2D g, String s, int cx, int cy, int w, int h) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, cx - fm.stringWidth(s) / 2, cy + fm.getAscent() / 2 - 1);
    }

    private void drawPill(Graphics2D g, int x, int y, int w, int h, Color bg, String label, Color fg, Font f) {
        g.setColor(bg);
        g.fillRoundRect(x, y, w, h, h, h);
        g.setFont(f);
        g.setColor(fg);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(label, x + (w - fm.stringWidth(label)) / 2, y + (h + fm.getAscent() - fm.getDescent()) / 2);
    }

    // Hex polygon helpers — returns x-points or y-points for a hex centered at
    // (cx,cy)
    private int[] scaleHexX(int cx, int cy, float scale) {
        return hexXY(cx, cy, (int) (Tile.SIZE * scale), true);
    }

    private int[] scaleHexY(int cx, int cy, float scale) {
        return hexXY(cx, cy, (int) (Tile.SIZE * scale), false);
    }

    private int[] hexXY(int cx, int cy, int r, boolean returnX) {
        int[] arr = new int[6];
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(60 * i);
            arr[i] = returnX ? cx + (int) (r * Math.cos(a)) : cy + (int) (r * Math.sin(a));
        }
        return arr;
    }

    private Color diffColor(Board.Diff d) {
        return switch (d) {
            case EASY -> new Color(0x3cb54a);
            case MEDIUM -> new Color(0xe07820);
            case HARD -> new Color(0xe74c3c);
            case EXTREME -> new Color(0x9b59b6);
        };
    }

    // ── Game logic ───────────────────────────────────────────────────────────
    private void startGame() {
        score = 0;
        timeLeft = 70;
        streak = 0;
        buffs.clear();
        lastSecondAt = System.currentTimeMillis();
        screen = Screen.GAME;
        // Use getWidth/getHeight directly — panel is already visible and sized
        int bw = getWidth();
        int bh = getHeight() - HUD_H;
        // Fallback to preferred size if panel not yet laid out
        if (bw <= 0)
            bw = 420;
        if (bh <= 0)
            bh = 780 - HUD_H;
        board.setSize(bw, bh);
        board.generate(Board.Diff.EASY, score);
    }

    private void endGame() {
        screen = Screen.END;
    }

    private void tapTile(Tile t) {
        Board.Diff diff = Board.diffForScore(score);
        Board.DiffConfig cfg = Board.CONFIGS.get(diff);

        if (t.type == Tile.Type.BAD) {
            int pen = diff == Board.Diff.EXTREME ? 12 : diff == Board.Diff.HARD ? 10 : 8;
            timeLeft = Math.max(0, timeLeft - pen);
            showToast("-" + pen + "s ouch!", "bad");
            startVanish(t);
            streak = 0;
            return;
        }

        if (t.type == Tile.Type.MYSTERY) {
            applyMystery();
            startVanish(t);
            return;
        }

        // Sortable tile
        List<Tile> sorted = board.getTiles().stream()
                .filter(ti -> ti.value != Integer.MIN_VALUE && !ti.gone && !ti.animating)
                .sorted(java.util.Comparator.comparingInt(ti -> ti.value))
                .toList();
        if (sorted.isEmpty())
            return;

        if (t == sorted.get(0)) {
            streak++;
            int mult = buffs.scoreMult();
            int strBonus = streak > 2 ? (streak - 2) * 4 : 0;
            int pts = Math.round(cfg.scoreBase() * cfg.mult() * mult) + strBonus;
            score += pts;
            showToast(streak >= 3 ? "×" + streak + " streak! +" + pts : "+" + pts, "good");
            startVanish(t);
            if (streak >= 3)
                flashStreak("×" + streak + "!");

            if (sorted.size() == 1) {
                for (Tile remaining : board.getTiles()) {
                    if (!remaining.gone)
                        startVanish(remaining);
                }
                Board.Diff newDiff = Board.diffForScore(score);
                Board.DiffConfig ncfg = Board.CONFIGS.get(newDiff);
                int bonusPts = ncfg.clearPts();
                float bonusT = ncfg.clearBonus();
                score += bonusPts;
                timeLeft = (int) Math.min(timeLeft + bonusT, 999);
                showToast("Board clear! +" + bonusPts + "pts +" + (int) bonusT + "s", "mystery");
                javax.swing.Timer regen = new javax.swing.Timer(16, null);
                regen.addActionListener(re -> {
                    boolean allGone = board.getTiles().stream().allMatch(ti -> ti.gone);
                    if (allGone) {
                        regen.stop();
                        int rbw = getWidth();
                        int rbh = getHeight() - HUD_H;
                        if (rbw <= 0)
                            rbw = 420;
                        if (rbh <= 0)
                            rbh = 780 - HUD_H;
                        board.setSize(rbw, rbh);
                        board.generate(Board.diffForScore(score), score);
                        lastSecondAt = System.currentTimeMillis();
                    }
                });
                regen.start();
            }

        } else {
            // ✗ Wrong order
            streak = 0;
            int pen = diff == Board.Diff.EXTREME ? 5 : diff == Board.Diff.HARD ? 4 : 3;
            timeLeft = Math.max(0, timeLeft - pen);
            showToast("-" + pen + "s wrong order", "bad");
            // Shake
            shakeTile = t;
            shakeUntil = System.currentTimeMillis() + 320;
        }
    }

    private void applyMystery() {
        String[] descs = MYSTERY_DESCS;
        int idx = new Random().nextInt(descs.length);
        showToast(descs[idx], "mystery");
        switch (idx) {
            case 0 -> timeLeft = Math.min(timeLeft + 10, 999);
            case 1 -> timeLeft = Math.min(timeLeft + 15, 999);
            case 2 -> buffs.activate("2x", 8000);
            case 3 -> buffs.activate("3x", 5000);
            case 4 -> buffs.activate("pause", 5000);
            case 5 -> score += 25;
            case 6 -> score += 50;
            case 7 -> SwingUtilities.invokeLater(() -> board.generate(Board.diffForScore(score), score));
        }
    }

    private void showToast(String msg, String type) {
        toastText = msg;
        toastType = type;
        toastUntil = System.currentTimeMillis() + 1600;
    }

    private void flashStreak(String msg) {
        streakText = msg;
        streakUntil = System.currentTimeMillis() + 900;
    }

    // ── Mouse events ─────────────────────────────────────────────────────────
    @Override
    public void mouseClicked(MouseEvent e) {
        int mx = e.getX(), my = e.getY();

        switch (screen) {
            case START -> {
                if (btnPlay != null && btnPlay.contains(mx, my))
                    startGame();
            }
            case GAME -> {
                // Pause button region
                int mid = HUD_H / 2;
                if (new Rectangle(PAD, mid - 14, 28, 28).contains(mx, my)) {
                    screen = Screen.PAUSED;
                    return;
                }
                // Help button
                if (new Rectangle(PAD + 34, mid - 14, 28, 28).contains(mx, my)) {
                    showToast("Tap smallest → largest!", "mystery");
                    return;
                }
                // Board tile
                Tile t = board.tileAt(mx, my - HUD_H);
                if (t != null)
                    tapTile(t);
            }
            case PAUSED -> {
                if (btnResume != null && btnResume.contains(mx, my))
                    screen = Screen.GAME;
                if (btnExit != null && btnExit.contains(mx, my))
                    screen = Screen.START;
            }
            case END -> {
                if (btnPlayAgain != null && btnPlayAgain.contains(mx, my))
                    startGame();
                if (btnMenu != null && btnMenu.contains(mx, my))
                    screen = Screen.START;
            }
        }
    }

    // Unused mouse events (interface requires them)
    @Override
    public void mousePressed(MouseEvent e) {
    }

    @Override
    public void mouseReleased(MouseEvent e) {
    }

    @Override
    public void mouseEntered(MouseEvent e) {
    }

    @Override
    public void mouseExited(MouseEvent e) {
    }
}