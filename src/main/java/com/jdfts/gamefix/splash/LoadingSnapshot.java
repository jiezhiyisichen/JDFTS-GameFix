package com.jdfts.gamefix.splash;

/**
 * One frame worth of data the renderer needs. Deliberately free of any
 * Minecraft / Forge reference so the same renderer can be driven by the
 * in-game progress source and by the offline preview harness.
 */
public final class LoadingSnapshot {

    /** Smoothed 0..1 value driving the bar. */
    public float progress;
    /** Raw 0..1 value reported by the game. */
    public float progressRaw;
    /** Units finished / units total of the current (innermost) Forge bar. */
    public int done;
    public int total;
    /** 0..1 progress of the current (innermost) bar, -1 when it has no steps. */
    public float itemPercent = -1.0F;
    /** Human readable stage, e.g. 正在初始化模组. */
    public String stage = "";
    /** Name/message of the item currently being processed. */
    public String current = "";
    public long memUsedMb;
    public long memMaxMb;
    /** 0..1 system CPU load, -1 when unavailable. */
    public float cpu = -1.0F;
    public int fps;
    public boolean finishing;
    /** Every live Forge progress bar, push order (oldest first). */
    public java.util.List<ProgressModel.BarInfo> bars;
    /** Live log tail + counters. */
    public LogFeed logs;

    public LoadingSnapshot copy() {
        LoadingSnapshot s = new LoadingSnapshot();
        s.progress = progress;
        s.progressRaw = progressRaw;
        s.done = done;
        s.total = total;
        s.itemPercent = itemPercent;
        s.stage = stage;
        s.current = current;
        s.memUsedMb = memUsedMb;
        s.memMaxMb = memMaxMb;
        s.cpu = cpu;
        s.fps = fps;
        s.finishing = finishing;
        return s;
    }
}
