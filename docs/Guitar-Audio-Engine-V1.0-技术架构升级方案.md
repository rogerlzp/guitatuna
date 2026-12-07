# Guitar Audio Engine V1.0 产品与技术架构升级方案（冻结版）

- **文档状态**：V1.0 冻结基线（对应仓库 `v3.3.0-beta1` 起步，支撑 Wave 1 ~ Wave 4 演进）
- **适用范围**：Android 原生音频引擎（`com.daishu.tuner` / `com.guitatuna.app`），预留 iOS `AudioUnit` 与 macOS 离线回归测试平台适配接口
- **核心定位**：`自研 C++17 Guitar Audio Engine + Google Oboe 低延迟 I/O + 真实采样/物理建模混合音源 + 独立编曲引擎`

---

## 一、产品定位与三级演进目标

我们不从零制造一个完整的商业 DAW（数字音频工作站），而是围绕**吉他播放、练习与实时交互**构建独立、可扩展的音频核心：

1. **第一优先级 · Level 1（专业级音乐播放品质）**：用户不弹琴、只听伴奏，也能感受到真实乐器的质感、节奏稳定性、空间层次与动态（对标 Yousician、Ultimate Guitar Official）。
2. **第二优先级 · Level 2（真实的吉他演奏体验）**：点击和弦、播放六线谱时，能听出真实的扫弦动力学、指弹分解、击弦（Hammer-on）、勾弦（Pull-off）、滑音（Slide）、推弦（Bend）、揉弦（Vibrato）与护弦闷音（Palm Mute）。
3. **第三优先级 · Level 3（实时交互与智能音乐能力）**：低延迟跟弹、外放抗伴奏串音的麦克风识别、实时评分、变速不变调（`0.75x–1.5x`）与 AI 分轨接入底座。

### 三条工程边界
1. **不从零造所有 DSP**：复杂音频拉伸（Signalsmith Stretch，MIT）、FFT（`pffft` / 卷积）、分轨模型（Demucs/RoFormer）优先评估集成成熟实现；实时调度、6 弦物理状态机、技法引擎与混音总线牢牢掌握在自己手中。
2. **音频基础设施 ≠ 音乐产品引擎**：Oboe 仅解决低延迟音频 I/O，不决定木吉他是否像真琴、击勾弦是否连贯。
3. **首阶段聚焦 Android 木吉他练习场景**：先做穿、做稳 Android 真机表现与 macOS 离线量化验证，同时通过纯 C++17 内核为未来 iOS `AudioUnit` 保留干净边界。

---

## 二、现有代码逐模块审计清单（基线：`v3.3.0-beta1`）

| 现有模块 | 当前位置 | 现状评估 | V1.0 演进决策 |
|---|---|---|---|
| `AndroidGuitarAudioEngine.kt` | `app/src/main/java/com/guitatuna/app/core/AndroidGuitarAudioEngine.kt` | 已做 48kHz 混音线程、空闲休眠与采样级节拍时钟，但存在 `AudioTrack` 高缓冲（≥16KB ≈ 85ms+）、混音循环堆分配及 `songVoiceCache` 静态缓存锁死表现力的问题 | **提取契约 + 降级兜底**：抽离 `GuitarAudioEngine` 接口；旧类实现该接口作为 Native 加载失败或兼容回退；废弃 `songVoiceCache` 静态死数组缓存机制 |
| `AcousticGuitarSynthesizer.kt` | `app/src/main/java/com/guitatuna/app/core/AcousticGuitarSynthesizer.kt` | 含 1 阶 Thiran 分数延迟、双极化琴弦模型、8 模态箱体 EQ、`SampleZoneBank`（4 点 Hermite 插值）与 `WavSampleParser`；但采样与物理建模为“二选一开关”，无实时状态延续 | **保留单测参考 + 内核下沉**：保留纯 Kotlin 版支撑既有 JVM 回归单测；核心算法迁入 C++ 并升级为有状态的 `WaveguideStringVoice` 6 弦 Hybrid 状态机 |
| `SongBackingSequencer.kt` | `app/src/main/java/com/guitatuna/app/core/SongBackingSequencer.kt` | 已将四轨事件从 UI `delay(45ms)` 迁移到采样块推进，但仍运行在 JVM 线程，全表线性扫描 $O(N)$，无独立编曲层 | **职责拆分**：非实时编曲编译交给 Kotlin `PlaybackPlanCompiler` / `ArrangementCompiler`，实时 $O(1)$ 游标调度下沉到 C++ `EventScheduler` |
| `MobileMasteringProcessor.kt` | `app/src/main/java/com/guitatuna/app/core/MobileMasteringProcessor.kt` | 实现了心理声学低音激励、4 通道 Hadamard FDN 混响、2.5:1 胶合压缩与 C1 软膝限制器 | **下沉并分轨化**：迁移至 C++ `MixingBus`，拆分吉他总线（含 Short Body IR 卷积）与主总线，并支持外放/耳机设备路由自适应 |
| `guitatuna_dsp.cpp` / `NativeGuitarFxBridge.kt` | `app/src/main/cpp/guitatuna_dsp.cpp` | 已有 NDK CMake + 16KB 页对齐配置与单效果链 | **保留兼容**：保留 `libguitatuna_dsp.so` 兼容现有 FX 内录；新建独立模块 `libguitar_engine.so` 承载完整引擎 |
| `PitchDspEngine.java` / `ChordDetectorEngine.java` / `OnlineScoreFollower.kt` | `app/src/main/java/com/guitatuna/app/core/` | 已具备 MPM + 缺基频重建与调音状态机回归测试；但跟弹靠系统语音 `AcousticEchoCanceler` 与 `System.currentTimeMillis()` 对齐 | **Wave 4 升级**：统一共享 Native `SampleClock` 与硬件时间戳校准；取消系统语音 AEC，改用参考伴奏环形缓冲 + 频谱相减 |
| `TunerScreen` / `SongDetailScreen` / `ToolkitScreen` / `LibraryScreen` / `CourseScreen` | `app/src/main/java/com/guitatuna/app/ui/screens/` | 均直接依赖具体类 `AndroidGuitarAudioEngine` | **面向接口编程**：统一改为依赖 `GuitarAudioEngine` 接口，由 `GuitarAudioEngineFactory` 注入 |

---

## 三、目标架构与核心类图

### 3.1 分层架构图

```mermaid
flowchart TD
    subgraph KotlinLayer["Kotlin 业务与编曲层 (非实时线程)"]
        UI["UI Screens (Tuner / SongDetail / Toolkit / Library / Course)"]
        Factory["GuitarAudioEngineFactory"]
        Interface["interface GuitarAudioEngine"]
        Legacy["AndroidGuitarAudioEngine (Legacy Fallback)"]
        NativeEngine["NativeOboeAudioEngine"]
        Arranger["ArrangementCompiler (风格/转位/过门编曲)"]
        PlanCompiler["PlaybackPlanCompiler (输出 GPL1 二进制流)"]
        AssetLoader["Sample & .gbank Loader (assets/samples)"]

        UI --> Interface
        Factory --> Interface
        NativeEngine -.->|implements| Interface
        Legacy -.->|implements| Interface
        NativeEngine --> Arranger --> PlanCompiler
        NativeEngine --> AssetLoader
    end

    subgraph JniBoundary["JNI 与无锁边界 (零回调/零阻塞)"]
        Bridge["NativeGuitarEngineBridge"]
        Spsc["SpscRingBuffer<EngineCommand, 1024>"]
        PlanPool["PlanBufferPool[4] (原子槽位切换)"]
        Snapshot["Atomic TransportSnapshot (UI 16ms 拉取)"]
    end

    subgraph CppCore["C++17 engine_core (零平台依赖 · 回调 0 分配 / 0 锁)"]
        Core["AudioEngineCore"]
        Clock["SampleClock + PPQ Musical Clock"]
        Sched["EventScheduler (O(1) 游标推进)"]
        StrVoices["WaveguideStringVoice[24] (6弦状态机 + 采样混合)"]
        DrumBank["DrumSynthBank + DrumPlaybackVoice[16]"]
        SampleBank["SampleBank (.gbank v1 + 4点 Hermite)"]
        BodyIr["Guitar Bus (95Hz HPF + 8-Modal / 1024-pt Short Body IR)"]
        MixBus["MixingBus (Speaker/HP Preset + FDN Reverb + Glue Comp + C1 Limiter)"]

        Core --> Spsc
        Core --> Clock
        Core --> Sched
        Sched --> StrVoices
        Sched --> DrumBank
        StrVoices --> SampleBank
        StrVoices --> BodyIr
        BodyIr --> MixBus
        DrumBank --> MixBus
    end

    subgraph PlatformLayer["平台输出与离线验证层"]
        Oboe["OboeAudioDriver (AAudio LowLatency Exclusive -> Shared)"]
        HostBench["HeadlessOfflineRenderer + CTest + RealtimeAllocHook"]
    end

    PlanCompiler -->|JNI byte[]| Bridge --> PlanPool --> Sched
    AssetLoader -->|JNI byte[]| Bridge --> SampleBank
    NativeEngine --> Bridge --> Spsc
    Core -->|无锁写| Snapshot -->|轮询| NativeEngine
    Core --> Oboe
    Core --> HostBench
```

### 3.2 核心类图

```mermaid
classDiagram
    class GuitarAudioEngine {
        <<interface>>
        +engineName: String
        +startMetronome(bpm, beatsPerBar, onBeat)
        +startSongPlayback(song, loopStartBar, loopEndBar, speed, transpose, mutedStems, onProgress)
        +pluckMidi(midi, durationSec, gain)
        +strumMidiNotes(midis, gain, upstroke)
        +shutdown()
    }

    class NativeOboeAudioEngine {
        -nativeHandle: Long
        -mainHandler: Handler
        -audioManager: AudioManager
        +startSongPlayback(...)
        +loadBundledSamplesAsync(context)
    }

    class AndroidGuitarAudioEngine {
        +smoothMasterLimit(x)$
    }

    class PlaybackPlanCompiler {
        +compile(song, arrangementSpec)$ CompiledSongPlan
    }

    class AudioEngineCore {
        -cmdQueue_: SpscRingBuffer
        -planSlots_: PlanSlot[4]
        -clock_: SampleClock
        -scheduler_: EventScheduler
        -sampleBank_: SampleBank
        -stringVoices_: WaveguideStringVoice[24]
        -drumVoices_: DrumPlaybackVoice[16]
        -mixingBus_: MixingBus
        +prepare(sampleRate)
        +renderInterleavedStereo(outLR, numFrames)
    }

    class OboeAudioDriver {
        -stream_: shared_ptr~oboe::AudioStream~
        -core_: AudioEngineCore
        +start() bool
        +pause()
        +resume()
        +onAudioReady(stream, audioData, numFrames)
        +onErrorAfterClose(stream, error)
    }

    GuitarAudioEngine <|.. NativeOboeAudioEngine
    GuitarAudioEngine <|.. AndroidGuitarAudioEngine
    NativeOboeAudioEngine --> PlaybackPlanCompiler
    NativeOboeAudioEngine --> OboeAudioDriver : via JNI
    OboeAudioDriver *-- AudioEngineCore
```

---

## 四、跨线程无锁模型与 JNI 二进制协议规范

> **硬性实时规范**：`OboeAudioDriver::onAudioReady` 及 `AudioEngineCore::renderInterleavedStereo` 内严禁发生：`malloc/new/free/delete`、文件 I/O、互斥锁（`std::mutex` / `@Synchronized`）、JNI 反向调用 JVM、日志格式化或异常抛出。

### 4.1 SPSC 无锁指令环形队列（`EngineCommand`）

- 容量：`1024` 槽位（2 的幂次，掩码寻址），单生产者（Kotlin 控制线程加轻量 `nonRtMutex_` 串行化写入）→ 单消费者（音频实时线程唯一消费），读写指针使用 `std::atomic<uint32_t>` + `memory_order_acquire / memory_order_release`。
- **32 字节定长 POD 结构体**（小端序，`static_assert(sizeof(EngineCommand) == 32)`）：

| 字节偏移 | 类型 | 字段名 | 说明 |
|---|---|---|---|
| `0..1` | `uint16_t` | `cmdType` | 指令枚举：`PLUCK_NOTE(1)`, `STRUM_CHORD(2)`, `PLAY_DRUM(3)`, `PLAY_CHIME(4)`, `ALL_NOTES_OFF(5)`, `START_METRONOME(6)`, `UPDATE_METRONOME(7)`, `STOP_METRONOME(8)`, `ACTIVATE_PLAN(9)`, `UPDATE_PLAYBACK_PARAMS(10)`, `STOP_PLAYBACK(11)`, `SET_SPEAKER_OPT(12)` |
| `2` | `uint8_t` | `flags` | bit0: `isBass`, bit1: `exactPitch`, bit2: `upstroke`, bit3: `enabled` |
| `3` | `uint8_t` | `channel` | 弦通道 `0..11`（`0` 不互斥，`1..6` 吉他弦，`7` 贝斯，`8..11` 主音），或 `planSlotIndex` |
| `4` | `uint8_t` | `articulation` | `ArticulationId`（`0..8`） |
| `5` | `uint8_t` | `drumPiece` | `DrumPieceId`（`0..7`） |
| `6..11` | `uint8_t[6]` | `notes` | 最多 6 根弦 MIDI 音高（供 `STRUM_CHORD` / `PLUCK_NOTE` 使用） |
| `12` | `uint8_t` | `noteCount` | `notes` 有效个数（`0..6`） |
| `13` | `int8_t` | `transpose` | 移调半音数（`-12..+12`） |
| `14` | `uint8_t` | `muteMask` | 4 轨静音位掩码（bit0=Lead, bit1=Guitar, bit2=Bass, bit3=Drums） |
| `15` | `uint8_t` | `reserved` | 保留对齐字节（置 0） |
| `16..19` | `float` | `f0` | 频率 `freqHz` / 速度 `speed` |
| `20..23` | `float` | `f1` | 时长 `durationSec` |
| `24..27` | `float` | `f2` | 增益 `gain` |
| `28..31` | `int32_t` | `i0` | `warmthQ16` / `bpm` / `loopStartBar` 等整型参数（附带 `i1` 可复用或通过 `f1` 传 `beatsPerBar`） |

> 注：对于 `ACTIVATE_PLAN` 与 `UPDATE_PLAYBACK_PARAMS` 中需要传递多个整型参数（`loopStartTick`、`loopEndTick`、`bpm`、`beatsPerBar`、`speed`、`transpose`、`muteMask`），由非实时侧先写入预分配 `PlanSlot` 的元数据区，再通过 `ACTIVATE_PLAN(slotIndex)` 原子切换生效。

### 4.2 播放计划二进制协议 `GPL1`（`CompiledPlaybackPlan`）

Kotlin 侧 `PlaybackPlanCompiler` 将整首曲目编译为紧凑的 Little-Endian 字节数组通过 JNI 传入；C++ 侧预分配 4 个 `PlanSlot`（每槽预留 `kMaxPlanEvents = 16384` 条记录 = 256KB），非实时线程校验并解码写入空闲槽后，发送 `ACTIVATE_PLAN` 命令由音频线程零分配切换。

1. **32 字节文件头 `Gpl1Header`（`static_assert(sizeof(Gpl1Header) == 32)`）**：
   - `uint32_t magic` = `0x314C5047`（ASCII `"GPL1"`）
   - `uint16_t version` = `1`
   - `uint16_t ppq` = `960`（四分音符基准脉冲数）
   - `uint16_t bpm`（`40..240`）
   - `uint16_t beatsPerBar`（`1..12`）
   - `uint32_t totalBars`
   - `uint32_t totalTicks`
   - `uint32_t eventCount`
   - `uint32_t loopStartTick`
   - `uint32_t loopEndTick`

2. **16 字节事件记录 `EventRecord`（按 `tick` 升序排列，`static_assert(sizeof(EventRecord) == 16)`）**：
   - `int32_t tick`：事件触发音乐位置（960 PPQ）
   - `int32_t durationTicks`：音符持续脉冲数
   - `uint8_t stem`：`0=LEAD`, `1=GUITAR`, `2=BASS`, `3=DRUMS`
   - `uint8_t stringChannel`：`0..11`
   - `uint8_t midiNote`：`0..127`
   - `uint8_t velocity`：`0..127`
   - `uint8_t articulation`：`0=NONE`, `1=UPSTROKE`, `2=CHUCK`, `3=SLIDE`, `4=BEND`, `5=VIBRATO`, `6=HAMMER_PULL`, `7=HARMONIC`, `8=PALM_MUTE`
   - `uint8_t drumType`：`0=NONE`, `1=KICK`, `2=SNARE`, `3=HIHAT`, `4=RIM`, `5=ACCENT`, `6=CLICK`, `7=CHUCK`
   - `int8_t panQ7`：声像 `-127..+127` 映射 `[-1.0, +1.0]`
   - `uint8_t flags`：bit0 = `exactPitch`, bit1 = `isAccent`

### 4.3 上行状态快照（`TransportSnapshot`）

C++ 侧通过 `std::atomic` 导出固定 8 项 `int64_t` 快照供 UI 按帧（~16ms）拉取：
`[0] sampleCounter`, `[1] currentTick`, `[2] currentBar`, `[3] currentBeat`, `[4] activeVoices`, `[5] xrunCount`, `[6] tailQuiet (0/1)`, `[7] streamSampleRate`。

---

## 五、`.gbank` v1 采样包格式与 V1–V3 采样库建设规范

### 5.1 `.gbank` v1 二进制封装格式

禁止使用 MP3（Encoder Padding 静音会破坏采样级起音同步）。推荐使用 **48kHz 16-bit 单声道 Ogg Vorbis（q=6）** 或 **PCM16_LE** 打包为 `.gbank` 资源包：

1. **32 字节包头 `GbankHeader`（`static_assert(sizeof(GbankHeader) == 32)`）**：
   - `uint32_t magic` = `0x4B4E4247`（ASCII `"GBNK"`）
   - `uint16_t version` = `1`
   - `uint16_t codec`：`0 = PCM16_LE`（Wave 1 原生直读），`1 = OGG_VORBIS`（Wave 2 接入 `stb_vorbis` 预解码）
   - `uint32_t entryCount`
   - `uint32_t sampleRate`（默认 `48000`）
   - `uint32_t payloadOffset`（16 字节对齐后的数据区起始偏移）
   - `uint32_t payloadBytes`
   - `uint32_t flags` / `uint32_t crc32`

2. **24 字节音区索引 `GbankZoneEntry`（`static_assert(sizeof(GbankZoneEntry) == 24)`）**：
   - `uint8_t instrumentId`：`0=ACOUSTIC_GUITAR, 1=BASS, 2=DRUM, 3=FRET_NOISE, 4=BODY_IR`
   - `uint8_t midiNote`：`0..127`（鼓组映射为 `DrumPieceId`）
   - `uint8_t velMin`, `uint8_t velMax`：力度区间（`0..127`）
   - `uint8_t rrIndex`：Round-Robin 序号（`0..3`）
   - `uint8_t articulation`：对应技法（`0=Normal, 8=PalmMute, ...`）
   - `uint16_t sampleRateOverride`：`0` 表示沿用 Header 采样率
   - `uint32_t dataOffset`：相对 Payload 起点的字节偏移
   - `uint32_t dataBytes`：编码数据长度
   - `uint32_t frameCount`：解码后帧数
   - `uint16_t attackSamples`：干声起音边界（用于 Hybrid 混合提取起音瞬态）
   - `int16_t fineTuneCents`：微调修正（`-100..+100`）

### 5.2 Sample Bank V1–V3 录制与版权规范

| 阶段 | 乐器覆盖清单 | 体积与内存预算 | 录音与预处理标准 |
|---|---|---|---|
| **V1（第 21–40 天）** | **木吉他（72 条）**：6 根弦 × 3 锚点（0/5/10 品）× 2 力度（mf/ff）× 2 RR；<br>**原声鼓（30 条）**：Kick/Snare/HiHat/Rim/Shaker × 3 力度 × 2 RR；<br>**指弹贝斯（12 条）**：E1–G3 每 3 半音；<br>**箱体 IR（2 条）** + **刮弦/品丝声（6 条）** | Ogg q=6 打包 **~2.2–2.8 MB**；<br>解码常驻 Native 内存 **~12–15 MB** | 1. 48kHz / 24-bit 干声录播，剪裁为 48kHz 16-bit 单声道；<br>2. 起音前沿静音 `< 2ms`；<br>3. `PitchDspEngine` 校验 `|cents| <= 1.5`；<br>4. 尾部做平滑自然渐出防截断 |
| **V2（演奏版）** | 6 弦常用把位每 2 半音覆盖、3 力度层、3 RR + Fingerstyle / Pick / Palm Mute 独立采样 | APK ~6–8 MB（按需包） | 加入 Neighbor-Zone Borrowing 防连续同音机械重复 |
| **V3（专业版）** | 多琴体（Dreadnought / OM / Classical）、多麦位（琴孔/12品立体声）、换弦与滑音噪声库 | 动态按需下载资源包 | 自建完整商业版权母带资产库 |

> **商业授权红线**：外部采样必须逐条核验可商用、可修改、可嵌入闭源 App 分发（优先 CC0 或自录签约买断），严禁使用来历不明的免费网络 WAV；每条素材在 `samples/MANIFEST.json` 登记来源、作者与授权链接。

---

## 六、核心渲染与智能模块技术方案

### 6.1 Hybrid Guitar 6 弦物理状态机
- **采样起音 + 波导延音协同**：
  - 拨弦起音（前 35ms）直接叠加实录拨片/指甲瞬态样本，保留真实琴弦摩擦与物理耦合；
  - 延音段由双极化 Thiran 分数延迟波导连续维持，支持无缝移调与长延音不占庞大内存；
  - **Neighbor-Zone Borrowing**：同一 MIDI 音连弹时自动在邻近半音采样间轮换并反向移调，以 0 额外体积消灭“机关枪效应”。
- **原生技法状态延续**：
  - `HAMMER_PULL`（击/勾弦）：复用当前通道在振波导，3.5ms 平滑过渡延迟线长度并叠加轻微敲品瞬态，绝不重置拨弦；
  - `SLIDE / BEND / VIBRATO`：在 `renderInterleavedStereo` 内逐采样动态调制分数延迟参数与采样步长；
  - `PALM_MUTE`：收紧环路低通截止与衰减时间常数。

### 6.2 Short Body IR 卷积与分轨混音总线（`MixingBus`）
- **吉他箱体总线统一卷积**：Wave 1 先保留 8 模态 Dreadnought 滤波组在吉他总线执行一次；Wave 2 替换为 `pffft` 分块卷积（1024–2048 点木吉他箱体脉冲响应），ARM64 CPU 占用 `< 1.5%`，彻底解决采样变调导致的箱体共振峰漂移。
- **动态避让与双设备预设**：
  - 吉他总线 95Hz 高通给贝斯让路；Kick 触发时对贝斯施加 ~2.5dB 快速 Sidechain Ducking；
  - `AudioDeviceCallback` 自动识别路由：**手机外放模式**开启 75Hz 保护高通 + 165–460Hz 心理声学二次/三次谐波激励 + 收窄超宽立体声防单喇叭抵消；**耳机模式**下潜至 35Hz 并展开 XY 双麦与 Hadamard FDN 木质房间声场。

### 6.3 独立编曲引擎（`ArrangementCompiler`）
- 将曲目内容与发声解耦：输入 `SongItem`（和弦、六线谱、BPM、拍号、段落结构）→ 根据曲风模板（民谣扫弦、分解指弹、流行律动）生成和弦转位、强弱重音包络、切音/上挑律动与 ±4ms 人性化微偏移 → 编译为 `GPL1` 二进制计划。

### 6.4 外放跟弹抗伴奏干扰（Reference-Guided Spectral Subtraction）
- Wave 4 打通 Oboe 全双工后，**禁用系统语音 AEC**（避免误伤吉他长延音）；
- 在 C++ 侧保留伴奏输出环形历史缓冲，结合硬件延迟时间戳校准后，在频域/Chroma 域扣除伴奏预测能量，同时外放跟弹时自动将伴奏节奏吉他降 6–8dB 突出鼓/贝斯节拍骨架。

---

## 七、90 天研发里程碑与质量验收门禁

### 7.1 四阶段里程碑

| 阶段 | 周期 | 优先级 | 核心交付物 | 阶段退出标准 |
|---|---|---|---|---|
| **Wave 1：音频底座重构** | 第 1–20 天 | P0 | `GuitarAudioEngine` 接口抽离、`NativeOboeAudioEngine`、C++ `engine_core`（SPSC + SampleClock + 960PPQ Scheduler + 有状态波导 + MixingBus）、Oboe 驱动、macOS 离线基准套件 | macOS `ctest` 全绿；回调分配=0；内部调度误差 ≤1 sample；Android APK 打包正常出声 |
| **Wave 2：真实音源升级** | 第 21–40 天 | P0 | `.gbank` v1（`stb_vorbis` 解码）、Sample Bank V1（72 吉他+30 鼓+12 贝斯）、1024-pt Short Body IR 卷积、Native 内存预算监控、App 内 A/B 切换开关 | 10+ 人盲听测试明显偏好新版；无音区断层；APK 增量 < 3MB |
| **Wave 3：音乐表现力** | 第 41–60 天 | P1 | 6 弦连续击勾弦/滑音/推弦/揉弦/闷音状态机、`ArrangementCompiler` 多风格编曲模板、贝斯/底鼓 Sidechain 避让 | 六线谱全部技法可辨认还原；扫弦与分解织体接近真实演奏 |
| **Wave 4：移动端专业体验** | 第 61–90 天 | P1 | 外放/耳机自动双混音、外放跟弹参考谱减校准、Signalsmith Stretch（针对外部伴奏音轨 `0.75x–1.5x`）、低/中/高端真机矩阵压测 | 低/中/高端真机 30 分钟连续播放 0 underrun/爆音；跟弹评分抗外放干扰达标 |

### 7.2 量化工程门禁（CI & 离线基准强制检查）

| 验收指标 | 目标门槛 | 验证手段 |
|---|---|---|
| 内部事件调度误差 | `p99 ≤ 0.1 ms`（实测 `≤ 1 sample @ 48kHz`） | macOS 离线渲染鼓点脉冲位置扫描 |
| 多轨相对同步误差 | `≤ 1 sample`（`< 0.025 ms`） | 同 Tick 触发四轨采样对齐检测 |
| 音频回调堆内存分配 | `0 次` | `RealtimeAllocHook` 全局 `operator new` 钩子强断言 |
| 音频回调阻塞操作 | `0 次` | 静态审查 + SPSC 无锁架构 |
| 输出削波与数值异常 | `0 次`（`peak ≤ 0.99f`，`0 NaN/Inf`） | 极端满载测试曲目回归检查 |
| 连续播放稳定性 | 30 分钟无爆音、断音，Android xrun 目标 `0` | 真机矩阵长稳测试 + `xrunCount` 遥测 |
| 变速不变调范围 | `0.75x – 1.5x`（事件轨支持 `0.4x–1.5x`） | 音频质检 + 主观盲听 |

### 7.3 第三方依赖许可证审计

| 依赖 | 用途 | 许可证 | 合规结论 |
|---|---|---|---|
| **Google Oboe** (`1.9.3`) | Android 低延迟音频 I/O | Apache 2.0 | 允许闭源商业集成，需保留版权声明 |
| **Signalsmith Stretch**（Wave 4） | 真实音频流变速不变调 | MIT | 允许闭源商业集成 |
| **stb_vorbis**（Wave 2） | `.gbank` Ogg 解码 | Public Domain / MIT | 允许闭源商业集成 |
| **pffft / FFTConvolver**（Wave 2） | Short Body IR 卷积 | BSD-like / MIT | 允许闭源商业集成 |
| **JUCE** | 暂不引入 | AGPLv3 / 商业授权 | 避免商业许可绑定，仅在未来做桌面端 DAW/VST 时重估 |

---

## 八、`bc2ab67` 代码审查后的 V1.0 Stabilization + V1.1 演进计划（最新冻结）

随着 Wave 1 原型与首批 CC0 `.gbank` v1 资产（提交 `bc2ab67`）合入并推送远端，结合外部静态评审意见及定点红队审计结果，自 **Wave 1 完成后、展开 Wave 2 大规模扩音前**，正式切入 **V1.0 Stabilization + V1.1 Sound & Content Upgrade** 阶段；完整任务拆解与验收标准已冻结归档至：

- [Guitar-Audio-Engine-V1.0-Stabilization-与-V1.1-执行计划.md](./Guitar-Audio-Engine-V1.0-Stabilization-%E4%B8%8E-V1.1-%E6%89%A7%E8%A1%8C%E8%AE%A1%E5%88%92.md)

核心衔接摘要如下：
1. **Wave A（P0 优先收口，对应 `AE-101`～`AE-106` & `REL-01`/`REL-02`）**：修复 `bc2ab67` 已核实的 4 项 P1 问题及 5 项红队并发/生命周期风险（回调无锁记账外移调优、`realGuitarSamplesActive_` 命令队列同步、可 `join` 重连线程、同采样率热插拔无损续播、Oboe 懒启动与后台省电、`SampleBank` 纪元安全回收、`PlanSlot` 防覆盖、`GPL1 durationTicks` 换算及 JNI 读写锁），补充 App 内 **Audio Engine Diagnostics 诊断面板**，统一 `3.4.0-beta1` 版本号并配置 `.github/workflows/audio-engine-ci.yml`。
2. **Wave B（P1 V1.1 渐进音源升级，对应 `AE-111`～`AE-115`）**：在保留尼龙弦 V1 基础上，按最小成本增量补齐 **Steel String V1（3 力度 × 2 RR + `stb_vorbis` Ogg）**、**贝斯中高把位原声采样（去 `D#` 大跨度移调）**、**完整原声架子鼓** 与 **1024-pt Short Body IR 卷积**，并补全 `SampleBank::findZone` 力度层匹配。
3. **Wave C（P1 精品曲库分层，对应 `AE-121`～`AE-125`）**：制定 `L1 / L2 / L3` 曲库质量等级标准，优先将《送别》《卡农》《爱的罗曼史》《绿袖子》《日升之屋》5 首核心曲精修至 L3。
4. **Wave D（P0 发布真机门禁，对应 `AE-131`～`AE-135`）**：依托诊断面板在低/中/高端真机矩阵完成延迟实测、热插拔与 30 分钟长稳压测（`xrun == 0`）。
5. **暂缓项**：在 Wave A–D 全部达标前，暂缓投入重型 AI 伴奏分离（Demucs/RoFormer）、复杂全双工自适应 AEC 与商业级大规模重录音源库。
