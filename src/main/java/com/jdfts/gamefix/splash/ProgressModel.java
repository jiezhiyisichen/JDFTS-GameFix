package com.jdfts.gamefix.splash;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraftforge.fml.common.ProgressManager;
import net.minecraftforge.fml.common.ProgressManager.ProgressBar;

/**
 * Turns Forge's ProgressManager bars into the numbers shown on screen.
 *
 * <p>Verified in forge-1.12.2-14.23.5.2847: LoadController#propogateStateMessage
 * pushes one bar per loading state with steps = number of active mods and calls
 * step(modName) once per mod, for these five states in order:
 * Construction, PreInitialization, Initialization, PostInitialization,
 * LoadComplete (the bar titles come from FMLEvent.description()). So the whole
 * mod-loading run is five sweeps over the mod list and the global progress is
 * (stateIndex + step / steps) / 5.</p>
 *
 * <p>Forge can have several bars alive at once: a mod's own bar pushed inside a
 * loading state nests on top of the state bar. The top-most bar (most recent
 * push) is the item currently being worked on, and its own step / steps is the
 * per-item percentage shown next to it; the global percentage stays separate.</p>
 */
public final class ProgressModel {

    // FMLEvent.description() builds the bar title from the event class name:
    // FMLConstructionEvent -> "Construction", FMLPreInitializationEvent ->
    // "PreInitialization", FMLInitializationEvent -> "Initialization",
    // FMLPostInitializationEvent -> "PostInitialization",
    // FMLLoadCompleteEvent -> "LoadComplete" (verified against FMLEvent bytecode).
    private static final String[] STAGE_TITLES = {
            "Construction",
            "PreInitialization",
            "Initialization",
            "PostInitialization",
            "LoadComplete"
    };

    private static final String[] STAGE_LABELS = {
            "正在构建模组",
            "正在预初始化模组",
            "正在初始化模组",
            "正在后初始化模组",
            "模组加载完成"
    };

    private static final int STAGE_COUNT = STAGE_TITLES.length;

    /**
     * Chinese display names for the progress-bar titles and step messages that
     * Forge / vanilla hardcode in English (extracted from Loader, Minecraft,
     * SimpleReloadableResourceManager and ModelLoader bytecode). Anything not in
     * this table (e.g. mod names) is shown as-is.
     */
    private static final java.util.Map<String, String> ZH = new java.util.HashMap<String, String>();

    static {
        ZH.put("Loading", "加载");
        ZH.put("Initializing Minecraft Engine", "初始化 Minecraft 引擎");
        ZH.put("Initializing mods Phase 1", "初始化模组 阶段 1");
        ZH.put("Initializing mods Phase 2", "初始化模组 阶段 2");
        ZH.put("Initializing mods Phase 3", "初始化模组 阶段 3");
        ZH.put("Constructing Mods", "构建模组");
        ZH.put("Finishing up", "收尾中");
        ZH.put("Completing Minecraft initialization", "完成 Minecraft 初始化");
        ZH.put("Rendering Setup", "渲染设置");
        ZH.put("GL Setup", "GL 设置");
        ZH.put("Startup", "启动");
        ZH.put("Loading Texture Map", "加载纹理图集");
        ZH.put("Loading Model Manager", "加载模型管理器");
        ZH.put("Loading Item Renderer", "加载物品渲染器");
        ZH.put("Loading Entity Renderer", "加载实体渲染器");
        ZH.put("Loading Resources", "加载资源");
        ZH.put("Loading Resource", "加载资源");
        ZH.put("Reloading", "重载中");
        ZH.put("Reloading listeners", "重载监听器");
        ZH.put("ModelLoader: blocks", "模型加载：方块");
        ZH.put("ModelLoader: items", "模型加载：物品");
        ZH.put("ModelLoader: baking", "模型加载：烘焙");
        ZH.put("ModelManager", "模型管理器");
        ZH.put("Construction", "构建模组");
        ZH.put("PreInitialization", "预初始化模组");
        ZH.put("Initialization", "初始化模组");
        ZH.put("PostInitialization", "后初始化模组");
        ZH.put("LoadComplete", "模组加载完成");
        ZH.put("Loading mods", "加载模组");
        ZH.put("Mod Loading", "模组加载");
    }

    public static String localize(String s) {
        if (s == null) {
            return "";
        }
        String t = ZH.get(s);
        return t != null ? t : s;
    }

    /** Immutable view of one live Forge progress bar. */
    public static final class BarInfo {
        public final String title;
        public final String message;
        public final int step;
        public final int steps;

        public BarInfo(String title, String message, int step, int steps) {
            this.title = title == null ? "" : title;
            this.message = message == null ? "" : message;
            this.step = step;
            this.steps = steps;
        }

        public float ratio() {
            if (steps <= 0) {
                return -1.0F;
            }
            float r = (float) step / (float) steps;
            return r < 0.0F ? 0.0F : (r > 1.0F ? 1.0F : r);
        }

        public String label() {
            String t = localize(title);
            String m = localize(message);
            if (m.isEmpty()) {
                return t;
            }
            if (t.isEmpty()) {
                return m;
            }
            return t + " — " + m;
        }
    }

    private final List<BarInfo> barsSnapshot = new ArrayList<BarInfo>();

    private float raw;
    private float shown;
    private String stage = "正在启动 Minecraft";
    private int highestStageSeen = 0;
    private long firstPollNanos = -1L;

    // current (top-most) bar
    private String current = "";
    private int itemDone;
    private int itemTotal;
    private float itemPercent = -1.0F;

    public void poll() {
        long now = System.nanoTime();
        if (firstPollNanos < 0L) {
            firstPollNanos = now;
        }

        List<ProgressBar> bars = new ArrayList<ProgressBar>(8);
        Iterator<ProgressBar> it = ProgressManager.barIterator();
        while (it.hasNext()) {
            bars.add(it.next());
        }

        barsSnapshot.clear();
        for (int i = 0; i < bars.size(); i++) {
            ProgressBar b = bars.get(i);
            barsSnapshot.add(new BarInfo(b.getTitle(), b.getMessage(), b.getStep(), b.getSteps()));
        }

        ProgressBar stageBar = null;
        int stageIndex = -1;
        for (int i = 0; i < bars.size(); i++) {
            ProgressBar bar = bars.get(i);
            int idx = stageIndexOf(bar.getTitle());
            if (idx >= 0 && idx >= stageIndex) {
                stageIndex = idx;
                stageBar = bar;
            }
        }

        // --- global progress from the LoadController state bar -----------------
        if (stageBar != null) {
            highestStageSeen = Math.max(highestStageSeen, stageIndex);
            stage = STAGE_LABELS[stageIndex];
            int steps = Math.max(1, stageBar.getSteps());
            int step = Math.min(stageBar.getStep(), steps);
            double local = (double) step / (double) steps;
            float computed = clamp(((double) stageIndex + local) / (double) STAGE_COUNT);
            // Monotonic: odd pushes or nested bars can never drag the bar backwards.
            raw = Math.max(raw, computed);
        } else {
            // Before LoadController publishes its first state bar (MC startup, mod
            // discovery, resource reload) creep toward ~1% so the bar never looks
            // frozen; real state progress takes over from there.
            double t = (now - firstPollNanos) / 1_000_000_000.0D;
            float creep = (float) (0.01D * (1.0D - Math.exp(-t / 8.0D)));
            raw = Math.max(raw, creep);
        }

        // --- current item from the top-most bar (nested or state bar) ----------
        ProgressBar top = bars.isEmpty() ? null : bars.get(bars.size() - 1);
        if (top != null) {
            String message = top.getMessage();
            if (message == null || message.isEmpty()) {
                message = top.getTitle();
            }
            current = message == null ? "" : message;

            int steps = top.getSteps();
            int step = top.getStep();
            itemTotal = Math.max(0, steps);
            itemDone = Math.max(0, Math.min(step, itemTotal));
            itemPercent = itemTotal > 0 ? (float) itemDone / (float) itemTotal : -1.0F;
        } else {
            current = "";
            itemTotal = 0;
            itemDone = 0;
            itemPercent = -1.0F;
        }
    }

    private static int stageIndexOf(String title) {
        if (title == null) {
            return -1;
        }
        for (int i = 0; i < STAGE_TITLES.length; i++) {
            if (STAGE_TITLES[i].equals(title)) {
                return i;
            }
        }
        return -1;
    }

    /** Exponential smoothing so the bar keeps moving between game-side updates. */
    public void tick(double dtSeconds) {
        float k = raw >= shown ? 6.0F : 12.0F;
        float factor = 1.0F - (float) Math.exp(-k * dtSeconds);
        shown += (raw - shown) * factor;
        if (Math.abs(raw - shown) < 0.0005F) {
            shown = raw;
        }
    }

    public void forceComplete() {
        raw = 1.0F;
    }

    public float getRaw() {
        return raw;
    }

    public float getShown() {
        return shown;
    }

    public String getStage() {
        return stage;
    }

    public String getCurrent() {
        return current;
    }

    public int getItemDone() {
        return itemDone;
    }

    public int getItemTotal() {
        return itemTotal;
    }

    public float getItemPercent() {
        return itemPercent;
    }

    public int getStageIndex() {
        return highestStageSeen;
    }

    /** All live bars in push order (oldest first). */
    public List<BarInfo> getBars() {
        return barsSnapshot;
    }

    private static float clamp(double v) {
        if (v < 0.0D) {
            return 0.0F;
        }
        if (v > 1.0D) {
            return 1.0F;
        }
        return (float) v;
    }
}
