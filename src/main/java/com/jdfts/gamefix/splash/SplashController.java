package com.jdfts.gamefix.splash;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Semaphore;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * Entry point injected into Forge's splash rendering thread by
 * {@link com.jdfts.gamefix.core.SplashTransformer}.
 *
 * <p>Responsibilities:</p>
 * <ul>
 *   <li>own the frame loop (context acquisition / release, frame pacing, mutex with
 *       the main thread around Display.update), reusing Forge's own private
 *       setGL()/clearGL() helpers through reflection so Minecraft's GL state is
 *       handed back exactly the way Forge does it;</li>
 *   <li>keep the original loop reachable as a fallback: if anything here throws we
 *       hand control to <code>jdfts$originalRun</code> instead of leaving the
 *       player staring at a black window.</li>
 * </ul>
 */
public final class SplashController {

    private static final Logger LOG = LogManager.getLogger("JDFTS-gamefix");

    /** Default hold on the finished bar before handing back to MC (ms), overridable for tests. */
    private static final long DEFAULT_HOLD_MS = 450L;

    private static volatile boolean tookOver;

    private SplashController() {
    }

    public static void takeOver(Runnable runner) {
        if (tookOver) {
            // Transformers only patch one class, but be defensive against a second
            // invocation from a reloaded class.
            invokeOriginal(runner);
            return;
        }
        tookOver = true;

        if (Boolean.getBoolean("jdfts.splash.disable")) {
            LOG.info("[JDFTS] splash takeover disabled by system property");
            invokeOriginal(runner);
            return;
        }

        try {
            new Loop(runner, SplashConfig.get()).run();
        } catch (Throwable t) {
            LOG.error("[JDFTS] custom splash screen failed, falling back to Forge's loop", t);
            invokeOriginal(runner);
        }
    }

    /**
     * Called instead of <code>fontTexture/logoTexture/forgeTexture.delete()</code>
     * in the patched <code>SplashProgress.finish()</code>: our takeover never
     * creates Forge's own splash textures, so those fields are null and the
     * original unguarded call would throw a NullPointerException during shutdown
     * of the loading screen.
     */
    public static void safeDeleteTexture(Object texture) {
        if (texture == null) {
            return;
        }
        try {
            Method m = texture.getClass().getMethod("delete");
            m.setAccessible(true);
            m.invoke(texture);
        } catch (Throwable ignored) {
            // best effort cleanup, mirroring Forge's Texture.delete()
        }
    }

    /**
     * "HBM Steamy魔改版" -> {"HBM STEAMY", "魔改版"}. Plain version strings such as
     * "1.12.2" return null so the caller keeps its default headline.
     */
    private static String[] splitGameName(String name) {
        if (name == null) {
            return null;
        }
        String n = name.trim();
        if (n.isEmpty() || n.matches("[0-9]+(\\.[0-9A-Za-z]+)*")) {
            return null;
        }
        int i = 0;
        while (i < n.length() && n.charAt(i) < 128) {
            i++;
        }
        String latin = n.substring(0, i).trim().replaceAll("[-_\\s]+$", "");
        String rest = n.substring(i).trim();
        if (latin.isEmpty()) {
            return new String[] { n, "" };
        }
        return new String[] { latin.toUpperCase(java.util.Locale.ROOT), rest };
    }

    private static void invokeOriginal(Runnable runner) {        try {
            Method m = runner.getClass().getMethod("jdfts$originalRun");
            m.invoke(runner);
        } catch (Throwable t) {
            LOG.error("[JDFTS] fallback loop unavailable; splash thread ends early", t);
        }
    }

    // ---------------------------------------------------------------------

    private static final class Loop {

        private final Runnable runner;
        private final SplashConfig cfg;

        private final Field doneField;
        /** SplashProgress.pause: mods such as HBM call SplashProgress.pause()/resume() during model bake. */
        private final Field pauseField;
        private final Semaphore mutex;
        private final Method setGl;
        private final Method clearGl;

        private final ProgressModel progress = new ProgressModel();
        private final SystemTelemetry telemetry = new SystemTelemetry();
        private final SplashRenderer renderer;
        private final long holdNanos;
        private final LogFeed logs;

        private int frames;
        private long fpsWindowStart;
        private int fps;
        private long cpuSampleAt;
        private long logPollAt;

        Loop(Runnable runner, SplashConfig cfg) throws Exception {
            this.runner = runner;
            this.cfg = cfg;

            Class<?> splash = Class.forName("net.minecraftforge.fml.client.SplashProgress");
            this.doneField = splash.getDeclaredField("done");
            this.doneField.setAccessible(true);

            Field pf = null;
            try {
                pf = splash.getDeclaredField("pause");
                pf.setAccessible(true);
            } catch (Throwable ignored) {
                LOG.warn("[JDFTS] SplashProgress.pause field not found; pause/resume handshake unavailable");
            }
            this.pauseField = pf;

            Field mutexField = splash.getDeclaredField("mutex");
            mutexField.setAccessible(true);
            this.mutex = (Semaphore) mutexField.get(null);

            this.setGl = runner.getClass().getDeclaredMethod("setGL");
            this.setGl.setAccessible(true);
            this.clearGl = runner.getClass().getDeclaredMethod("clearGL");
            this.clearGl.setAccessible(true);

            this.renderer = new SplashRenderer(cfg);
            applyGameTitle();
            this.logs = new LogFeed(new File("logs/latest.log"));
            long holdMs;
            try {
                holdMs = Long.parseLong(System.getProperty("jdfts.splash.holdMs", Long.toString(DEFAULT_HOLD_MS)));
            } catch (NumberFormatException e) {
                holdMs = DEFAULT_HOLD_MS;
            }
            this.holdNanos = Math.max(0L, holdMs) * 1_000_000L;
        }

        /** Headline comes from the game/version name unless the config pins one. */
        private void applyGameTitle() {
            try {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
                String gameName = mc == null ? null : mc.getVersion();
                LOG.info("[JDFTS] game/version name: {}", gameName);
                String[] parts = splitGameName(gameName);
                if (parts != null) {
                    renderer.setGameTitle(parts[0], parts[1]);
                }
            } catch (Throwable t) {
                LOG.warn("[JDFTS] cannot read the game version name, keeping default headline", t);
            }
        }

        void run() throws Exception {
            // Forge's helper acquires MC's drawable and installs blending/clear colour.
            setGl.invoke(runner);

            boolean disposed = false;
            try {
                renderer.init();
                progress.poll();
                progress.tick(0.0D);
                telemetry.sample();
                logs.poll();

                long last = System.nanoTime();
                this.fpsWindowStart = last;
                long completeAt = -1L;

                while (true) {
                    if (isDone()) {
                        progress.forceComplete();
                        if (completeAt < 0L) {
                            completeAt = System.nanoTime();
                        }
                    }

                    long now = System.nanoTime();
                    double dt = (now - last) / 1_000_000_000.0D;
                    last = now;
                    if (dt > 0.5D) {
                        dt = 0.5D;
                    }

                    progress.poll();
                    progress.tick(dt);

                    if (now - cpuSampleAt > 250_000_000L) {
                        cpuSampleAt = now;
                        telemetry.sample();
                    }

                    if (now - logPollAt > 150_000_000L) {
                        logPollAt = now;
                        logs.poll();
                    }

                    frames++;
                    if (now - fpsWindowStart >= 1_000_000_000L) {
                        fps = frames;
                        frames = 0;
                        fpsWindowStart = now;
                    }

                    draw();

                    mutex.acquireUninterruptibly();
                    try {
                        Display.update();
                    } finally {
                        mutex.release();
                    }

                    if (isPaused()) {
                        // Forge's contract: yield the shared GL context and the splash lock so
                        // the main thread can use the screen (SplashProgress.pause() waits for
                        // that lock). setGl blocks here until SplashProgress.resume() releases it.
                        clearGl.invoke(runner);
                        setGl.invoke(runner);
                    }

                    if (completeAt > 0L && now - completeAt > holdNanos) {
                        break;
                    }

                    Display.sync(200);
                }
            } finally {
                if (!disposed) {
                    renderer.dispose();
                }
                clearGl.invoke(runner);
            }
        }

        private void draw() {
            int w = Display.getWidth();
            int h = Display.getHeight();
            GL11.glViewport(0, 0, w, h);
            GL11.glClearColor(0.016F, 0.024F, 0.031F, 1.0F);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            SplashRenderer.setupProjection(w, h);

            LoadingSnapshot s = new LoadingSnapshot();
            s.progress = progress.getShown();
            s.progressRaw = progress.getRaw();
            s.done = progress.getItemDone();
            s.total = progress.getItemTotal();
            s.itemPercent = progress.getItemPercent();
            s.stage = progress.getStage();
            s.current = progress.getCurrent();
            s.memUsedMb = telemetry.getMemUsedMb();
            s.memMaxMb = telemetry.getMemMaxMb();
            s.cpu = telemetry.getCpu();
            s.fps = fps;
            s.bars = progress.getBars();
            s.logs = logs;

            renderer.render(w, h, s);
        }

        private boolean isPaused() {
            if (pauseField == null) {
                return false;
            }
            try {
                return pauseField.getBoolean(null);
            } catch (Throwable t) {
                return false;
            }
        }

        private boolean isDone() {
            try {
                return doneField.getBoolean(null);
            } catch (Throwable t) {
                throw new IllegalStateException("cannot read SplashProgress.done", t);
            }
        }
    }
}
