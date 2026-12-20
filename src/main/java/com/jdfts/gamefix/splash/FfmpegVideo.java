package com.jdfts.gamefix.splash;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Video playback through an external ffmpeg executable when one is available
 * (found via -Djdfts.ffmpeg, config ffmpegPath, PATH, or an "ffmpeg*" folder in
 * the game directory).
 *
 * <p>ffmpeg is asked to decode the file to raw RGB frames scaled/cropped to
 * 1280x720 at the configured frame rate and pipe them over stdout. A reader
 * thread parses the pipe and hands one frame at a time to the splash thread,
 * so a slow decoder can never run ahead and ffmpeg is naturally throttled by
 * pipe back-pressure. When ffmpeg is missing or refuses the file the caller
 * falls back to the bundled JCodec decoder.</p>
 */
final class FfmpegVideo {

    static final int OUT_W = 1280;
    static final int OUT_H = 720;
    private static final int FRAME_BYTES = OUT_W * OUT_H * 3;

    private final Process proc;
    private final Thread reader;
    private final Object lock = new Object();
    private final StringBuilder err = new StringBuilder();

    private BufferedImage pending;
    private boolean eof;
    private boolean closed;

    private FfmpegVideo(Process proc) {
        this.proc = proc;
        this.reader = new Thread(new Runnable() {
            public void run() {
                readLoop();
            }
        }, "JDFTS-ffmpeg-decoder");
        this.reader.setDaemon(true);
        this.reader.start();

        Thread drain = new Thread(new Runnable() {
            public void run() {
                drainError();
            }
        }, "JDFTS-ffmpeg-stderr");
        drain.setDaemon(true);
        drain.start();
    }

    /** Starts decoding {@code source}; throws when ffmpeg cannot be launched at all. */
    static FfmpegVideo start(File ffmpeg, File source, int fps) throws IOException {
        int rate = Math.max(1, fps);
        List<String> cmd = new ArrayList<String>();
        cmd.add(ffmpeg.getAbsolutePath());
        cmd.add("-hide_banner");
        cmd.add("-nostdin");
        cmd.add("-loglevel");
        cmd.add("error");
        cmd.add("-i");
        cmd.add(source.getAbsolutePath());
        cmd.add("-an");
        cmd.add("-vf");
        cmd.add("fps=" + rate + ",scale=" + OUT_W + ":" + OUT_H
                + ":force_original_aspect_ratio=increase,crop=" + OUT_W + ":" + OUT_H);
        cmd.add("-f");
        cmd.add("rawvideo");
        cmd.add("-pix_fmt");
        cmd.add("rgb24");
        cmd.add("pipe:1");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            throw new IOException("cannot launch ffmpeg (" + e.getMessage() + ")", e);
        }
        return new FfmpegVideo(p);
    }

    /**
     * Next decoded frame, waiting up to {@code timeoutMs}. Returns null on end
     * of stream, on timeout, or after {@link #close()}; use {@link #ended()} to
     * tell the end of the video apart from "decoder is still busy".
     */
    BufferedImage take(long timeoutMs) {
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        synchronized (lock) {
            while (pending == null && !eof && !closed) {
                long remainNanos = deadline - System.nanoTime();
                if (remainNanos <= 0L) {
                    return null;
                }
                long waitMs = remainNanos / 1_000_000L;
                try {
                    lock.wait(waitMs < 1L ? 1L : waitMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            if (pending != null && !closed) {
                BufferedImage img = pending;
                pending = null;
                lock.notifyAll();
                return img;
            }
            return null;
        }
    }

    boolean ended() {
        synchronized (lock) {
            return pending == null && (eof || closed);
        }
    }

    /** Tail of ffmpeg's stderr, for diagnostics. */
    String errorText() {
        synchronized (err) {
            String s = err.toString().trim();
            if (s.length() > 300) {
                s = s.substring(s.length() - 300);
            }
            return s.replace('\r', ' ').replace('\n', ' ');
        }
    }

    void close() {
        synchronized (lock) {
            closed = true;
            pending = null;
            lock.notifyAll();
        }
        try {
            proc.getOutputStream().close();
        } catch (Throwable ignored) {
        }
        try {
            proc.getInputStream().close();
        } catch (Throwable ignored) {
        }
        try {
            proc.getErrorStream().close();
        } catch (Throwable ignored) {
        }
        try {
            proc.destroy();
        } catch (Throwable ignored) {
        }
    }

    // --- worker threads --------------------------------------------------

    private void readLoop() {
        InputStream in = proc.getInputStream();
        byte[] buf = new byte[FRAME_BYTES];
        try {
            while (true) {
                if (!readFully(in, buf)) {
                    break;
                }
                BufferedImage img = toImage(buf);
                synchronized (lock) {
                    while (pending != null && !closed) {
                        lock.wait();
                    }
                    if (closed) {
                        break;
                    }
                    pending = img;
                    lock.notifyAll();
                }
            }
        } catch (Throwable ignored) {
            // stream closed / process killed: treat as end of video
        } finally {
            synchronized (lock) {
                eof = true;
                lock.notifyAll();
            }
        }
    }

    private void drainError() {
        InputStream in = proc.getErrorStream();
        byte[] buf = new byte[512];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                synchronized (err) {
                    err.append(new String(buf, 0, n, "UTF-8"));
                    if (err.length() > 4000) {
                        err.delete(0, err.length() - 2000);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) {
                return false;
            }
            off += n;
        }
        return true;
    }

    private static BufferedImage toImage(byte[] rgb) {
        BufferedImage img = new BufferedImage(OUT_W, OUT_H, BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        int p = 0;
        for (int i = 0; i < px.length; i++) {
            int r = rgb[p] & 0xFF;
            int g = rgb[p + 1] & 0xFF;
            int b = rgb[p + 2] & 0xFF;
            px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            p += 3;
        }
        return img;
    }

    // --- locating the executable -----------------------------------------

    /**
     * Finds an ffmpeg executable, or null. Order: -Djdfts.ffmpeg, config
     * ffmpegPath, PATH, then ffmpeg* folders in the game directory.
     */
    static File locate(SplashConfig cfg) {
        File f = probeFile(System.getProperty("jdfts.ffmpeg"));
        if (f != null) {
            return f;
        }
        if (cfg != null) {
            f = probeFile(cfg.ffmpegPath);
            if (f != null) {
                return f;
            }
        }
        f = probePath();
        if (f != null) {
            return f;
        }
        return probeGameDir();
    }

    private static File probeFile(String path) {
        if (path == null) {
            return null;
        }
        String p = path.trim();
        if (p.isEmpty()) {
            return null;
        }
        File f = new File(p);
        return f.isFile() ? f : null;
    }

    private static File probePath() {
        String path = System.getenv("PATH");
        if (path == null || path.isEmpty()) {
            return null;
        }
        String[] dirs = path.split(java.util.regex.Pattern.quote(File.pathSeparator));
        String[] names = { "ffmpeg.exe", "ffmpeg" };
        for (int i = 0; i < dirs.length; i++) {
            String d = dirs[i];
            if (d == null || d.trim().isEmpty()) {
                continue;
            }
            for (int n = 0; n < names.length; n++) {
                File f = new File(d, names[n]);
                if (f.isFile()) {
                    return f;
                }
            }
        }
        return null;
    }

    private static File probeGameDir() {
        File root = new File(".");
        String[] direct = { "ffmpeg.exe", "ffmpeg", "bin/ffmpeg.exe", "bin/ffmpeg" };
        for (int i = 0; i < direct.length; i++) {
            File f = new File(root, direct[i]);
            if (f.isFile()) {
                return f;
            }
        }
        File[] children = root.listFiles();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.length; i++) {
            File d = children[i];
            if (!d.isDirectory() || !d.getName().toLowerCase().contains("ffmpeg")) {
                continue;
            }
            File found = searchFfmpeg(d, 0);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static File searchFfmpeg(File dir, int depth) {
        String[] direct = { "ffmpeg.exe", "ffmpeg", "bin/ffmpeg.exe", "bin/ffmpeg" };
        for (int i = 0; i < direct.length; i++) {
            File f = new File(dir, direct[i]);
            if (f.isFile()) {
                return f;
            }
        }
        if (depth >= 2) {
            return null;
        }
        File[] kids = dir.listFiles();
        if (kids == null) {
            return null;
        }
        for (int i = 0; i < kids.length; i++) {
            if (kids[i].isDirectory()) {
                File found = searchFfmpeg(kids[i], depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
