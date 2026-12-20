package com.jdfts.gamefix.splash;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Tiny self-contained config reader. Must not depend on Forge's Configuration API,
 * because this class is used while FML is still bootstrapping.
 */
public final class SplashConfig {

    /** Empty = derive the headline from the game/version name passed by the launcher. */
    public String title = "";
    public String titleSuffix = "";
    public String subtitle = "";
    public String accent = "E9EDF2";
    public String background = "07090C";
    public String backgroundImage = "";
    public boolean showTopBar = true;
    public boolean showStage = true;
    public boolean showLogs = true;
    public int logLines = 6;
    public boolean dimBackgroundImage = true;
    public float backgroundImageAlpha = 0.55f;
    /** Folder with background images / videos, relative to the game directory. */
    public String backgroundDir = "jdfts_splash";
    public float imageSeconds = 8.0f;
    public int fadeMs = 600;
    public int videoFps = 25;
    /** Explicit ffmpeg executable; empty = look it up on PATH / ffmpeg* folders in the game directory. */
    public String ffmpegPath = "";

    private static SplashConfig instance;

    public static SplashConfig get() {
        if (instance == null) {
            synchronized (SplashConfig.class) {
                if (instance == null) {
                    instance = load();
                }
            }
        }
        return instance;
    }

    private static SplashConfig load() {
        SplashConfig cfg = new SplashConfig();
        File file = locate();
        if (file == null) {
            return cfg;
        }
        Properties props = new Properties();
        if (file.isFile()) {
            try (InputStream in = new FileInputStream(file);
                 Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (Exception ignored) {
                // keep defaults
            }
        } else {
            writeDefault(file, cfg);
        }

        cfg.title = props.getProperty("title", cfg.title);
        cfg.titleSuffix = props.getProperty("titleSuffix", cfg.titleSuffix);
        cfg.subtitle = props.getProperty("subtitle", cfg.subtitle);
        cfg.accent = props.getProperty("accent", cfg.accent);
        cfg.background = props.getProperty("background", cfg.background);
        cfg.backgroundImage = props.getProperty("backgroundImage", cfg.backgroundImage);
        cfg.showTopBar = bool(props, "showTopBar", cfg.showTopBar);
        cfg.showStage = bool(props, "showStage", cfg.showStage);
        cfg.showLogs = bool(props, "showLogs", cfg.showLogs);
        cfg.logLines = intOf(props, "logLines", cfg.logLines);
        cfg.backgroundDir = props.getProperty("backgroundDir", cfg.backgroundDir);
        cfg.imageSeconds = floatOf(props, "imageSeconds", cfg.imageSeconds);
        cfg.fadeMs = intOf(props, "fadeMs", cfg.fadeMs);
        cfg.videoFps = intOf(props, "videoFps", cfg.videoFps);
        cfg.ffmpegPath = props.getProperty("ffmpegPath", cfg.ffmpegPath);
        cfg.dimBackgroundImage = bool(props, "dimBackgroundImage", cfg.dimBackgroundImage);
        cfg.backgroundImageAlpha = floatOf(props, "backgroundImageAlpha", cfg.backgroundImageAlpha);
        return cfg;
    }

    private static int intOf(Properties props, String key, int def) {
        try {
            String v = props.getProperty(key);
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean bool(Properties props, String key, boolean def) {
        String v = props.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    private static float floatOf(Properties props, String key, float def) {
        try {
            String v = props.getProperty(key);
            return v == null ? def : Float.parseFloat(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /**
     * config/ lives next to mods/, i.e. in the directory the game was started from.
     */
    private static File locate() {
        try {
            String dir = System.getProperty("jdfts.splash.configDir", "config");
            File folder = new File(dir);
            return new File(folder, "jdfts_splash.properties");
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeDefault(File file, SplashConfig cfg) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (PrintWriter out = new PrintWriter(file, "UTF-8")) {
                out.println("# JDFTS-gamefix splash screen");
                out.println("# title / titleSuffix: headline in the top-right corner.");
                out.println("#   Leave title empty to derive it from the game/version name (launcher --version),");
                out.println("#   e.g. \"HBM Steamy魔改版\" -> title=HBM STEAMY, titleSuffix=魔改版");
                out.println("# subtitle: optional line under the headline; empty = show current loading stage");
                out.println("# accent: highlight colour, RRGGBB without '#'");
                out.println("# background: solid backdrop colour, RRGGBB");
                out.println("# showLogs / logLines: bottom-right log panel and how many recent lines to show");
                out.println("title=" + cfg.title);
                out.println("titleSuffix=" + cfg.titleSuffix);
                out.println("subtitle=");
                out.println("accent=" + cfg.accent);
                out.println("background=" + cfg.background);
                out.println("backgroundImage=");
                out.println("dimBackgroundImage=true");
                out.println("backgroundImageAlpha=0.55");
                out.println("showTopBar=true");
                out.println("showStage=true");
                out.println("showLogs=true");
                out.println("logLines=6");
                out.println("# background media: images/videos in backgroundDir are played in a loop with a fade-to-black transition");
                out.println("backgroundDir=" + cfg.backgroundDir);
                out.println("imageSeconds=" + cfg.imageSeconds);
                out.println("fadeMs=" + cfg.fadeMs);
                out.println("videoFps=" + cfg.videoFps);
                out.println("# ffmpegPath: optional explicit ffmpeg executable for video backdrops;");
                out.println("# leave empty to auto-detect (PATH, or ffmpeg* folders in the game directory)");
                out.println("ffmpegPath=");
            }
        } catch (Exception ignored) {
            // read-only install: defaults still apply
        }
    }

    public static int color(String hex, int fallback) {
        try {
            String s = hex.trim();
            if (s.startsWith("#")) {
                s = s.substring(1);
            }
            if (s.startsWith("0x") || s.startsWith("0X")) {
                s = s.substring(2);
            }
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (Exception e) {
            return fallback;
        }
    }
}
