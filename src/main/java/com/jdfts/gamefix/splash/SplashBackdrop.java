package com.jdfts.gamefix.splash;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jcodec.api.awt.AWTFrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.lwjgl.opengl.GL11;

/**
 * Background media player for the splash screen.
 *
 * <p>Looks into a folder next to the game's mods/ directory (default
 * <code>jdfts_splash/</code>), sorts the images and videos found there by name
 * and plays them in a loop: images stay for <code>imageSeconds</code>, videos
 * play to the end. Every switch is a fade-to-black transition (fade out, swap,
 * fade in).</p>
 *
 * <p>Videos are decoded by an external ffmpeg when one can be found (fast and
 * handles virtually any MP4); otherwise the bundled pure-Java JCodec decoder is
 * used as a fallback.</p>
 */
public final class SplashBackdrop {

    private static final Logger LOG = LogManager.getLogger("JDFTS-gamefix");

    private static final String[] VIDEO_EXT = { ".mp4", ".m4v" };
    private static final String[] IMAGE_EXT = { ".png", ".jpg", ".jpeg", ".bmp", ".gif" };

    /** Videos are downscaled to at most this size before touching the GPU. */
    private static final int MAX_TEX_W = 1280;
    private static final int MAX_TEX_H = 720;

    private final SplashConfig cfg;
    private final List<File> items = new ArrayList<File>();

    private int index = -1;
    private int consecutiveFailures;
    private boolean gaveUp;

    private GlTexture texture;
    private boolean video;
    /** ffmpeg-backed decoder, or null when playing through JCodec. */
    private FfmpegVideo ff;
    private SeekableByteChannel channel;
    private AWTFrameGrab grab;
    private int texW;
    private int texH;
    private long nextFrameAt;

    private long itemStart;
    private long imageMs;
    private long fadeMs;
    private long videoFrameMs;

    private enum Phase { IDLE, PLAYING, FADE_OUT, FADE_IN }

    private Phase phase = Phase.IDLE;
    private long phaseStart;
    private float black;

    public SplashBackdrop(SplashConfig cfg) {
        this.cfg = cfg;
    }

    /** Scans the media folder (creating it with a README on first run). Needs a current GL context for nothing yet. */
    public void init() {
        String dirName = cfg.backgroundDir == null || cfg.backgroundDir.trim().isEmpty() ? "jdfts_splash" : cfg.backgroundDir.trim();
        File dir = new File(dirName);
        try {
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File readme = new File(dir, "README.txt");
            if (dir.isDirectory() && !readme.exists()) {
                writeReadme(readme);
            }
        } catch (Throwable ignored) {
            // read-only install: still try to scan
        }
        imageMs = Math.max(500L, (long) (cfg.imageSeconds * 1000.0F));
        fadeMs = Math.max(0L, cfg.fadeMs);
        videoFrameMs = Math.max(10L, Math.round(1000.0 / Math.max(1, cfg.videoFps)));
        scan(dir);
    }

    private void writeReadme(File readme) {
        PrintWriter out = null;
        try {
            out = new PrintWriter(readme, "UTF-8");
            out.println("JDFTS-gamefix 加载界面背景素材目录");
            out.println("======================================");
            out.println("把图片或视频放在这里，按文件名顺序轮播，切换时黑场过渡。");
            out.println();
            out.println("图片：.png .jpg .jpeg .bmp .gif（每张停留 imageSeconds 秒，默认 8）");
            out.println("视频：.mp4 / .m4v（播放到结尾后切下一个；画面按 16:9 裁切铺满屏幕，建议横屏视频）");
            out.println("      解码优先使用 ffmpeg：程序会依次查找配置 ffmpegPath、PATH、游戏目录下的 ffmpeg* 文件夹；");
            out.println("      找不到 ffmpeg 时用内置的纯 Java 解码器（较慢，大分辨率视频会掉帧）。");
            out.println("空目录：使用默认的深色渐变背景。");
            out.println();
            out.println("相关配置在 config/jdfts_splash.properties：");
            out.println("  backgroundDir=jdfts_splash   素材目录（相对游戏根目录）");
            out.println("  imageSeconds=8               每张图片停留秒数");
            out.println("  fadeMs=600                   黑场过渡时长（毫秒，单向）");
            out.println("  videoFps=25                  视频取帧帧率上限");
            out.println("  ffmpegPath=                  ffmpeg 可执行文件路径（留空则自动查找）");
        } catch (Throwable ignored) {
            // best effort
        } finally {
            if (out != null) {
                out.close();
            }
        }
    }

    private void scan(File dir) {
        items.clear();
        try {
            File[] fs = dir.listFiles();
            if (fs != null) {
                Arrays.sort(fs);
                for (int i = 0; i < fs.length; i++) {
                    File f = fs[i];
                    if (!f.isFile()) {
                        continue;
                    }
                    String n = f.getName().toLowerCase();
                    if (isImage(n) || isVideo(n)) {
                        items.add(f);
                    }
                }
            }
        } catch (Throwable t) {
            LOG.warn("[JDFTS] cannot scan backdrop folder {}", dir, t);
        }
        LOG.info("[JDFTS] backdrop media: {} file(s) in {}", items.size(), dir.getPath());
    }

    private static boolean isVideo(String name) {
        for (int i = 0; i < VIDEO_EXT.length; i++) {
            if (name.endsWith(VIDEO_EXT[i])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isImage(String name) {
        for (int i = 0; i < IMAGE_EXT.length; i++) {
            if (name.endsWith(IMAGE_EXT[i])) {
                return true;
            }
        }
        return false;
    }

    public boolean hasMedia() {
        return !items.isEmpty();
    }

    /**
     * Advances the playlist and draws the current media (plus darkening overlay
     * and black fade) across the whole screen. Returns false when there is no
     * playable media so the caller can draw its default backdrop.
     */
    public boolean draw(int w, int h, long now) {
        if (items.isEmpty()) {
            return false;
        }
        tick(now);
        boolean shown = texture != null || black > 0.001F;
        if (texture != null) {
            drawCover(w, h);
            drawOverlay(w, h);
        }
        if (black > 0.001F) {
            GL11.glColor4f(0.0F, 0.0F, 0.0F, black);
            rect(0, 0, w, h);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        return shown;
    }

    private void tick(long now) {
        switch (phase) {
            case IDLE:
                if (gaveUp) {
                    break;
                }
                index = 0;
                openCurrent(now);
                break;
            case PLAYING:
                if (video) {
                    if (now >= nextFrameAt) {
                        stepVideo(now);
                    }
                } else {
                    if (imageMs > fadeMs && now - itemStart >= (imageMs - fadeMs) * 1_000_000L) {
                        beginFadeOut(now);
                    }
                }
                break;
            case FADE_OUT: {
                float t = (now - phaseStart) / 1_000_000.0F / Math.max(1L, fadeMs);
                black = Math.min(1.0F, Math.max(0.0F, t));
                if (t >= 1.0F) {
                    index = (index + 1) % items.size();
                    openCurrent(now);
                }
                break;
            }
            case FADE_IN: {
                float t = (now - phaseStart) / 1_000_000.0F / Math.max(1L, fadeMs);
                black = Math.max(0.0F, 1.0F - t);
                if (t >= 1.0F) {
                    black = 0.0F;
                    phase = Phase.PLAYING;
                }
                break;
            }
            default:
                break;
        }
    }

    /** Pulls the next video frame (if the decoder has one ready) and updates the texture. */
    private void stepVideo(long now) {
        BufferedImage frame = null;
        boolean ended = false;
        if (ff != null) {
            // Bounded wait: a slow decoder must never freeze the UI thread for long.
            frame = ff.take(80L);
            if (frame == null) {
                if (ff.ended()) {
                    ended = true;
                } else {
                    // Still decoding: keep the current frame, retry shortly.
                    nextFrameAt = now + 5_000_000L;
                    return;
                }
            }
        } else if (grab != null) {
            try {
                frame = grab.getFrame();
            } catch (Throwable t) {
                frame = null;
            }
            if (frame == null) {
                ended = true;
            } else {
                frame = scaleDown(frame);
            }
        } else {
            ended = true;
        }

        if (ended) {
            beginFadeOut(now);
        } else if (frame != null) {
            setTexture(frame);
            nextFrameAt = now + videoFrameMs * 1_000_000L;
        }
    }

    private void beginFadeOut(long now) {
        if (fadeMs <= 0L) {
            index = (index + 1) % items.size();
            openCurrent(now);
            return;
        }
        phase = Phase.FADE_OUT;
        phaseStart = now;
    }

    private void beginFadeIn(long now) {
        if (fadeMs <= 0L) {
            black = 0.0F;
            phase = Phase.PLAYING;
            return;
        }
        phase = Phase.FADE_IN;
        phaseStart = now;
        black = 1.0F;
    }

    private void openCurrent(long now) {
        closeCurrent();
        if (items.isEmpty()) {
            phase = Phase.IDLE;
            return;
        }
        File f = items.get(index);
        String n = f.getName().toLowerCase();
        try {
            if (isVideo(n)) {
                openVideo(f, now);
            } else {
                BufferedImage img = ImageIO.read(f);
                if (img == null) {
                    throw new java.io.IOException("not a readable image");
                }
                texture = GlTexture.fromImage(img);
                texture.setSmooth(true);
                texW = texture.getWidth();
                texH = texture.getHeight();
                video = false;
                itemStart = now;
            }
            consecutiveFailures = 0;
            beginFadeIn(now);
        } catch (Throwable t) {
            LOG.warn("[JDFTS] cannot open backdrop media {}: {}", f.getName(), describe(t));
            closeCurrent();
            consecutiveFailures++;
            if (consecutiveFailures >= items.size()) {
                // Nothing playable: fall back to the plain gradient.
                gaveUp = true;
                black = 0.0F;
                phase = Phase.IDLE;
                return;
            }
            index = (index + 1) % items.size();
            openCurrent(now);
        }
    }

    private void openVideo(File f, long now) throws Exception {
        Throwable ffError = null;

        File ffmpeg = FfmpegVideo.locate(cfg);
        if (ffmpeg != null) {
            FfmpegVideo exe = null;
            BufferedImage first = null;
            try {
                exe = FfmpegVideo.start(ffmpeg, f, Math.max(1, cfg.videoFps));
                first = exe.take(8000L);
                if (first == null) {
                    throw new java.io.IOException("ffmpeg produced no frames (" + exe.errorText() + ")");
                }
            } catch (Throwable t) {
                ffError = t;
                if (exe != null) {
                    exe.close();
                }
                exe = null;
            }
            if (exe != null) {
                ff = exe;
                texture = GlTexture.fromImage(first);
                texture.setSmooth(true);
                texW = texture.getWidth();
                texH = texture.getHeight();
                video = true;
                itemStart = now;
                nextFrameAt = now + videoFrameMs * 1_000_000L;
                return;
            }
            LOG.warn("[JDFTS] ffmpeg could not play {} ({}), trying built-in decoder",
                    f.getName(), describe(ffError));
        }

        // Built-in pure-Java JCodec fallback.
        try {
            channel = NIOUtils.readableChannel(f);
            grab = AWTFrameGrab.createAWTFrameGrab(channel);
            BufferedImage first = grab.getFrame();
            if (first == null) {
                throw new java.io.IOException("no decodable frames");
            }
            BufferedImage scaled = scaleDown(first);
            texture = GlTexture.fromImage(scaled);
            texture.setSmooth(true);
            texW = texture.getWidth();
            texH = texture.getHeight();
            video = true;
            itemStart = now;
            nextFrameAt = now + videoFrameMs * 1_000_000L;
        } catch (Throwable t) {
            if (ffError != null) {
                throw new java.io.IOException("ffmpeg: " + describe(ffError) + "; built-in: " + describe(t));
            }
            throw t instanceof Exception ? (Exception) t : new java.io.IOException(describe(t), t);
        }
    }

    private void setTexture(BufferedImage frame) {
        if (texture == null) {
            texture = GlTexture.fromImage(frame);
            texture.setSmooth(true);
        } else {
            texture.update(frame);
        }
        texW = texture.getWidth();
        texH = texture.getHeight();
    }

    /** Caps a decoded frame to 720p-class dimensions before uploading it as a texture. */
    private static BufferedImage scaleDown(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= MAX_TEX_W && h <= MAX_TEX_H) {
            return src;
        }
        float s = Math.min((float) MAX_TEX_W / w, (float) MAX_TEX_H / h);
        int nw = Math.max(1, Math.round(w * s));
        int nh = Math.max(1, Math.round(h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static String describe(Throwable t) {
        if (t == null) {
            return "unknown error";
        }
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 4) {
            if (depth > 0) {
                sb.append(" <- ");
            }
            sb.append(cur.getClass().getSimpleName());
            if (cur.getMessage() != null && !cur.getMessage().isEmpty()) {
                String m = cur.getMessage();
                if (m.length() > 160) {
                    m = m.substring(0, 160) + "...";
                }
                sb.append(": ").append(m);
            }
            cur = cur.getCause();
            depth++;
        }
        return sb.toString();
    }

    private void closeCurrent() {
        if (texture != null) {
            texture.delete();
            texture = null;
        }
        if (ff != null) {
            ff.close();
            ff = null;
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (Throwable ignored) {
            }
            channel = null;
        }
        grab = null;
        video = false;
    }

    public void dispose() {
        closeCurrent();
    }

    // --- drawing ---------------------------------------------------------

    private void drawCover(int w, int h) {
        if (texture == null || texW <= 0 || texH <= 0) {
            return;
        }
        float scale = Math.max((float) w / texW, (float) h / texH);
        float dw = texW * scale;
        float dh = texH * scale;
        float x = (w - dw) * 0.5F;
        float y = (h - dh) * 0.5F;

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        texture.bind();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F);
        GL11.glVertex2f(x, y);
        GL11.glTexCoord2f(0.0F, 1.0F);
        GL11.glVertex2f(x, y + dh);
        GL11.glTexCoord2f(1.0F, 1.0F);
        GL11.glVertex2f(x + dw, y + dh);
        GL11.glTexCoord2f(1.0F, 0.0F);
        GL11.glVertex2f(x + dw, y);
        GL11.glEnd();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
    }

    /** Dims the media so the overlay UI stays readable, heavier at top and bottom. */
    private void drawOverlay(int w, int h) {
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.55F);
        rect(0, 0, w, h);

        GL11.glBegin(GL11.GL_QUADS);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.66F);
        GL11.glVertex2f(0, 0);
        GL11.glVertex2f(w, 0);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        GL11.glVertex2f(w, h * 0.22F);
        GL11.glVertex2f(0, h * 0.22F);
        GL11.glEnd();

        GL11.glBegin(GL11.GL_QUADS);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
        GL11.glVertex2f(0, h * 0.70F);
        GL11.glVertex2f(w, h * 0.70F);
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.78F);
        GL11.glVertex2f(w, h);
        GL11.glVertex2f(0, h);
        GL11.glEnd();
    }

    private static void rect(float x, float y, float w, float h) {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x + w, y);
        GL11.glVertex2f(x + w, y + h);
        GL11.glVertex2f(x, y + h);
        GL11.glEnd();
    }
}
