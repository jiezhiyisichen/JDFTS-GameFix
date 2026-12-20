package com.jdfts.gamefix.splash;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.reflect.Method;

/**
 * Memory / CPU readout for the top bar. CPU load is read through the
 * com.sun.management extension via reflection so that a non-HotSpot JVM simply
 * reports "n/a" instead of crashing the loading screen.
 */
public final class SystemTelemetry {

    private final Method cpuLoad;
    private long memUsed = -1;
    private long memMax = -1;
    private float cpu = -1.0F;

    public SystemTelemetry() {
        Method found = null;
        try {
            OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
            found = bean.getClass().getMethod("getSystemCpuLoad");
            found.setAccessible(true);
        } catch (Throwable ignored) {
            found = null;
        }
        this.cpuLoad = found;
    }

    public void sample() {
        Runtime rt = Runtime.getRuntime();
        memMax = rt.maxMemory() / 1024L / 1024L;
        memUsed = (rt.totalMemory() - rt.freeMemory()) / 1024L / 1024L;
        if (cpuLoad != null) {
            try {
                OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
                Object value = cpuLoad.invoke(bean);
                if (value instanceof Number) {
                    double d = ((Number) value).doubleValue();
                    if (d >= 0.0D && d <= 1.0D) {
                        cpu = (float) d;
                    }
                }
            } catch (Throwable ignored) {
                // keep previous value
            }
        }
    }

    public long getMemUsedMb() {
        return memUsed;
    }

    public long getMemMaxMb() {
        return memMax;
    }

    public float getCpu() {
        return cpu;
    }
}
