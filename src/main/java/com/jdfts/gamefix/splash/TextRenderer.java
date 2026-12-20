package com.jdfts.gamefix.splash;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;

/**
 * Vector text for the splash thread.
 *
 * <p>Uses the bundled Noto Sans SC (subset, SIL OFL 1.1) through Java2D:
 * each string is rasterised once with anti-aliasing into an ARGB image and kept
 * as a small GL texture in an LRU cache. Only this class needs AWT, and AWT's
 * font engine works off-screen, so it is safe while Minecraft is still booting.</p>
 */
public final class TextRenderer {

    private static final Logger LOG = LogManager.getLogger("JDFTS-gamefix");
    private static final int PAD = 2;
    private static final int MAX_CACHE = 320;
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final String RESOURCE = "/assets/jdftsgamefix/fonts/jdfts_sans.ttf";

    private final Font base;
    /** accessOrder LRU: text -> rasterised texture. */
    private final LinkedHashMap<String, Glyph> cache = new LinkedHashMap<String, Glyph>(128, 0.75F, true);

    public TextRenderer() {
        this.base = loadFont();
    }

    private static Font loadFont() {
        try (InputStream in = TextRenderer.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                Font f = Font.createFont(Font.TRUETYPE_FONT, in);
                LOG.info("[JDFTS] splash font: built-in Noto Sans SC");
                return f;
            }
            LOG.warn("[JDFTS] built-in font resource missing: {}", RESOURCE);
        } catch (Throwable t) {
            LOG.warn("[JDFTS] cannot load built-in font, trying system fonts", t);
        }
        String[] families = {
                "Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC",
                "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei", "SimHei"
        };
        for (String name : families) {
            Font f = new Font(name, Font.PLAIN, 16);
            if (name.equalsIgnoreCase(f.getFamily())) {
                LOG.info("[JDFTS] splash font fallback: {}", name);
                return f;
            }
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    }

    private static final class Glyph {
        final GlTexture tex;
        final int w;
        final int h;
        final float ascent;
        final float descent;

        Glyph(GlTexture tex, int w, int h, float ascent, float descent) {
            this.tex = tex;
            this.w = w;
            this.h = h;
            this.ascent = ascent;
            this.descent = descent;
        }

        void dispose() {
            tex.delete();
        }
    }

    private float quantize(float size) {
        float s = Math.round(size * 2.0F) / 2.0F;
        return s < 4.0F ? 4.0F : s;
    }

    private Glyph glyph(String text, float size) {
        float s = quantize(size);
        String key = s + "\u0001" + text;
        Glyph g = cache.get(key);
        if (g == null) {
            g = rasterise(text, s);
            cache.put(key, g);
            if (cache.size() > MAX_CACHE) {
                Iterator<Map.Entry<String, Glyph>> it = cache.entrySet().iterator();
                if (it.hasNext()) {
                    Map.Entry<String, Glyph> eldest = it.next();
                    eldest.getValue().dispose();
                    it.remove();
                }
            }
        }
        return g;
    }

    private Glyph rasterise(String text, float size) {
        Font font = base.deriveFont(size);
        Rectangle2D bounds = font.getStringBounds(text, FRC);
        LineMetrics lm = font.getLineMetrics(text, FRC);
        float ascent = lm.getAscent();
        float descent = lm.getDescent();
        int w = Math.max(1, (int) Math.ceil(bounds.getWidth()) + PAD * 2 + 1);
        int h = Math.max(1, (int) Math.ceil(ascent + descent) + PAD * 2);

        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(font);
        g.drawString(text, PAD, PAD + ascent);
        g.dispose();

        return new Glyph(GlTexture.fromImage(img), w, h, ascent, descent);
    }

    /** Pixel width of the string at the given size. */
    public float width(String text, float size) {
        if (text == null || text.isEmpty()) {
            return 0.0F;
        }
        return glyph(text, size).w - PAD * 2;
    }

    /**
     * Width without rasterising: safe to call in loops (ellipsis trimming etc.)
     * because it never touches the texture cache.
     */
    public float measure(String text, float size) {
        if (text == null || text.isEmpty()) {
            return 0.0F;
        }
        Font f = base.deriveFont(quantize(size));
        return (float) f.getStringBounds(text, FRC).getWidth();
    }

    /** Baseline y for visually centring one line on centerY. */
    public float centeredBaseline(String text, float size, float centerY) {
        if (text == null || text.isEmpty()) {
            return centerY;
        }
        Glyph g = glyph(text, size);
        return centerY + (g.ascent - g.descent) * 0.5F;
    }

    public float ascent(float size) {
        Font f = base.deriveFont(quantize(size));
        return f.getLineMetrics("Ag", FRC).getAscent();
    }

    /**
     * Draws text with its left edge at x and its baseline at baselineY.
     * Caller controls colour via argb (0xAARRGGBB); the texture is white.
     */
    public void draw(String text, float x, float baselineY, int argb, float size) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Glyph g = glyph(text, size);
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float gr = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        float a = ((argb >>> 24) & 0xFF) / 255.0F;

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        g.tex.bind();
        GL11.glColor4f(r, gr, b, a);

        float x0 = x - PAD;
        float y0 = baselineY - g.ascent - PAD;
        float x1 = x0 + g.w;
        float y1 = y0 + g.h;

        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F);
        GL11.glVertex2f(x0, y0);
        GL11.glTexCoord2f(0.0F, 1.0F);
        GL11.glVertex2f(x0, y1);
        GL11.glTexCoord2f(1.0F, 1.0F);
        GL11.glVertex2f(x1, y1);
        GL11.glTexCoord2f(1.0F, 0.0F);
        GL11.glVertex2f(x1, y0);
        GL11.glEnd();

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void drawCentered(String text, float cx, float baselineY, int argb, float size) {
        if (text == null || text.isEmpty()) {
            return;
        }
        draw(text, cx - width(text, size) * 0.5F, baselineY, argb, size);
    }

    public void drawRight(String text, float rightX, float baselineY, int argb, float size) {
        if (text == null || text.isEmpty()) {
            return;
        }
        draw(text, rightX - width(text, size), baselineY, argb, size);
    }

    /** Draws a soft drop shadow copy then the text itself. */
    public void drawWithShadow(String text, float x, float baselineY, int argb, float size) {
        draw(text, x + 1.0F, baselineY + 1.0F, 0x66000000, size);
        draw(text, x, baselineY, argb, size);
    }

    public void dispose() {
        for (Glyph g : cache.values()) {
            g.dispose();
        }
        cache.clear();
    }
}
