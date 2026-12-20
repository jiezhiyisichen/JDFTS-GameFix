package com.jdfts.gamefix.splash;

import java.util.List;

import org.lwjgl.opengl.GL11;

/**
 * Draws the whole splash screen in raw window pixels (origin top-left, see
 * {@link #setupProjection(int, int)}).
 *
 * <p>v3 layout:</p>
 * <ul>
 *   <li>top-left: circular memory gauge + used/max readout;</li>
 *   <li>top-centre: CPU and FPS;</li>
 *   <li>top-right: headline + stage subtitle (right aligned);</li>
 *   <li>bottom-right: live log panel — five level counters plus the latest log
 *       lines, coloured by level;</li>
 *   <li>bottom: the stacked Forge progress bars (up to 3, each with its own
 *       percentage and mini bar) sitting right above the main global bar.</li>
 * </ul>
 */
public final class SplashRenderer {

    // --- palette -----------------------------------------------------------
    private static final int BG_TOP = 0xFF0B1016;
    private static final int BG_BOTTOM = 0xFF05070A;
    private static final int TEXT_PRIMARY = 0xFFE9EDF2;
    private static final int TEXT_SECOND = 0xFF8C959F;
    private static final int TEXT_MUTED = 0xFF56606B;
    private static final int TRACK = 0xFF151A20;
    private static final int FILL = 0xFFF1F5F9;
    private static final int GAUGE_TRACK = 0xFF232B36;
    private static final int GAUGE_WARN = 0xFFE8C65A;
    private static final int GAUGE_LOW = 0xFFE0564B;

    // log level styling: fatal, error, warn, info, debug
    private static final int[] LOG_BADGE_BG = { 0xFF7A1F2B, 0xFF4B2728, 0xFF46401F, 0xFF253646, 0xFF343B43 };
    private static final int[] LOG_BADGE_BORDER = { 0xFFB85A66, 0xFF8F5A5A, 0xFF8F8650, 0xFF55768C, 0xFF68737E };
    private static final int[] LOG_BADGE_FG = { 0xFFFFE0E0, 0xFFF0D0D0, 0xFFF0E4B8, 0xFFD6E2EC, 0xFFC8D0D8 };
    private static final int[] LOG_LINE_BG = { 0x995A1A22, 0x804A1E1E, 0x664A4018, 0x00000000, 0x1A0E141A };
    private static final int[] LOG_LINE_FG = { 0xFFF6B0B0, 0xFFEFA8A8, 0xFFE8CC80, 0xFFAEB8C2, 0xFF7C8690 };

    private static final int STACK_ROWS = 3;
    private static final float STACK_ROW_H = 34.0F;

    private final SplashConfig cfg;
    private TextRenderer text;
    private SplashBackdrop backdrop;
    private String title;
    private String suffix;

    public SplashRenderer(SplashConfig cfg) {
        this.cfg = cfg;
        this.title = cfg.title == null ? "" : cfg.title;
        this.suffix = cfg.titleSuffix == null ? "" : cfg.titleSuffix;
        if (this.title.isEmpty()) {
            this.title = "HBM STEAMY";
            this.suffix = "魔改版";
        }
    }

    /** Headline derived from the game/version name; ignored when the config pins a title. */
    public void setGameTitle(String main, String suf) {
        if (cfg.title != null && !cfg.title.isEmpty()) {
            return;
        }
        if (main == null || main.isEmpty()) {
            return;
        }
        this.title = main;
        this.suffix = suf == null ? "" : suf;
    }

    public void init() {
        text = new TextRenderer();
        backdrop = new SplashBackdrop(cfg);
        backdrop.init();
    }

    public void dispose() {
        if (backdrop != null) {
            backdrop.dispose();
        }
        if (text != null) {
            text.dispose();
        }
    }

    public static void setupProjection(int w, int h) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, w, h, 0.0D, -1.0D, 1.0D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    public void render(int w, int h, LoadingSnapshot s) {
        float k = h / 720.0F;
        int margin = clamp(Math.round(w * 0.055F), 28, 140);

        boolean media = backdrop != null && backdrop.hasMedia() && backdrop.draw(w, h, System.nanoTime());
        if (!media) {
            drawBackdrop(w, h);
        }

        if (cfg.showTopBar) {
            drawTopBar(w, h, margin, k, s);
        }
        drawHeadlineTopRight(w, margin, k, s);

        int barY = h - Math.round(h * 0.125F);
        int barH = clamp(Math.round(4.2F * k), 3, 6);
        float stackBottom = barY - 30.0F * k;
        float stackReserve = STACK_ROWS * STACK_ROW_H * k;

        if (cfg.showLogs) {
            float logBottom = stackBottom - stackReserve - 10.0F * k;
            drawLogPanel(w, margin, k, logBottom, s.logs);
        }

        drawStackedBars(w, margin, stackBottom, k, s.bars);

        // overall percentage right above the main bar
        int pct = Math.round(s.progress * 100.0F);
        if (pct > 100) {
            pct = 100;
        }
        text.drawRight(pct + "%", w - margin, barY - 10.0F * k, TEXT_PRIMARY, 20.0F * k);

        drawBar(margin, w - margin, barY, barH, s.progress);
    }

    // --- backdrop ----------------------------------------------------------

    private void drawBackdrop(int w, int h) {
        setColor(BG_TOP);
        GL11.glBegin(GL11.GL_QUADS);
        vertex(0, 0);
        vertex(w, 0);
        setColor(BG_BOTTOM);
        vertex(w, h);
        vertex(0, h);
        GL11.glEnd();

        GL11.glBegin(GL11.GL_QUADS);
        setColor(0x18FFFFFF);
        vertex(0, 0);
        vertex(w, 0);
        setColor(0x00FFFFFF);
        vertex(w, h * 0.55F);
        vertex(0, h * 0.55F);
        GL11.glEnd();
    }

    // --- top: gauge + cpu/fps + headline -----------------------------------

    private void drawTopBar(int w, int h, int margin, float k, LoadingSnapshot s) {
        float topY = h * 0.048F;
        float radius = 36.0F * k;
        float ringW = 6.0F * k;
        float cx = margin + radius;
        float cy = topY + radius;

        drawMemoryGauge(cx, cy, radius, ringW, k, s);

        // CPU + FPS grouped and centred between the gauge and the headline
        float fontSize = 18.0F * k;
        String cpuLabel = "CPU";
        String cpuValue = s.cpu >= 0.0F ? String.format("%d%%", Math.round(s.cpu * 100.0F)) : "n/a";
        String fpsLabel = "FPS";
        String fpsValue = s.fps > 0 ? Integer.toString(s.fps) : "--";

        float cpuW = text.width(cpuLabel, fontSize) + 8.0F * k + text.width(cpuValue, fontSize);
        float fpsW = text.width(fpsLabel, fontSize) + 8.0F * k + text.width(fpsValue, fontSize);
        float gap = 36.0F * k;
        float total = cpuW + gap + fpsW;
        float x = (w - total) * 0.5F;
        float baseline = text.centeredBaseline(cpuValue, fontSize, cy);

        text.draw(cpuLabel, x, baseline, TEXT_MUTED, fontSize);
        text.draw(cpuValue, x + text.width(cpuLabel, fontSize) + 8.0F * k, baseline, TEXT_PRIMARY, fontSize);
        x += cpuW + gap;
        text.draw(fpsLabel, x, baseline, TEXT_MUTED, fontSize);
        text.draw(fpsValue, x + text.width(fpsLabel, fontSize) + 8.0F * k, baseline, TEXT_PRIMARY, fontSize);
    }

    private void drawMemoryGauge(float cx, float cy, float radius, float ringW, float k, LoadingSnapshot s) {
        float ratio = 0.0F;
        if (s.memMaxMb > 0) {
            ratio = (float) s.memUsedMb / (float) s.memMaxMb;
        }
        if (ratio < 0.0F) {
            ratio = 0.0F;
        }
        if (ratio > 1.0F) {
            ratio = 1.0F;
        }

        int arcColor = ratio < 0.75F ? FILL : (ratio < 0.85F ? GAUGE_WARN : GAUGE_LOW);

        float start = 135.0F;
        float sweep = 270.0F;
        drawArc(cx, cy, radius, ringW, start, sweep, GAUGE_TRACK, true);
        if (ratio > 0.001F) {
            drawArc(cx, cy, radius, ringW, start, sweep * ratio, arcColor, false);
        }

        String pct = Math.round(ratio * 100.0F) + "%";
        float pctSize = 17.0F * k;
        float pctBaseline = text.centeredBaseline(pct, pctSize, cy);
        text.drawCentered(pct, cx, pctBaseline, TEXT_PRIMARY, pctSize);

        float blockX = cx + radius + 16.0F * k;
        text.draw("内存 MEMORY", blockX, cy - 4.0F * k, TEXT_MUTED, 12.5F * k);
        String value = s.memMaxMb > 0
                ? String.format("%d / %d MB", s.memUsedMb, s.memMaxMb)
                : "-- / -- MB";
        text.draw(value, blockX, cy + 18.0F * k, TEXT_PRIMARY, 17.0F * k);
    }

    private void drawHeadlineTopRight(int w, int margin, float k, LoadingSnapshot s) {
        float topY = 720.0F * 0.048F * k;
        float titleSize = clampF(32.0F * k, 24.0F, 46.0F);
        float suffixSize = titleSize * 0.62F;
        float titleBaseline = topY + 26.0F * k;
        float subBaseline = titleBaseline + 26.0F * k;
        float subSize = 15.0F * k;
        float right = w - margin;

        String main = title == null ? "" : title;
        String suf = suffix == null ? "" : suffix;
        float mainW = text.width(main, titleSize);
        float gap = titleSize * 0.28F;
        float sufW = suf.isEmpty() ? 0.0F : text.width(suf, suffixSize);
        float total = mainW + (suf.isEmpty() ? 0.0F : gap + sufW);
        float x = right - total;

        if (!main.isEmpty()) {
            text.draw(main, x + 1.5F, titleBaseline + 1.5F, 0x77000000, titleSize);
            text.draw(main, x, titleBaseline, TEXT_PRIMARY, titleSize);
        }
        if (!suf.isEmpty()) {
            float sx = x + mainW + gap;
            text.draw(suf, sx + 1.0F, titleBaseline + 1.0F, 0x77000000, suffixSize);
            text.draw(suf, sx, titleBaseline, TEXT_SECOND, suffixSize);
        }

        String sub = cfg.subtitle != null && !cfg.subtitle.isEmpty() ? cfg.subtitle : s.stage;
        if (sub != null && !sub.isEmpty()) {
            text.drawRight(sub, right, subBaseline + 1.0F, 0x66000000, subSize);
            text.drawRight(sub, right, subBaseline, TEXT_SECOND, subSize);
        }
    }

    /** Arc of thickness ringW centred on radius; deg 0 = +x, growing clockwise (y down). */
    private void drawArc(float cx, float cy, float radius, float ringW, float startDeg, float sweepDeg, int argb, boolean roundStart) {
        if (sweepDeg <= 0.01F) {
            return;
        }
        float half = ringW * 0.5F;
        int steps = Math.max(2, (int) Math.ceil(sweepDeg / 2.0F));

        setColor(argb);
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(startDeg + sweepDeg * i / steps);
            float cos = (float) Math.cos(a);
            float sin = (float) Math.sin(a);
            vertex(cx + cos * (radius - half), cy + sin * (radius - half));
            vertex(cx + cos * (radius + half), cy + sin * (radius + half));
        }
        GL11.glEnd();

        if (roundStart) {
            double a0 = Math.toRadians(startDeg);
            drawDisc(cx + (float) Math.cos(a0) * radius, cy + (float) Math.sin(a0) * radius, half, argb);
        }
        double a1 = Math.toRadians(startDeg + sweepDeg);
        drawDisc(cx + (float) Math.cos(a1) * radius, cy + (float) Math.sin(a1) * radius, half, argb);
    }

    private void drawDisc(float cx, float cy, float r, int argb) {
        setColor(argb);
        int steps = 16;
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        vertex(cx, cy);
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(360.0F * i / steps);
            vertex(cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r);
        }
        GL11.glEnd();
    }

    // --- bottom-right log panel --------------------------------------------

    private void drawLogPanel(int w, int margin, float k, float logBottom, LogFeed logs) {
        if (logs == null) {
            return;
        }
        int visible = Math.max(0, Math.min(cfg.logLines, 10));
        float panelW = Math.min(w * 0.46F, 600.0F * k);
        float panelLeft = w - margin - panelW;
        float panelRight = w - margin;
        float badgeH = 22.0F * k;
        float fontSize = clampF(12.0F * k, 11.0F, 15.0F);
        float lineH = 17.0F * k;
        float totalH = badgeH + 6.0F * k + visible * lineH;
        float logTop = logBottom - totalH;

        // level counters, right aligned, left-to-right: fatals errors warns infos debugs
        String[] labels = {
                logs.count(0) + " fatals",
                logs.count(1) + " errors",
                logs.count(2) + " warns",
                logs.count(3) + " infos",
                logs.count(4) + " debugs"
        };
        float bx = panelRight;
        for (int i = 4; i >= 0; i--) {
            float tw = text.width(labels[i], fontSize) + 14.0F * k;
            float x = bx - tw;
            if (x < panelLeft) {
                break;
            }
            rectColor(x, logTop, tw, badgeH, LOG_BADGE_BG[i]);
            strokeRect(x, logTop, tw, badgeH, LOG_BADGE_BORDER[i]);
            float base = text.centeredBaseline(labels[i], fontSize, logTop + badgeH * 0.5F);
            text.draw(labels[i], x + 7.0F * k, base, LOG_BADGE_FG[i], fontSize);
            bx = x - 5.0F * k;
        }

        // latest lines, oldest at the top
        List<LogFeed.Line> tail = logs.tail(visible);
        float y = logTop + badgeH + 6.0F * k;
        for (int i = 0; i < tail.size(); i++) {
            LogFeed.Line l = tail.get(i);
            int rank = l.rank < 0 ? 4 : (l.rank > 4 ? 4 : l.rank);
            int bg = LOG_LINE_BG[rank];
            if ((bg >>> 24) != 0) {
                rectColor(panelLeft, y, panelW, lineH - 1.0F, bg);
            }
            String line = ellipsize(l.format(), fontSize, panelW - 12.0F * k);
            text.draw(line, panelLeft + 6.0F * k, y + lineH - 4.5F * k, LOG_LINE_FG[rank], fontSize);
            y += lineH;
        }
    }

    // --- stacked Forge bars --------------------------------------------------

    private void drawStackedBars(int w, int margin, float bottomY, float k, List<ProgressModel.BarInfo> bars) {
        if (bars == null || bars.isEmpty()) {
            return;
        }
        int start = Math.max(0, bars.size() - STACK_ROWS);
        float rowH = STACK_ROW_H * k;
        float fontSize = 14.0F * k;
        float barH = Math.max(2.0F, Math.round(3.0F * k));
        float fullW = w - 2.0F * margin;

        for (int i = start; i < bars.size(); i++) {
            ProgressModel.BarInfo b = bars.get(i);
            int slotFromBottom = bars.size() - 1 - i; // 0 = newest, sits just above the main bar
            float y = bottomY - (slotFromBottom + 1) * rowH;
            boolean newest = slotFromBottom == 0;
            int fg = newest ? TEXT_PRIMARY : 0xB8E9EDF2;

            float ratio = b.ratio();
            String pct = ratio >= 0.0F ? Math.round(ratio * 100.0F) + "%" : "";
            float pctW = pct.isEmpty() ? 0.0F : text.measure(pct, fontSize);
            String name = ellipsize(b.label(), fontSize, fullW - pctW - (pct.isEmpty() ? 0.0F : 12.0F * k));

            float baseline = y + 15.0F * k;
            text.draw(name, margin, baseline, fg, fontSize);
            if (!pct.isEmpty()) {
                text.drawRight(pct, w - margin, baseline, fg, fontSize);
            }

            float trackY = y + 21.0F * k;
            setColor(TRACK);
            rect(margin, trackY, fullW, barH);
            if (ratio > 0.0F) {
                setColor(newest ? FILL : 0xB8F1F5F9);
                rect(margin, trackY, fullW * ratio, barH);
            }
        }
    }

    // --- main bar ------------------------------------------------------------

    private void drawBar(int x0, int x1, int y, int height, float progress) {
        if (progress < 0.0F) {
            progress = 0.0F;
        }
        if (progress > 1.0F) {
            progress = 1.0F;
        }
        int width = x1 - x0;

        setColor(TRACK);
        rect(x0, y, width, height);

        float filled = width * progress;
        if (filled <= 0.0F) {
            return;
        }

        setColor(FILL);
        rect(x0, y, filled, height);

        // Soft leading glow: makes the bar feel alive between game-side updates.
        float glow = Math.min(22.0F, filled);
        GL11.glBegin(GL11.GL_QUADS);
        setColor(0x00FFFFFF);
        vertex(x0 + filled - glow, y);
        setColor(0x66FFFFFF);
        vertex(x0 + filled, y);
        setColor(0x66FFFFFF);
        vertex(x0 + filled, y + height);
        setColor(0x00FFFFFF);
        vertex(x0 + filled - glow, y + height);
        GL11.glEnd();

        // 1px bright head cap.
        GL11.glBegin(GL11.GL_QUADS);
        setColor(0xFFFFFFFF);
        vertex(x0 + filled - 1.0F, y);
        vertex(x0 + filled, y);
        vertex(x0 + filled, y + height);
        vertex(x0 + filled - 1.0F, y + height);
        GL11.glEnd();

        // Faint accent glow under the fill.
        GL11.glBegin(GL11.GL_QUADS);
        setColor(0x1AFFFFFF);
        vertex(x0, y + height);
        vertex(x0 + filled, y + height);
        setColor(0x00FFFFFF);
        vertex(x0 + filled, y + height + 3.0F);
        vertex(x0, y + height + 3.0F);
        GL11.glEnd();
    }

    // --- text helpers --------------------------------------------------------

    /** Trims with an ellipsis using the non-rasterising measure path. */
    private String ellipsize(String s, float size, float maxW) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        if (text.measure(s, size) <= maxW) {
            return s;
        }
        int len = s.length();
        while (len > 1 && text.measure(s.substring(0, len) + "…", size) > maxW) {
            len--;
        }
        return s.substring(0, len) + "…";
    }

    // --- tiny GL helpers ---------------------------------------------------

    private static void vertex(float x, float y) {
        GL11.glVertex2f(x, y);
    }

    private static void rect(float x, float y, float w, float h) {
        GL11.glBegin(GL11.GL_QUADS);
        vertex(x, y);
        vertex(x + w, y);
        vertex(x + w, y + h);
        vertex(x, y + h);
        GL11.glEnd();
    }

    private void rectColor(float x, float y, float w, float h, int argb) {
        setColor(argb);
        rect(x, y, w, h);
    }

    private void strokeRect(float x, float y, float w, float h, int argb) {
        setColor(argb);
        GL11.glBegin(GL11.GL_QUADS);
        vertex(x, y);
        vertex(x + w, y);
        vertex(x + w, y + 1.0F);
        vertex(x, y + 1.0F);

        vertex(x, y + h - 1.0F);
        vertex(x + w, y + h - 1.0F);
        vertex(x + w, y + h);
        vertex(x, y + h);

        vertex(x, y + 1.0F);
        vertex(x + 1.0F, y + 1.0F);
        vertex(x + 1.0F, y + h - 1.0F);
        vertex(x, y + h - 1.0F);

        vertex(x + w - 1.0F, y + 1.0F);
        vertex(x + w, y + 1.0F);
        vertex(x + w, y + h - 1.0F);
        vertex(x + w - 1.0F, y + h - 1.0F);
        GL11.glEnd();
    }

    private static void setColor(int argb) {
        GL11.glColor4f(
                ((argb >> 16) & 0xFF) / 255.0F,
                ((argb >> 8) & 0xFF) / 255.0F,
                (argb & 0xFF) / 255.0F,
                ((argb >>> 24) & 0xFF) / 255.0F);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static float clampF(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }
}
