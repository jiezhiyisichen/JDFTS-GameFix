package com.jdfts.gamefix.splash;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows the running game's <code>logs/latest.log</code> and turns each line
 * into a compact record plus per-level counters.
 *
 * <p>Reading the log file is deliberately preferred over installing a log4j
 * appender: Minecraft rewrites its log4j configuration during startup (which
 * would drop an appender added early), while the file is always there and its
 * line format is stable: <code>[HH:mm:ss] [thread/LEVEL] [logger]: message</code>.
 * Unparseable lines are ignored.</p>
 */
public final class LogFeed {

    public static final int MAX_KEEP = 600;

    /** One parsed log line. */
    public static final class Line {
        public String time;
        public String thread;
        public String level;
        public String message;
        /** 0 FATAL, 1 ERROR, 2 WARN, 3 INFO, 4 DEBUG/TRACE. */
        public int rank;

        public String format() {
            return "[" + time + "] [" + thread + "/" + level + "]: " + message;
        }
    }

    private static final Pattern LINE = Pattern.compile("^\\[(\\d{2}:\\d{2}:\\d{2})\\] \\[([^/\\]]+)/([A-Z]+)\\](.*)$");

    private final File file;
    private long offset;
    private final StringBuilder partial = new StringBuilder();
    private final ArrayDeque<Line> lines = new ArrayDeque<Line>();
    private final int[] counts = new int[5];

    public LogFeed(File file) {
        this.file = file;
    }

    public void poll() {
        if (file == null || !file.isFile()) {
            return;
        }
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            long len = raf.length();
            if (len < offset) {
                // truncated or rotated: start over
                offset = 0L;
                partial.setLength(0);
            }
            if (len == offset) {
                return;
            }
            raf.seek(offset);
            byte[] buf = new byte[16384];
            int n;
            while ((n = raf.read(buf)) > 0) {
                offset += n;
                partial.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                drain();
            }
        } catch (Throwable ignored) {
            // log file busy / unreadable: just skip this tick
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void drain() {
        int idx;
        while ((idx = partial.indexOf("\n")) >= 0) {
            String line = partial.substring(0, idx);
            partial.delete(0, idx + 1);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            accept(line);
        }
    }

    /** Feeds one raw log line directly (used by the offline preview harness). */
    public void addLine(String raw) {
        accept(raw);
    }

    private void accept(String line) {
        Matcher m = LINE.matcher(line);
        if (!m.matches()) {
            return;
        }
        Line l = new Line();
        l.time = m.group(1);
        l.thread = m.group(2);
        l.level = m.group(3);
        String rest = m.group(4);
        if (rest.startsWith(" [")) {
            int end = rest.indexOf("]: ");
            if (end > 0) {
                rest = rest.substring(end + 3);
            } else {
                int end2 = rest.indexOf("]:");
                if (end2 > 0) {
                    rest = rest.substring(end2 + 2);
                }
            }
        } else if (rest.startsWith(": ")) {
            rest = rest.substring(2);
        } else if (rest.startsWith(" ")) {
            rest = rest.substring(1);
        }
        l.message = rest.trim();
        l.rank = rankOf(l.level);
        counts[l.rank]++;
        lines.addLast(l);
        while (lines.size() > MAX_KEEP) {
            lines.removeFirst();
        }
    }

    private static int rankOf(String level) {
        if ("FATAL".equals(level)) {
            return 0;
        }
        if ("ERROR".equals(level)) {
            return 1;
        }
        if ("WARN".equals(level)) {
            return 2;
        }
        if ("INFO".equals(level)) {
            return 3;
        }
        return 4;
    }

    public int count(int rank) {
        return counts[rank];
    }

    /** The last n lines, oldest first. */
    public List<Line> tail(int n) {
        ArrayList<Line> all = new ArrayList<Line>(lines);
        if (all.size() <= n) {
            return all;
        }
        return all.subList(all.size() - n, all.size());
    }
}
