# JDFTS-gamefix

Minecraft **1.12.2 Forge** 的加载界面美化模组（coremod）：把 Forge 自带的 `SplashProgress` 加载屏换成深色 HUD 风格界面——丝滑进度条、当前项/全局百分比、多进度条叠加、内存/CPU/FPS 遥测、实时日志面板、可轮播背景图片与视频。

- GitHub：<https://github.com/jiezhiyisichen/JDFTS-GameFix>
- Gitee：<https://gitee.com/jiezhi-bililbli/jdfts-game-fix>
- 许可：**GNU GPL v3.0**（见 [LICENSE](LICENSE)）

![preview](preview/splash_043_1280x720.png)

## 作者与开源署名（必读）

- **作者**：jiezhiyisichen（节枝 / 树上的节枝）
  - GitHub：[jiezhiyisichen](https://github.com/jiezhiyisichen)
  - Gitee：[jiezhi-bililbli（树上的节枝jiezhi）](https://gitee.com/jiezhi-bililbli)
- 本项目以 **GNU General Public License v3.0** 开源。
- 使用、修改或分发本项目的代码（或基于它的衍生作品）时，必须：
  1. **开源**：按 GPL-3.0 公开完整的对应源码（含修改）；
  2. **署名**：保留作者署名「jiezhiyisichen（节枝 / 树上的节枝）」以及本仓库链接；
  3. 保留 `LICENSE` 与第三方组件许可声明（见文末）。

## 功能

- **左上**：内存仪表盘（270° 环形 gauge + 百分比 + 已用/最大 MB；<75% 白、75–85% 琥珀、>85% 红）
- **顶部中央**：CPU 百分比、FPS（渲染线程真实帧数）
- **右上**：标题 + 副标题。标题自动取游戏/版本名（`Minecraft.getVersion()`，如 `HBM Steamy魔改版` → `HBM STEAMY` + `魔改版`），副标题是当前中文阶段
- **右下**：**日志面板** — 五个级别计数徽章（`2 fatals` `103 errors` `672 warns` `2035 infos` `0 debugs`，各自配色）+ 最近 6 行日志（`[HH:mm:ss] [线程/级别]: 消息`，按级别着色行背景与文字）
- **底部**：主进度条 = 全局进度（5 个加载阶段加权、指数平滑、单调不回退），右上方显示全局百分比；主进度条正上方叠加 Forge 的各个进度条（最多 3 条，旧在上新在下），每条显示 `标题 — 当前项` + **该条自己的百分比** + 自己的 mini 条；Forge/原版内置文案已汉化，mod 自定义名称保留原文
- **背景**：可轮播图片 / 视频，切换用黑场过渡（见下）
- **字体**：jar 内置 Noto Sans SC 子集（SIL OFL 1.1），Java2D 抗锯齿渲染，平滑矢量字
- **稳定性**：接管渲染线程失败时自动退回 Forge 原生循环；兼容 mod 调用 `SplashProgress.pause()/resume()`（如 HBM 模型烘焙借用屏幕）与 `finish()` 收尾

## 截图（真实整合包运行）

视频背景播放中（用户素材 `紧急关机3成功.mp4`，78 个活动 mod 的整合包）：

![real video](docs/screenshots/real-video-playback.png)

叠加进度条与日志面板：

![real bars and logs](docs/screenshots/real-progress-logs.png)

加载结束后正常进入主菜单：

![real main menu](docs/screenshots/real-main-menu.png)

## 安装

1. 从 Releases 下载 `JDFTS-gamefix-1.0.0.jar`（或自行构建，见下），放进整合包的 `mods/` 目录（仅客户端）。
2. 正常启动游戏。
3. 可选：编辑 `config/jdfts_splash.properties`（首次运行自动生成），或往游戏根目录的 `jdfts_splash/` 放素材。

调试系统属性：`-Djdfts.splash.disable=true`（回到 Forge 原生加载屏）、`-Djdfts.splash.holdMs=8000`（100% 停留毫秒数，默认 450）。

## 背景素材（图片 / 视频）

游戏根目录下的 `jdfts_splash/` 文件夹（首次运行自动创建，里面带 `README.txt`）：

- **图片**：`.png .jpg .jpeg .bmp .gif` — 每张停留 `imageSeconds` 秒（默认 8）
- **视频**：`.mp4 / .m4v` — 播放到结尾后切下一个。解码优先用外部 **ffmpeg**（快、常见 MP4 均可）：依次查找 `-Djdfts.ffmpeg`、配置 `ffmpegPath`、`PATH`、游戏目录下的 `ffmpeg*` 文件夹；找不到 ffmpeg 时回退到 jar 内置的 JCodec 纯 Java 解码（仅 H.264，较慢）
- 视频经 ffmpeg 统一缩放到 **1280×720、按 16:9 居中裁切**后送进 GL，再按 cover 铺满屏幕（建议使用横屏 16:9 视频，无声播放）
- 按**文件名排序**轮播；切换素材用**黑场过渡**（淡出到黑 → 换素材 → 淡入，`fadeMs` 毫秒，默认 600）
- 素材上叠加深色蒙版（整体 55%，上下边缘更暗）保证前景文字可读；空文件夹用默认深色渐变
- 打不开的素材会记录一条 `WARN`（含根因链）并跳过；全部不可播时退回默认渐变，不会卡住界面

## 配置项（`config/jdfts_splash.properties`）

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `title` / `titleSuffix` | 空 / 空 | 右上标题；**留空 = 自动取游戏版本名**并拆成「英文大写主标题 + 中文后缀」。填了就固定用填的值 |
| `subtitle` | 空 | 留空 = 自动显示当前中文阶段；填了则固定 |
| `accent` | `E9EDF2` | 强调色 |
| `background` | `07090C` | 无素材时的底色 |
| `showTopBar` | `true` | 顶部遥测（仪表盘/CPU/FPS/标题）开关 |
| `showStage` | `true` | 阶段副标题开关 |
| `showLogs` | `true` | 右下日志面板开关 |
| `logLines` | `6` | 日志面板显示的最近行数（0–10） |
| `backgroundDir` | `jdfts_splash` | 背景素材目录（相对游戏根目录） |
| `imageSeconds` | `8` | 每张图片停留秒数 |
| `fadeMs` | `600` | 黑场过渡时长（毫秒，单向） |
| `videoFps` | `25` | 视频取帧帧率上限 |
| `ffmpegPath` | 空 | 可选：显式指定 ffmpeg 可执行文件；留空自动查找 |

## 工作原理

- **入口**：`com.jdfts.gamefix.core.GamefixCorePlugin`（`IFMLLoadingPlugin`，jar 清单 `FMLCorePlugin`）→ `SplashTransformer`。
- **注入点 1**：`net.minecraftforge.fml.client.SplashProgress$2#run()V`。原方法体整体移到 `jdfts$originalRun()`，`run()` 改为调用 `SplashController.takeOver(this)`——任何异常都会原样退回 Forge 行为。
- **注入点 2**：`SplashProgress#finish()` 里三处 `fontTexture/logoTexture/forgeTexture.delete()` 改成调用 `SplashController.safeDeleteTexture(Object)`。接管后 Forge 自己的三张启动贴图从未创建（字段为 null），原版 `finish()` 会在这里 NPE 并触发 `disableSplash` 崩溃/关掉启动屏。
- **渲染循环**：反射复用 Forge 的 `setGL()`/`clearGL()` 与 `SplashProgress.mutex`，自己画帧，`Display.sync(200)`。
- **暂停/恢复握手**：HBM 等 mod 在模型烘焙（`ResourceManager.init`）期间会调用 `SplashProgress.pause()/resume()` 借用屏幕。`pause()` 会阻塞在主线程等 Forge 的 `lock`；因此接管循环每帧 `Display.update()` 后检查 `SplashProgress.pause`，为 true 时执行 `clearGL()`（释放共享 GL 上下文并解锁 `lock`）再 `setGL()`（等 `resume()` 解锁后重新取回上下文），与 Forge 原版循环一致——否则主线程会永久卡死在 `pause()`，表现为加载界面未响应。
- **进度数据**：`ProgressManager.barIterator()`。
  - 全局：`LoadController#propogateStateMessage` 在 5 个状态各推一个 `steps = 活动 mod 数` 的 bar（标题来自 `FMLEvent.description()`：`Construction / PreInitialization / Initialization / PostInitialization / LoadComplete`），全局 = `(阶段序号 + step/steps) / 5`，指数平滑。
  - 多进度条：取全部活动 bar，最多显示最后 3 个；栈顶（最新）为「当前项」。
  - 汉化：`ProgressModel.ZH` 精确映射 Forge/原版硬编码的英文进度条文案（从 `Loader`、`Minecraft`、`SimpleReloadableResourceManager`、`ModelLoader` 字节码提取），mod 自定义名不译。
- **日志**：`LogFeed` 增量读 `logs/latest.log`（随机访问 + 偏移量），按 `[HH:mm:ss] [thread/LEVEL] [logger]: msg` 解析，统计 5 级计数并保留最近 600 行；不改 log4j 配置。
- **字体**：`TextRenderer` 用 `Font.createFont` 加载内置 TTF，`Graphics2D` 抗锯齿离屏渲染 → 纹理；按 `文本+字号` LRU 缓存（320 项）；`measure()` 走无纹理测量用于省略号裁剪。
- **背景**：`SplashBackdrop` 扫描目录 → 图片走 `ImageIO`；视频优先 `FfmpegVideo`（`ffmpeg -i 文件 -an -vf fps=N,scale=1280:720:force_original_aspect_ratio=increase,crop=1280:720 -f rawvideo -pix_fmt rgb24 pipe:1`，读线程按帧交给渲染线程，单帧槽 + 等待形成管道背压限速，失败再回退 JCodec），回退路径走 JCodec `AWTFrameGrab`（jar 内 `AACUtils` 已打补丁：AAC 的 esds 解析失败时返回 null 而不是抛异常丢掉整个视频轨）→ `GlTexture.update`（`glTexSubImage2D`）→ 按 cover 绘制；状态机 `PLAYING → FADE_OUT → 换素材 → FADE_IN → PLAYING`。
- **遥测**：`Runtime` 内存；CPU `com.sun.management.OperatingSystemMXBean#getSystemCpuLoad`（反射，250ms 采样）；FPS 为渲染线程每秒帧数。

## 接缝清单（游戏更新时逐条核对）

| 类型.成员 | 说明 | 参考代码（forge 1.12.2-14.23.5.2847） |
| --- | --- | --- |
| `SplashProgress$2.run()V` / `setGL()V` / `clearGL()V` | 被替换的渲染循环与上下文助手 | 反编译 `SplashProgress$2.java:34-307` |
| `SplashProgress.done` / `mutex` / `pause` | 结束标志 / 与主线程互斥 / 主线程借用屏幕的暂停标志 | `SplashProgress.java:42,72`，`pause()` 在 `ResourceManager.init` 调用 |
| `SplashProgress.fontTexture/logoTexture/forgeTexture` | `finish()` 清理的贴图字段（接管后为 null，需要空安全） | 2847 `SplashProgress.finish()` 字节码行号 662/663/664 |
| `SplashProgress.finish()V` | 加载结束收尾：`done=true` → `thread.join()` → 删贴图 | `FMLClientHandler.finishMinecraftLoading` 调用 |
| `ProgressManager.barIterator()` / `ProgressBar.getTitle/getMessage/getStep/getSteps` | 多进度条来源 | `ProgressManager.java:54-109` |
| `LoadController.propogateStateMessage` | 5 阶段各推一个 bar | `LoadController.java:148-155` |
| `FMLEvent.description()` | 阶段 bar 标题 | `FMLEvent` 字节码 |
| `Minecraft.getVersion()` | 标题自动取游戏版本名（`launchedVersion`） | `Minecraft.class` 字段 `launchedVersion` |
| Forge/原版进度文案 | 汉化映射表来源 | `Loader` / `Minecraft` / `SimpleReloadableResourceManager` / `ModelLoader` 字节码字符串 |
| `logs/latest.log` 行格式 | 日志面板解析 | 实际运行日志 |

## 构建

环境：JDK 8 + Gradle 4.10.3（ForgeGradle 3.0.197；wrapper 4.9 下载易卡，可直接用本机缓存）：

```bash
JAVA_HOME="<你的 JDK8>" gradle build
# 产物：build/libs/JDFTS-gamefix-1.0.0.jar（已 reobf，含 FMLCorePlugin 清单、内置字体、shaded JCodec）
```

- 依赖：`org.jcodec:jcodec:0.2.5` + `jcodec-javase:0.2.5`（从 maven.aliyun.com 镜像解析，shade 进 jar；`AACUtils` 用 `src/main/java/org/jcodec/codecs/aac/AACUtils.java` 修补版替换）。
- `gradle runPreview`：离线渲染 4 帧到 `preview/*.png`。
- 构建用 `net.minecraftforge:forge:1.12.2-14.23.5.2859`（2847 在 Forge maven 没有 `userdev3`），产物对 2847 实测可用。

## 修复记录

- **加载界面卡死/未响应**：线程栈证实主线程停在 `com.hbm.main.ResourceManager.init → SplashProgress.pause() → lock.lock()`，而接管线程一直持有 Forge 的 `lock`（`setGL()` 拿的锁）且从不检查 `pause`。修复：每帧 `Display.update()` 后按 `pause` 标志执行 `clearGL()`/`setGL()` 握手。
- **进入主菜单时崩溃**：`SplashProgress.finish()` 调用 `fontTexture.delete()`（2847 字节码行号 662）NPE，触发 `disableSplash` 并自动把 `config/splash.properties` 写成 `enabled=false`。修复：ASM 把三处贴图清理改为 `safeDeleteTexture(Object)`；若曾被写坏，把 `config/splash.properties` 的 `enabled` 改回 `true`。
- **视频打不开 `RuntimeException: IllegalArgumentException`**：JCodec 解析 MP4 音频轨 `esds`（AAC descriptor）时 `Buffer.position` 抛异常，导致整个视频轨被丢弃；且纯 Java 解 2560×1564 仅约 10–15fps。修复：优先外部 ffmpeg 解码并缩放到 1280×720；jar 内 `AACUtils` 打补丁供无 ffmpeg 时回退。
- **不可播素材反复重试**：全部素材失败后置 `gaveUp` 并退回默认渐变背景。

## 第三方组件与许可

| 组件 | 用途 | 许可 | 说明 |
| --- | --- | --- | --- |
| JCodec 0.2.5（含 jcodec-javase） | 无 ffmpeg 时的内置视频解码 | BSD 2-Clause（见 `docs/licenses/JCodec-BSD-2-Clause.txt`） | 已 shade 进 jar；`org.jcodec.codecs.aac.AACUtils` 经修改（解析失败返回 null 而非抛异常） |
| Noto Sans SC（子集） | 界面中文/英文矢量字体 | SIL Open Font License 1.1（见 `docs/licenses/NotoSansSC-OFL-1.1.txt` 及 `src/main/resources/assets/jdftsgamefix/fonts/OFL.txt`） | 已嵌入 jar 的资源文件 |
| Minecraft Forge MDK 模板文件 | 构建脚本基础 | LGPL 2.1 等（见 `docs/forge-mdk/`） | 仅作模板；Forge/Minecraft 代码本身不包含在仓库中 |

## 已知限制

- 仅面向 **1.12.2 Forge**（目标整合包 14.23.5.2847）。
- 视频体验取决于 ffmpeg：自动找到 ffmpeg 时流畅播放常见 MP4；找不到时回退内置 JCodec（仅 H.264，纯 Java 较慢，高清视频约 10–15fps）。可把 `ffmpeg.exe` 放到游戏根目录或任意 `ffmpeg*` 文件夹，或在配置里写 `ffmpegPath=`。
- 视频统一按 **16:9 居中裁切**后铺满屏幕；竖屏视频会被裁掉上下大部分，建议使用横屏视频；视频无声播放。
- 汉化只覆盖 Forge/原版内置进度文案；mod 自己 push 的进度条名称、mod 名、日志原文保持原样。
- 日志面板只读 `logs/latest.log`（相对游戏目录）；读不到时显示空面板。
- 标题自动取 `--version`（启动器传入的版本名）；如果启动器传的是 `1.12.2` 这类纯版本号，则回退默认 `HBM STEAMY / 魔改版`，也可在配置里手动指定。
- 主线程在 `pause()` 期间由 mod 自己占用屏幕，期间短暂仍可能出现系统"未响应"，`resume()` 后自动恢复；这是 Forge 暂停机制的固有表现。
