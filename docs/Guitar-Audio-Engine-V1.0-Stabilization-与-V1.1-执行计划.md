# Guitar Audio Engine V1.0 Stabilization + V1.1 演进执行计划（基于 `bc2ab67` 定点红队审计）

- **状态**：Wave A / Wave B / Wave C / REL-01 / REL-02 **已落地并通过自动化门禁验收**（Wave D 真机矩阵待真机连接实测签收）
- **基线提交**：`main @ bc2ab67` -> 本次升级至 `v3.4.0-beta1` (`versionCode = 7`)
- **关联文档**：
  - [Guitar-Audio-Engine-V1.0-技术架构升级方案.md](./Guitar-Audio-Engine-V1.0-%E6%8A%80%E6%9C%AF%E6%9E%B6%E6%9E%84%E5%8D%87%E7%BA%A7%E6%96%B9%E6%A1%88.md)
  - [DaishuTuner-合规开源音频替代与演进路线图.md](./DaishuTuner-%E5%90%88%E8%A7%84%E5%BC%80%E6%BA%90%E9%9F%B3%E9%A2%91%E6%9B%BF%E4%BB%A3%E4%B8%8E%E6%BC%94%E8%BF%9B%E8%B7%AF%E7%BA%BF%E5%9B%BE.md)

---

## 一、文档定位与原计划覆盖度核对（差距矩阵）

在 `bc2ab67` 合入并推送后，结合外部（OpenAI）静态代码评审意见及针对 C++ 实时音频线程安全、Oboe 生命周期、`.gbank` 并发加载、`GPL1` 调度器与 Kotlin 调用链的定点红队审计，先明确“原有方案是否已经覆盖”以及“本次正式补齐的内容”：

| 维度 | 原方案（`Guitar-Audio-Engine-V1.0-技术架构升级方案.md`）覆盖情况 | 本次正式补齐与冻结入计划的内容 |
|---|---|---|
| **宏观音源扩容 & DSP** | **已包含**：Wave 2 规划了 72 条木吉他、30 条原声鼓、12 条贝斯、`.gbank` (`stb_vorbis` Ogg)、1024-pt Short Body IR 卷积、App 内 A/B 切换，Wave 4 规划了外放/耳机双混音与真机 30 分钟 `0 xrun` 压测。 | 保持原定技术路线不推倒重来，拆细为可执行、可盲听验收的 **V1.1 增量演进（Wave B）**。 |
| **`bc2ab67` 底层稳定性与线程安全** | **未包含**：原文档止步于架构设计与 Wave 1 原型目标，未覆盖 `bc2ab67` 落地代码已暴露的实时回调/跨线程竞态与设备生命周期缺陷。 | **新增 Wave A（`AE-101`～`AE-105` + 红队 `R-1`～`R-5`）**：集中修复 4 项已核实 P1 问题及 5 项红队深挖的隐蔽并发/生命周期风险。 |
| **双引擎可观测诊断面板** | **未包含**：虽在 Wave 2 提过 A/B 切换，但缺少真机“Native Oboe vs Legacy Kotlin”实际激活状态与实时指标可视化界面。 | **新增 `AE-106`**：设计并落地 **Audio Engine Diagnostics 诊断面板**（实际采样率、Burst/Buffer、SharingMode、XRun、音区数、输出路由与 Debug A/B 切换）。 |
| **V1.1 渐进式音源补齐** | **部分包含（偏重录导向）**：原 Wave 2 计划直接替换成 72 锚点全集，易导致工程战线拉长。 | **调整为渐进扩展（`AE-111`～`AE-115`）**：保留尼龙弦 V1，优先增量补齐 **Steel String V1（3 力度 × 2 RR）**、**贝斯中高把位原声采样（去大幅移调）**、**完整原声架子鼓**，并前置打通 `findZone(..., velocity)` 接口。 |
| **曲库 L1/L2/L3 分级与精品化** | **未包含**：仅定义了编曲引擎与曲库数量，未建立曲谱人工精修分级验收标准。 | **新增 Wave C（`AE-121`～`AE-125`）**：建立 `L1 / L2 / L3` 三级质量标准，优先把 5 首旗舰展示曲做到 L3 逐音精修。 |
| **版本号统一与自动化 CI** | **未包含**：`build.gradle.kts` (`3.3.0-beta1`)、`README.md` (`v3.2`) 与 APK 文件名 (`v3.4.0`) 不一致，且仓库缺少 `.github/workflows/` CI 门禁。 | **新增 `REL-01` & `REL-02`**：统一版本号为 `3.4.0-beta1`，建立 GitHub Actions CI 自动执行 Python `pytest`、C++ `ctest` 与 Android `assembleDebug testDebugUnitTest`。 |

---

## 二、`bc2ab67` 五大范围定点红队审计清单（已冻结修复规格）

经逐行源码核查，`bc2ab67` 中外部评审指出的 **4 项 P1 问题全部属实**，同时红队审计额外定位到 **5 项高隐蔽性风险（R-1～R-5）**，共 9 项均纳入 Wave A 一次性收口：

### 2.1 OpenAI 评审已核实的 4 项 P1 问题

| 编号 | 对应任务 | 代码位置与实证根因 | 冻结修复方案 |
|---|---|---|---|
| **P1-1** | `AE-102` | [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) L126–L138：`onAudioReady()` 实时音频回调中检测到 xrun 后直接调用 `audioStream->setBufferSizeInFrames(curBuf + burst)`，不仅在 RT 线程引入不可预测耗时与潜在系统锁，且仅受 `cap` 约束无合理上限，易导致缓冲区持续膨胀。 | RT 回调仅执行无锁原子写入（`xrunCount_`、`framesPerBurst_`、`bufferSizeFrames_`、`bufferCapacityFrames_`）并置位 `needBufferTune_`；由非实时控制/轮询线程在 `streamMutex_` 保护下调优 `setBufferSizeInFrames()`，上限锁死 `std::min(capacity, burst * 6)`，并记录调优前后的 xrun 变化。 |
| **P1-2** | `AE-101` | [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) L107, L116, L124 与 [MixingBus.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/MixingBus.h) L51：JNI 后台线程调用 `mixingBus_.setRealGuitarSamplesActive(...)` 写入普通非原子 `bool realGuitarSamplesActive_`，而 RT 回调并发读取，构成 C++ 数据竞争（UB）。 | 在 `EngineTypes.h` 新增 `CmdType::SET_REAL_SAMPLES_ACTIVE`，由非实时侧通过 `SpscRingBuffer` 入队，统一在 RT 线程 `handleCommand()` 内安全切换渲染状态。 |
| **P1-3** | `AE-103a` | [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) L142–L158：`onErrorAfterClose()` 使用 `std::thread([this]() { ... }).detach()` 后台重连。若对象同时析构或阻塞于 `streamMutex_`，detached 线程访问已销毁的 `this` 构成 UAF。 | 移除 `.detach()`，在 `OboeAudioDriver` 内建立受对象生命周期严格托管的可 `join` 重连工作线程（`std::mutex` + `std::condition_variable` + `closing_` + `reconnectRequested_`），在 `stopAndClose()` 析构前显式置位关闭并 `join()` 等待其完全退出。 |
| **P1-4** | `AE-104` | [GuitarAudioEngine.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/GuitarAudioEngine.kt) L75–L83 与 [NativeOboeAudioEngine.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt) L182–L205：`GuitarAudioEngineFactory.create()` 在 `MainActivity.onCreate()` 时即调用 `ensureStarted()` 开启 Oboe 流，但 `transportPoller` 仅在 `wakeForAudio()` 启动；用户仅停留在调音台不发声时音频流永久空转耗电。且 [MainActivity.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/MainActivity.kt) 缺少 `onStop()` 后台暂停钩子。 | `Factory.create()` 探测可打开/确认驱动就绪后立即 `pauseStream()`（或按需首次发声再打开）；每次发声统一经 `wakeForAudio()` 恢复流并挂载 500ms 静音自动 `pause` 轮询；在 `MainActivity.onStop()` 非播放状态下强制暂停流。 |

### 2.2 定点红队审计额外深挖的 5 项隐蔽缺陷（R-1 ～ R-5）

| 编号 | 对应任务 | 代码位置与实证根因 | 冻结修复方案 |
|---|---|---|---|
| **R-1** | `AE-103b` | [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) L34–L35：`openStreamLocked()` 在耳机/蓝牙重连后无条件调用 `core_.prepare(sr)`，而 [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) L41–L50 会重置所有在振琴弦/鼓声部并重新配置 `MixingBus` 缓冲，导致热插拔重连打断延音与播放状态。 | 拆分 `prepare(sr)` 与非破坏性 `syncSampleRate(sr)`：若重连前后采样率一致（如均为 `48000 Hz`）则保留声部与调度游标无缝续播；仅在采样率真正改变时重算滤波系数与时基。 |
| **R-2** | `AE-105a` | [SampleBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/SampleBank.cpp) L22–L35 与 [NativeOboeAudioEngine.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt) L329–L338：`publishBuilder()` 仅保留 4 次旧快照即 `delete retiredStorages_.front()`。当兜底加载 12 个散装 WAV 循环触发 12 次交换且此时恰好有琴弦声部持有 `const SampleZoneData*` 发声（可达 1.5s），将引发采样内存 UAF。 | ① 增加 `beginBatchRegistration()` / `commitBatchRegistration()` 批量提交，多音区只触发一次指针发布；② `retiredStorages_` 引入“安全回收纪元”（记录发布时的 `sampleCounter`，仅当采样时钟推进超过 `3 * sampleRate` 且无活跃声部跨越旧纪元，或 `activeVoices == 0` 时才回收释放）。 |
| **R-3** | `AE-105b` | [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) L82–L100：`loadPlaybackPlanGpl1()` 固定按 `(nextWritePlanSlot_ + 1) % 4` 轮转槽位，未校验 `EventScheduler::activeSlot_` 当前正在 RT 线程读取哪个槽位，高频切歌或重编译存在覆写正在读取槽位的理论窗口。 | 维护 `std::atomic<int32_t> activePlanSlot_{-1}` 与 `pendingPlanSlot_{-1}`；非 RT 侧写入挑选空闲槽位时跳过正在被 RT 调度器使用的槽位，再原子提交命令。 |
| **R-4** | `AE-105c` | [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) L419–L444：`renderSubBlock()` 调度 `GPL1` 事件时忽略了 `ev.durationTicks` 字段（如 Lead 固定传 `1.08s`、Guitar 固定传 `1.45s`、Bass 固定传 `1.25s`），导致长短音与八分/附点颗粒度丢失。 | 按 `(static_cast<double>(ev.durationTicks) * 60.0) / (bpm * speed * ppq)` 实时换算持续时间，并保留吉他/贝斯自然的最小起音与最大余振边界（Lead `0.25s–2.2s`、Guitar `0.35s–2.5s`、Bass `0.30s–2.4s`）。 |
| **R-5** | `AE-105d` | [NativeOboeAudioEngine.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt) L314–L342, L632–L638：`loadBundledSamplesAsync()` 在 `workerExecutor` 中读取局部变量 `h = nativeHandle` 后执行资产解压与 JNI 调用；若主线程此时触发 `shutdown()` 调用 `nativeDestroy(h)`，后台 JNI 指针会悬垂崩溃。 | 引入 `ReentrantReadWriteLock` 守护 `nativeHandle`：所有后台 JNI 调用持读锁并在锁内校验 `nativeHandle != 0L`；`shutdown()` 先拒绝新任务、等 `workerExecutor` 排空并持写锁再清零句柄并 `nativeDestroy(h)`。 |

---

## 三、四波次（Wave A – Wave D）与发布工程（REL）冻结排期

> **主线定义**：**Guitar Audio Engine V1.0 Stabilization + V1.1 Sound & Content Upgrade**（基于 `bc2ab67` 增量修复与扩展，不推倒重来）。

### Wave A：原生引擎稳定性收口、可观测诊断与 CI（最高优先级 P0｜预计 2–3 天）

| 任务 ID | 涉及模块 / 文件 | 核心交付物 | 量化验收标准 |
|---|---|---|---|
| **AE-101** | `EngineTypes.h`, `AudioEngineCore.*`, `MixingBus.h` | 新增 `CmdType::SET_REAL_SAMPLES_ACTIVE`，清理 `realGuitarSamplesActive_` 跨线程裸 `bool` 读写 | ThreadSanitizer / 并发高频加载测试 0 Data Race；macOS `ctest` 0 告警 |
| **AE-102** | `OboeAudioDriver.*`, `GuitarEngineJni.cpp` | 移出 `onAudioReady()` 内 `setBufferSizeInFrames`；回调仅原子记账，控制线程带上限（`min(cap, burst*6)`）调优 | 静态检查回调内 0 Oboe 流控 API；`bufferSizeFrames <= min(cap, burst*6)` 断言通过 |
| **AE-103** | `OboeAudioDriver.*`, `AudioEngineCore.*` | 可 `join` 重连控制线程替代 `.detach()`；`openStreamLocked()` 同采样率下采用无损 `syncSampleRate(sr)` | 连续构造/重连/析构压测 100 次 0 崩溃/0 泄漏；耳机拔插后延音不断档 |
| **AE-104** | `GuitarAudioEngine.kt`, `NativeOboeAudioEngine.kt`, `MainActivity.kt` | Oboe 冷启动懒就绪（不空转）；首次发声唤醒 + 500ms 自动 `pause`；`onStop()` 后台非播放态暂停流 | 停留在调音台页面不点击发声 10s 内 Oboe 流处于 Pause/Idle 状态 |
| **AE-105** | `SampleBank.*`, `AudioEngineCore.*`, `NativeOboeAudioEngine.kt` | `SampleBank` 纪元延迟回收 + 批量注册 + `findZone` 补齐 `uint8_t velocity` 参数；`PlanSlot` 防覆盖；`GPL1 durationTicks` 换算；`ReentrantReadWriteLock` 句柄锁 | `ctest` 新增“播放期间热替换 SampleBank 100 次 + 高频切歌 + shutdown 并发”测试全绿 |
| **AE-106** | `NativeGuitarEngineBridge.kt`, `GuitarAudioEngine.kt`, `ToolkitScreen.kt` (或设置诊断弹窗), 单测 | **Audio Engine Diagnostics 诊断面板**：实时读取展示 Active Engine、`AudioApi`、`SharingMode`、采样率、`Burst`/`Buffer`/`Cap`、`XRunCount`、`LoadedZones`、输出路由，支持 Debug 构建一键 A/B 切换 Native/Legacy | Android UI 直观可读全部诊断字段；JVM 单测校验 Native 与 Legacy 同谱播报/速度/移调/MuteMask 一致 |
| **REL-01** | `android-app/app/build.gradle.kts`, `README.md` | 统一版本号为 `3.4.0-beta1`（`versionCode` 同步递增），对齐文档与发布 APK 命名 | Gradle、README、归档 APK 版本号三方完全一致 |
| **REL-02** | `.github/workflows/audio-engine-ci.yml`（新增） | GitHub Actions 自动化 CI：每次 Push / PR 运行 Python `pytest`、host C++ `ctest` (`guitar_engine_bench`)、Android `assembleDebug testDebugUnitTest` | GitHub Actions 远端 CI 绿灯作为后续合入强制门槛 |

---

### Wave B：V1.1 音源质量升级（第二优先级 P1｜预计 5–7 天）

| 任务 ID | 涉及模块 / 文件 | 核心交付物 | 量化验收标准 |
|---|---|---|---|
| **AE-111** | `data/scripts/`, `.gbank`, `SampleBank.*` | 保留 `Nylon Guitar V1`；新增 `Steel String V1` 民谣钢弦原型（3 力度层 `p/mf/ff` × 2 RR），并在 C++ `SampleBank` 集成 `stb_vorbis`（Public Domain/MIT）支持 `.gbank` `codec=1` Ogg 压缩 | 钢弦扫弦与分解瞬态亮度与真实质感明显提升；APK 音源增量 `< 3 MB` |
| **AE-112** | `SampleBank.cpp`, `EngineTypes.h` | 落地完整 `findZone(midi, instr, velocity, rrSeed, articulation)`：力度层精确区间匹配 + RR 轮换 + Neighbor-Zone 借用与跨层音量校准 | 同音连弹 + 轻重扫弦力度动态可辨、无断层与突兀音色跳变 |
| **AE-113** | `data/scripts/build_cc0_gbank_v1.py`, `.gbank` | `Finger Bass V1.1` 补齐中高把位（E1–G3 至少每 3 半音独立原始录音锚点），淘汰同一 `D#` 样本大跨度移调方案 | 任意常用贝斯音最大移调跨度 `<= 3` 半音；音区音色连贯无“橡皮筋味” |
| **AE-114** | `data/scripts/`, `DrumSynthBank.*`, `AudioEngineCore.cpp` | `Acoustic Drum V1` 新增真实原声架子鼓（`Kick`、`Snare`、`Closed Hi-Hat`、`Open Hi-Hat`、`Crash`、`Ride`），与既有箱鼓按曲风动态映射；同步接入 1024-pt Short Body IR 卷积 | 流行/摇滚曲风下鼓组真实瞬态与动态成型，与木吉他、贝斯融洽不打架 |
| **AE-115** | `studio-backend/sample_pack_builder.py`, `MANIFEST.json` | 打包器强制校验单区最大移调跨度、首帧起音静音 `< 5ms`、音准 `|cents| <= 2.0` 与全链路商业许可证白名单审计，自动化生成/核验 `MANIFEST.json` | 打包脚本 0 警告通过；`pytest` 覆盖坏许可/高移调跨度拦截回归 |

---

### Wave C：曲库三级标准与 5 首旗舰曲 L3 精修（第三优先级 P1｜预计 5–7 天）

| 任务 ID | 涉及模块 / 文件 | 核心交付物 | 量化验收标准 |
|---|---|---|---|
| **AE-121** | `data/scripts/`, `catalog.json`, `SongModels.kt` | 定义曲库分级元数据 `qualityTier`（`L1` 规则伴奏 / `L2` 人工修订 / `L3` 逐音精修旗舰），率先将 **《送别》《卡农》《爱的罗曼史》《绿袖子》《日升之屋》** 5 首核心曲重制为 **L3** | 5 首旗舰曲每小节四轨均完成人工对照试听与精修标注 |
| **AE-122** | `famous_songs_db.py`, `PlaybackPlanCompiler.kt` | 5 首旗舰曲 `Lead` 主旋律、节奏时值与 `tabMeasures` 逐音把位/弦序 100% 对齐校核，消除过稀旋律事件 | 播放光点、六线谱把位与实际听到主旋律逐拍对齐无错音 |
| **AE-123** | `famous_songs_db.py`, `ai_groove_arranger.py` | 补齐和弦转位（Slash Chords，如 `C/G`、`G/B`）与经过音（Passing Bass）进行 | 贝斯线具备明确和声走向与旋律性推进感 |
| **AE-124** | `ai_groove_arranger.py`, `catalog.json` | 为 5 首旗舰曲定制前奏/主歌/副歌/尾奏段落动态曲线（力度递增、副歌鼓组加花与切音、特定击勾弦/滑音/闷音技法标记） | 全曲听感有明显的段落起伏，无“固定循环节拍器”机械感 |
| **AE-125** | `catalog.json`, `MANIFEST.json` | 逐首核对并登记 5 首 L3 曲目公版原谱来源、改编版权声明与校验脚本断言 | 公版/自制编配依据完整可追溯，无未核验来源 |

---

### Wave D：Android 真机矩阵与回环质量验收（发布前强制门禁 P0｜预计 3–4 天）

| 任务 ID | 验收范围 | 执行方式（依托 `AE-106` 诊断面板） | 发布放行门槛 |
|---|---|---|---|
| **AE-131** | **低 / 中 / 高端 Android 设备矩阵** | 覆盖至少 3 档机型（如低端联发科/骁龙 6 系、中端 7/8 系、高端旗舰 Android 12–15） | 记录各机型实际激活引擎、SharingMode（Exclusive/Shared）及 Burst 大小 |
| **AE-132** | **外放与耳机双预设听音校准** | 实测手机单扬声器外放、3.5mm/Type-C 有线耳机与蓝牙 A2DP 下的低频/清晰度与防削波平衡 | 外放不破音、耳机声场自然不过刺 |
| **AE-133** | **延迟与 XRun 遥测记录** | 通过诊断面板与回环录音标定各机型从触发指令到出声往返时延及 XRun 计数 | 低延迟路径激活正确，高负载扫弦切歌无明显卡顿 |
| **AE-134** | **30 分钟持续高密播放长稳压测** | 连续循环播放 L3 旗舰四轨高密编曲 30 分钟以上，期间穿插调速、变调与耳机/蓝牙热插拔 | 全程无崩溃、无 ANR、无明显爆音，目标 `xrunCount == 0`（或偶发后自恢复不扩大） |
| **AE-135** | **Native / Legacy 回退与一致性格验** | 使用诊断面板 A/B 开关强制切换回 Legacy 引擎对比核心曲目 | 速度、移调、静音轨逻辑一致，Fallback 不崩溃不静音 |

---

## 四、明确暂缓项（ROI 聚焦原则）

在 **Wave A – Wave D** 全部闭环验收通过前，**暂不投入**以下重型功能，避免在底层与核心音色尚未打透时分散战线：
1. **暂不做端云重型音频分离模型**（Demucs / Mel-Band RoFormer 线上大规模推理编排，保持已有 Clean-Room 接口预留即可）；
2. **暂不做复杂全双工自适应回声消除 AEC**（当前已用“未插耳机跟弹时自动压低 GUITAR 伴奏轨 + 突出鼓贝斯骨架”作为高性价比过渡方案，待 Wave A–D 稳定后再推进 Wave 4 硬件参考谱减）；
3. **暂不大规模重录商业级多琴体巨型音源库**（待 V1.1 钢弦 + 真鼓 + 贝斯补齐验证用户留存与听感跃升后，再规划 V2/V3）。

---

## 五、音乐引擎当前评估与四层解耦可持续迭代更新机制

### 5.1 本轮改造后音乐引擎是否还需要升级优化？
1. **底层架构（Wave A 后结论）**：**不需要推倒重来，也不建议短期转向 JUCE / GPL Rubber Band / madmom。** `C++17 + Oboe + SPSC + SampleClock + 960PPQ GPL1 Scheduler + Hybrid Waveguide/PCM + 1024-pt Partitioned FFT Body IR` 已满足零回调分配（`allocs = 0`）、sub-sample 精准调度（误差 `<= 1 sample`）及商业开源合规要求。
2. **中长期仍有清晰优化空间**：
   - **Wave 4 真实硬件全双工（Duplex Oboe）与参考谱减**：解决不插耳机高音量外放跟弹的纯软件回声抑制；
   - **连音与推/滑弦滑音曲线细腻度**：基于 6 弦物理状态机进一步细化滑音/推弦音高滑变插值与制音残响包络；
   - **`.gbank` `stb_vorbis` Ogg 编码（codec=1）**：当前 Wave B 已以clean-room `4-bit IMA-ADPCM (codec=2)` 在 `1.23 MB` 体积内装下 **107 条 48kHz CC0 真实采样音区**；未来若扩充到 V2/V3（250+ 音区、长延音采样或双麦位立体声），可引入 `stb_vorbis` 进一步压缩体积 3 倍；
   - **L3 精修曲库滚动扩容**：当前先精修 5 首旗舰曲，后续按用户热度每周滚动升级更多曲目。

### 5.2 如何实现低风险、零发版延迟的持续迭代更新（四层解耦通道）

```text
Layer 4 · 曲库与编曲规则层 (catalog.json / .gpl1 / AI Groove 模板)  ──▶ App 热同步 /assets 增量下发（小时级迭代）
Layer 3 · .gbank 音源资产层 (PCM16 / IMA-ADPCM + MANIFEST.json)      ──▶ App `filesDir/ota_audio/active.gbank` OTA（日/周级，CRC32 兜底回退）
Layer 2 · 端侧诊断与灰度开关 (Diagnostics Panel + Switchable Proxy)   ──▶ 实测 Burst/Buffer/XRun + Debug 1键 Native/Legacy A/B
Layer 1 · C++17 ABI 内核与 CI 门禁 (libguitar_engine.so + CI Workflow)──▶ 双周/月级随 APK 发版，受 pytest + ctest + Gradle 强门禁保护
```

1. **`.gbank` OTA 热替换闭环（已落地）**：服务端提供 `/api/audio/sample-pack/meta`（SHA-256 + 版本）与 `/api/audio/sample-pack/download`；Android `NativeOboeAudioEngine` 启动时优先校验加载 `filesDir/ota_audio/active.gbank`，下载或 CRC32 异常时自动删除损坏包并无缝回退 APK 内置 `guitar_v1.gbank`，用户零感知不停摆。
2. **曲谱内容独立迭代（已落地）**：`CatalogRepository` 支持局域网/云端 `/api/catalog` 热同步，`L1 -> L2 -> L3` 分级标注清晰可见，L3 旗舰曲改动直接热推即可生效。
3. **CI 与量化门禁保护（已落地 [audio-engine-ci.yml](file:///Users/zhengpingli/work/guitatuna/.github/workflows/audio-engine-ci.yml)）**：每次代码或音源提交自动触发三道硬门槛（Python `pytest` + C++ `ctest` + Android NDK/Kotlin 单测）。
