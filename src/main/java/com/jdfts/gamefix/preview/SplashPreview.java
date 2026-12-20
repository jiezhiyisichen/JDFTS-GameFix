package com.jdfts.gamefix.preview;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import com.jdfts.gamefix.splash.LoadingSnapshot;
import com.jdfts.gamefix.splash.LogFeed;
import com.jdfts.gamefix.splash.ProgressModel.BarInfo;
import com.jdfts.gamefix.splash.SplashConfig;
import com.jdfts.gamefix.splash.SplashRenderer;
import com.jdfts.gamefix.splash.SystemTelemetry;

import org.lwjgl.BufferUtils;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.GL11;

/**
 * Offline harness for the splash renderer: opens a plain LWJGL window, feeds it
 * synthetic loading data (bars + log lines) and dumps PNG frames. Lets the
 * layout be iterated (and reviewed) without booting the 80-mod pack every time.
 *
 * <p>Usage: SplashPreview &lt;outDir&gt; [width] [height]</p>
 */
public final class SplashPreview {

    private static final String[] STAGES = { "正在构建模组", "正在预初始化模组", "正在初始化模组", "正在后初始化模组", "模组加载完成" };
    private static final String[] STAGE_EN = { "Construction", "PreInitialization", "Initialization", "PostInitialization", "LoadComplete" };

    public static void main(String[] args) throws Exception {
        String outDir = args.length > 0 ? args[0] : "preview";
        int w = args.length > 1 ? Integer.parseInt(args[1]) : 1280;
        int h = args.length > 2 ? Integer.parseInt(args[2]) : 720;

        File dir = new File(outDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }

        SplashConfig cfg = SplashConfig.get();
        SplashRenderer renderer = new SplashRenderer(cfg);
        SystemTelemetry telemetry = new SystemTelemetry();
        telemetry.sample();
        LogFeed logs = demoLogs();

        try {
            Display.setDisplayMode(new DisplayMode(w, h));
            Display.setTitle("JDFTS-gamefix splash preview");
            Display.setResizable(false);
            Display.create();
        } catch (LWJGLException e) {
            throw new IOException("cannot open GL window", e);
        }

        try {
            renderer.init();
            // let the backdrop's fade-in finish so frames show the media, not the black fade
            Thread.sleep(Math.max(0, cfg.fadeMs) + 400L);
            SplashRenderer.setupProjection(w, h);

            float[] stops = { 0.031F, 0.43F, 0.78F, 1.0F };
            for (float p : stops) {
                LoadingSnapshot s = snapshot(p, telemetry, logs);
                GL11.glViewport(0, 0, w, h);
                GL11.glClearColor(0.016F, 0.024F, 0.031F, 1.0F);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
                SplashRenderer.setupProjection(w, h);
                renderer.render(w, h, s);
                GL11.glFinish();
                String name = String.format("splash_%03d_%dx%d.png", Math.round(p * 100.0F), w, h);
                saveGlFrame(new File(dir, name), w, h);
                Display.update();
            }
        } finally {
            renderer.dispose();
            Display.destroy();
        }
        System.out.println("preview written to " + dir.getAbsolutePath());
    }

    private static LogFeed demoLogs() {
        LogFeed logs = new LogFeed(null);
        // counters similar to a real 80-mod boot
        for (int i = 0; i < 2; i++) {
            logs.addLine("[18:00:00] [main/FATAL]: simulated fatal #" + i);
        }
        for (int i = 0; i < 103; i++) {
            logs.addLine("[18:00:00] [main/ERROR]: simulated error #" + i);
        }
        for (int i = 0; i < 672; i++) {
            logs.addLine("[18:00:01] [main/WARN]: simulated warn #" + i);
        }
        for (int i = 0; i < 2035; i++) {
            logs.addLine("[18:00:01] [main/INFO]: simulated info #" + i);
        }
        // the newest lines, mirroring the real log format
        logs.addLine("[18:12:18] [Client thread/INFO] [FML]: Searching mods for mods");
        logs.addLine("[18:12:19] [Client thread/WARN] [FML]: Mod projectred-compat is missing the required element 'version'");
        logs.addLine("[18:12:19] [Client thread/ERROR] [minecraft/TextureMap]: Using missing texture, unable to load hbm:textures/blocks/contamination/snow/waste_snow_block_5.png");
        logs.addLine("[18:12:20] [Realms Notification Availability checker #1/INFO]: Could not authorize you against Realms server");
        logs.addLine("[18:12:21] [Client thread/INFO] [FML]: Pre-initializing mods");
        logs.addLine("[18:12:22] [Client thread/WARN] [STDOUT]: Author: Paul Lamb, www.paulscode.com");
        return logs;
    }

    private static LoadingSnapshot snapshot(float p, SystemTelemetry telemetry, LogFeed logs) {
        LoadingSnapshot s = new LoadingSnapshot();
        int stageIndex = Math.min(4, (int) Math.floor(p * 5.0F));
        float local = Math.min(1.0F, p * 5.0F - stageIndex);
        int total = 421;

        s.progress = p;
        s.progressRaw = p;
        s.total = total;
        s.done = p >= 1.0F ? total : Math.round(total * local);
        s.itemPercent = p >= 1.0F ? 1.0F : local;
        s.stage = STAGES[stageIndex];
        s.current = p >= 1.0F ? "mod loading complete" : "HBM's Nuclear Tech - Community Edition";
        s.memUsedMb = 2048;
        s.memMaxMb = 4096;
        s.cpu = telemetry.getCpu() >= 0.0F ? telemetry.getCpu() : 0.37F;
        s.fps = 144;

        List<BarInfo> bars = new ArrayList<BarInfo>();
        if (p < 1.0F) {
            bars.add(new BarInfo("Loading", "Initializing mods Phase " + (stageIndex + 1), stageIndex + 1, 5));
            bars.add(new BarInfo(STAGE_EN[stageIndex], "HBM's Nuclear Tech - Community Edition",
                    Math.round(28 * local), 28));
        }
        s.bars = bars;
        s.logs = logs;
        return s;
    }

    private static void saveGlFrame(File file, int w, int h) throws IOException {
        ByteBuffer buffer = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glReadBuffer(GL11.GL_BACK);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);

        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                image.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        ImageIO.write(image, "png", file);
    }
}
