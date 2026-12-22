# DaishuTuner V2.0 Implementation Task Book

- 版本：v1.0
- 日期：2026-12-07
- 仓库：rogerlzp/guitatuna
- 基线分支：main
- 基线提交：bc2ab67acb46b0bdddbeed45306d8af8676b5979
- 产品方向：从调音器 / 曲谱播放器升级为 AI Guitar Learning Platform
- 文档状态：研发执行基线（待团队评审；不代表下列功能均已实现）
- 上位方案：[DaishuTuner 对标分析与 AI 成长路径方案](./DaishuTuner-对标分析与AI成长路径方案.md)

---

## 0. 执行摘要

### 0.1 产品目标

DaishuTuner V2.0 不以“增加 AI 功能数量”为目标，而是打通一条可信、可持续、可衡量的吉他学习闭环：

**理解目标谱面 → 听懂真实演奏 → 判断是否完成 → 解释错误 → 形成学习状态 → 推荐下一次练习。**

产品核心竞争力由三项能力共同构成：

1. **音乐理解**：知道用户此刻应该弹什么。
2. **演奏理解**：在真实设备、真实房间和真实伴奏干扰下，判断用户实际上弹了什么。
3. **学习理解**：知道用户的薄弱点、进步趋势和下一步适合练什么。

AI 模型不是产品事实源。谱面、演奏事件、置信度、评分结果和学习状态必须有确定性数据结构、可追溯来源和可复现评测；LLM 只负责解释、对话和表达练习建议，不得凭空生成评分事实。

### 0.2 90 天目标

90 天的目标是交付一个可邀请真实用户验证的 V2 内测版本，而不是承诺完成所有规划能力：

- 音频底座完成 Android 真机兼容性与长稳验收。
- 建立可复现的演奏识别 Benchmark，给出规则基线。
- 在规则基线之上验证轻量模型是否有明确增益；无增益则不强行上线 CNN。
- 打通“目标谱面—实时跟弹—高置信练习记录—续练/推荐”的核心路径。
- 提供可审核的用户私有曲谱导入 MVP；AI 识谱结果不得未经确认进入公开曲库。
- 用真实用户数据验证首次练习成功率、有效练习时长和 D1/D7 留存。

### 0.3 明确不作为本期目标

- 不做通用、任意音乐场景的端侧自动扒谱。
- 不把 1–3 MB、2–5 ms、准确率提升等未经设备实测的数字写成产品承诺。
- 不在手机端训练模型；训练、评估和量化在离线开发环境 / 云端完成，手机只推理。
- 不把未经许可的流行歌曲或用户私有导入曲谱公开分发。
- 不在第一阶段建设复杂账号、社交、教师 SaaS 或多租户云平台。
- 不以 DDSP、箱体 IR、真歌分轨作为当前 P0。
- 不允许 CNN / LLM 阻塞 Oboe 实时音频回调或绕过现有评分置信度门控。

---

## 1. 基线审计与事实边界

### 1.1 本任务书采用的远端基线

本文件基于 GitHub main 在 2026-12-07 可见的提交 bc2ab67acb46b0bdddbeed45306d8af8676b5979。后续实施必须在任务分支上进行，并在 PR 中记录新的基线 SHA。

### 1.2 已在基线中确认存在的代码资产

| 能力 | 已确认的代码 / 资产 | 当前可作出的结论 |
|---|---|---|
| Android 音频引擎 | C++17、Oboe 1.9.3、JNI、NativeOboeAudioEngine、旧 Kotlin 引擎 | 原生播放主链路已存在；设备长稳仍需实测 |
| 原生音频核心 | AudioEngineCore、SampleClock、EventScheduler、MixingBus、SampleBank、host_tests | 有可测试的引擎组件；不等于已证明所有 Android callback 路径实时安全 |
| 曲库 | assets/catalog.json | 当前仓库有曲库数据；需以脚本统计和质量审核报告确定有效可练曲目数 |
| 采样包 | guitar_v1.gbank、MANIFEST.json | Manifest 声明 CC0，文件 size_bytes 为 1,354,852；当前清单 entry_count 为 26。不得将这一基线值与其他分支或未合入版本中的 109 音区 / 2.43 MiB 混为一谈 |
| 学习者模型 | LearnerModels.kt、LearnerEngine.kt | 已有模型结构、技能图谱、掌握度与推荐规则实现 |
| 学习者持久化 | LearnerRepository.kt、LearnerSerializer.kt | 已有本地 JSON 状态读写实现；不是 Room 数据库，也不等于所有用户路径都已闭环 |
| 学习者测试 | LearnerAndGrowthLoopUnitTest.kt | 已有 JVM 单元测试；仍需补齐端到端 UI / 真机验证 |
| 跟弹 | OnlineScoreFollower.kt | 已有“等你模式”与和弦步骤跟随实现；需要验证真实音频输入、延迟校准和误判情况 |
| 音频识别 | ChordDetectorEngine.java、PitchDspEngine.java | 有 DSP / 规则识别实现；需用固定真实录音集建立基线 |
| 曲谱导入 | studio-backend/score_importer.py、gp_parser.py | 已有文本 / ChordPro / MusicXML 等导入能力；自动生成的 tab 或推断内容必须标注来源和可信状态 |
| 音乐分析 | ai_transcriber.py、beat_downbeat_tracker.py | 当前主要是 DSP / 模板 / HMM / 动态规划方法，不应宣传为神经网络级通用扒谱 |
| 音频分离 | stem_separator.py | 当前实现是 HPSS、频带与声道掩码等传统信号处理，不应宣称已达到 Demucs / RoFormer 级神经分轨 |
| 变速 | audio_stretch.py | 仓库有 Clean-Room DSP 实现；需要独立音质与性能评测，不能只凭模块存在认定达到商业级 |

### 1.3 必须先解决的基线矛盾

以下信息在当前 main 需要统一核实：

1. android-app/app/build.gradle.kts 当前可见 versionCode = 6、versionName = 3.3.0-beta1；对标方案中出现的 v3.4.0-beta2 / versionCode 8 未在该文件得到确认。发布版本、标签、APK 元数据和 Gradle 配置必须统一。
2. 上位方案文档在当前 main 中仍包含与“学习者数据层已完成”等后续描述不一致的旧状态表述。先以代码与测试为准，修订文档状态，避免同一仓库出现互相冲突的产品事实。
3. 当前递归树中未发现 .github/workflows/audio-engine-ci.yml，也未发现名为 Music Quality Rubric v2 的文件。若这些资产存在于其他分支或本地工作区，需提交并给出 CI run / rubric 样本；在此之前不得标记为 main 已有。
4. 当前 MANIFEST.json 声明 26 entries / 1,354,852 bytes。所有宣传材料中的音区数量、包体和音源类型应由同一构建产物与 Manifest 自动生成。
5. 89.75 / 100 等听感分数必须附带评审样本、盲评人员、评分 rubric、版本、音量归一化与统计方式；否则只能标注为内部主观评估，不能作为客观质量指标。

### 1.4 事实标签

所有任务、周报、演示和产品页面统一使用以下状态：

- **IMPLEMENTED**：代码存在。
- **INTEGRATED**：已接入实际用户路径。
- **TESTED**：自动化测试通过，并注明测试范围。
- **DEVICE-VERIFIED**：在明确型号 / OS / 音频路由的真机上通过。
- **RELEASED**：进入明确版本或渠道。
- **NOT VERIFIED**：证据不足，不得推断为完成。

一个功能只有满足相应层级的证据才可升级状态。代码文件存在不等于功能可用；单元测试通过不等于真机通过；合成信号通过不等于真实吉他录音通过。

### 1.5 本地主干与工作区基线对齐补充（2026-12-07 核验）

> **说明**：本节在不改动上文 OpenAI 远端基线审计原文的前提下，补充核实本地仓库与远端 `origin/main` 分叉造成的事实差异。详细代码逐行核验见 [`Wave0-Oboe与Learner端到端审计报告.md`](./quality/Wave0-Oboe%E4%B8%8ELearner%E7%AB%AF%E5%88%B0%E7%AB%AF%E5%AE%A1%E8%AE%A1%E6%8A%A5%E5%91%8A.md)。

| 基线状态 | Commit / 来源 | 版本号（Gradle） | 音源与品控现状 | 任务书 1.4 节事实标签评估 |
|---|---|---|---|---|
| **远端 `origin/main`** | `bc2ab67acb`（代码） / `cc72bc3dfe`（本任务书） | `3.3.0-beta1` (`versionCode = 6`) | `guitar_v1.gbank` `26` zones / `1,354,852` bytes；尚未提交 `audio-engine-ci.yml` 与 `RUBRIC-V2.md` | 上文 1.2–1.3 节审计结论基于此状态 |
| **本地已提交 `main`** | `76a33d1279`（领先 `origin/main` 5 个本地未推送提交：`6c2d0c439e` → `76a33d1279`） | `3.4.0-beta2` (`versionCode = 8`) | `guitar_v1.gbank V1.2` (`109` zones / `2,547,572` bytes CC0)；零延迟木箱腔体、两级母带、`Music Quality Rubric v2`、CI 三道门禁与 `round-03` 内部评测（`65.71 → 89.75/100`）已提交 | **IMPLEMENTED + TESTED**（离线 C++/Kotlin/Python 回归通过，**NOT DEVICE-VERIFIED**） |
| **当前本地工作区** | 并行开发会话进行中（含未提交改动） | `3.4.0-beta3` (`versionCode = 9`) | 已进一步推进 `LetRingCompilerTest.kt`、`loudness_trims.json`、`round-03r` / `round-04` 指标与引擎细节迭代 | **IMPLEMENTED（进行中）**，合拢前**严禁在脏工作区强行 `git pull --rebase`** |

- **当前协作原则**：
  1. 保留远端任务书原文及 `A0–D2` 全部质量门槛（例如不把内部主观评分等价为盲测客观分、不把离线通过等价为真机通过）；
  2. 已在本地实现的 `MixingBus` command queue 切换、`OboeAudioDriver` 可 join 控制线程与 `NativeOboeAudioEngine` `handleLock` 均已合入本地审计清单，同时在 [`Wave0-Oboe与Learner端到端审计报告.md`](./quality/Wave0-Oboe%E4%B8%8ELearner%E7%AB%AF%E5%88%B0%E7%AB%AF%E5%AE%A1%E8%AE%A1%E6%8A%A5%E5%91%8A.md) 中给出仍存留的 **P0 跨线程/生命周期与 Learner 数据污染修复项**，合拢工作区后优先按小 PR 关闭。

---

## 2. 总体架构与边界

### 2.1 四层架构

| 层 | 职责 | 主要模块 | 禁止事项 |
|---|---|---|---|
| L1 Audio Runtime | 采集、播放、时钟、低延迟、DSP | Oboe、AudioRecord / 输入采集、C++ engine、DSP | 不执行模型推理、磁盘 IO、网络 IO、锁等待 |
| L2 Music & Performance Intelligence | 音符 / 起音 / 和弦候选、跟谱、置信度 | DSP、轻量模型、OnlineScoreFollower、Music IR validator | 不直接写学习者长期状态，不绕过置信度门控 |
| L3 Learning Domain | 练习会话、尝试、技能状态、推荐、续练 | LearnerRepository、LearnerEngine、Practice domain | 不接受低置信识别作为掌握度证据 |
| L4 Experience & Cloud | UI、教练解释、同步、通知、付费与云端重计算 | Compose UI、可选后端、LLM adapter、WorkManager | LLM 不得创建评分事实；云服务不可成为离线练习前置条件 |

### 2.2 数据流

1. 播放器 / 谱面为当前练习提供目标事件序列。
2. Audio Runtime 提供带单调时钟时间戳的音频帧或 DSP 特征。
3. Recognition 输出候选音符 / 起音 / 和弦事件及 confidence、模型版本、延迟和输入路由元数据。
4. Score Follower 将识别事件与目标事件对齐，输出 verified / uncertain / mismatch / missed 等结果。
5. Practice Domain 仅接收满足策略门槛的事件，记录 PracticeSession / PracticeAttempt。
6. LearnerEngine 更新技能状态并产生可解释推荐。
7. UI 展示确定性结果；LLM 可将结构化诊断改写为自然语言，不得改变结果值。

### 2.3 实时线程规则

- Oboe callback 只做预分配缓冲区读写、无锁 / 有界运算、必要的原子状态读取和音频渲染。
- 禁止 callback 中分配内存、文件 / 网络 IO、JNI 往返、模型推理、阻塞 mutex、线程创建 / join。
- 推理运行在独立有界队列与低优先级 worker；过载时丢弃过期分析帧，不得堆积造成反馈延迟。
- 控制线程负责 stream open / close / buffer tuning / reconnect。
- 所有跨线程共享状态必须明确采用 atomic、SPSC queue 或不可变快照；不能以“通常只写一次”规避 C++ data race。

---

## 3. 项目 A：Audio Intelligence（最高优先级）

目标：先让系统在真实 Android 设备上稳定工作，再证明当前规则识别器的边界，最后决定是否引入 CNN。

### A0. 音频底座稳定性收口（P0）

#### A0-01：Oboe 生命周期与错误恢复审计

- 优先级：P0
- 涉及文件：
  - android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp
  - android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.h
  - android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp
- 工作：
  1. 梳理 start / pause / stop / close / onErrorBeforeClose / onErrorAfterClose 的线程与对象生命周期。
  2. 检查 callback 中是否调用 setBufferSizeInFrames 等设备控制 API；如有，将调整迁移到控制线程。
  3. 检查 detached thread 是否捕获 driver this；改为可 join 的受控线程或独立共享状态，保证析构后无访问。
  4. 明确 stream 状态机，重复 start / stop / error / reopen 必须幂等。
- 验收：
  - 代码审查证明 callback 不做设备控制操作。
  - 错误回调后销毁对象，不发生 use-after-free。
  - 反复 start / stop / route change / error injection 测试通过。
  - ASan / TSAN 可运行的 host 范围通过；Android 真机另行记录。
- 不允许：仅增加 sleep 或延长对象存活时间来掩盖生命周期问题。

#### A0-02：修复 MixingBus 跨线程数据竞争

- 优先级：P0
- 涉及文件：
  - android-app/app/src/main/cpp/engine/include/MixingBus.h
  - android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp
- 当前审计线索：realGuitarSamplesActive_ 是普通 bool；采样包异步加载完成后可能由后台线程写入，而音频 callback 渲染路径读取。
- 工作：
  1. 确认所有读写线程。
  2. 优先使用 audio command queue 在音频线程切换状态；若使用 atomic，明确 memory order 与状态发布语义。
  3. 将其它 speakerOptEnabled_ 等共享状态一并审查。
- 验收：
  - 不存在该字段的未同步并发读写。
  - TSAN 覆盖相应并发测试。
  - 加载前后声音路径行为一致且无爆音。

#### A0-03：惰性启动与空闲策略

- 优先级：P1
- 涉及文件：
  - android-app/app/src/main/java/com/guitatuna/app/core/GuitarAudioEngine.kt
  - android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt
  - android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp
- 工作：
  - 区分创建引擎、打开 stream、开始播放三个状态。
  - 无音频任务时不应无期限维持不必要的活跃 stream。
  - 首次播放按需启动；空闲超时 pause / close，下一次播放可靠恢复。
- 验收：
  - 冷启动不播放时的 stream 状态有日志证据。
  - idle / resume 多轮测试无爆音、卡死和重复资源。
  - 电量比较必须在同设备、同亮度、同路由、同时间窗口下测量。

#### A0-04：采样包发布与生命周期

- 优先级：P1
- 涉及文件：
  - android-app/app/src/main/cpp/engine/include/SampleBank.h
  - android-app/app/src/main/cpp/engine/src/SampleBank.cpp
  - android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp
- 工作：
  - 检查异步 load、失败回滚、重复 load、voice 持有旧 sample storage 的生命周期。
  - 对加载结果进行完整性校验；Manifest、header、payload 长度、CRC（如格式定义有 CRC）必须一致。
  - 加载失败时保持可预测 fallback，不允许部分发布。
- 验收：
  - 损坏 / 截断 / 错误版本 / 错误 CRC 测试均安全失败。
  - 并发播放期间切换 bank 不访问已释放内存。
  - 加载成功后一次性发布不可变快照。

### A1. 设备矩阵与长稳验收（P0）

#### A1-01：建立 Android Device Matrix

至少覆盖：

- Android 版本：项目 minSdk 覆盖范围内选取当前实际支持版本；首轮至少 Android 10、12、14 或实际用户分布中相应版本。
- SoC / 设备档位：低端、中端、高端，至少各一台；首轮目标 5 台设备。
- 音频路由：内置扬声器 + 内置麦克风、有线耳机（若设备支持）、蓝牙耳机（作为非低延迟路由单独标注）。
- 生命周期：冷启动、后台 / 前台切换、来电 / 音频焦点打断、锁屏、路由变化。

每条记录必须包含：厂商型号、Android build、ABI、采样率、callback frames、performance mode、sharing mode、route、xrun 前后计数、温度 / 电量起止、测试版本 SHA。

#### A1-02：30 分钟播放与交互长稳

- 场景：四轨连续播放、变速、暂停恢复、切歌、进入 / 退出跟弹、后台切换。
- 目标：无崩溃、无 ANR、无不可恢复静音、无内存持续增长；xrun 数必须逐机报告，不得将“0 xrun”写成未测设备的统一承诺。
- 记录 p50 / p95 / p99 callback duration、xrun、实际输出采样率、CPU、内存和电池变化。
- 发现设备特定问题时，必须建立明确兼容性策略，不以全局降低音质掩盖问题。

#### A1-03：自动化与诊断

- 为 host_tests 提供可重复的构建和运行说明。
- 增加关键状态日志 / 指标：stream state、route、sample rate、frames per burst、buffer size、xrun、render duration、queue overflow。
- 日志不得包含用户录音原始内容或个人敏感数据。
- 设备测试报告必须关联 APK SHA、源码 commit、测试脚本版本。

### A2. 演奏识别 Benchmark（P0）

#### A2-01：定义标签协议与数据集切分

建立四个互斥数据集：

1. **Clean Guitar**：干净单音、和弦、分解和弦、扫弦。
2. **Phone Real-world**：不同手机、距离、角度、房间、麦克风增益。
3. **Error Cases**：漏弦、错音、闷音、杂音、换弦不完整、抢拍 / 拖拍。
4. **Playback Interference**：手机外放伴奏、节拍器、环境音乐和语音。

公开数据可考虑 GuitarSet、IDMT-SMT-Guitar 等，但必须逐项核实数据集许可证、标注粒度和实际任务适配性。GuitarSet 不能代替手机真实录音集。

切分规则：
- 按录音 session / 演奏者 / 设备分组切分，防止同一 take 的相邻切片跨 train 与 test。
- 固定 hold-out 测试集，不参与训练、阈值调优或人工挑样。
- 记录数据来源、授权、许可、去标识化方式、标注人员与标注版本。
- 原始用户录音默认仅本地；任何上传训练必须单独、明确、可撤回授权。

#### A2-02：建立 Ground Truth

每个样本至少包含：

- sample_id、source、performer_id（匿名）、device_id（匿名）、audio_route。
- sample_rate、channel_count、recording_distance、room_condition。
- target_score_id、bar / beat / target_notes / target_chord。
- performed_notes、onset timestamps、chord label。
- error labels：missed / wrong_pitch / muted / buzz / timing_early / timing_late / unknown。
- annotator、annotation_confidence、adjudication_status。

低质量或无法可靠标注的样本标记为 ambiguous，不用于硬标签训练和最终准确率统计。

#### A2-03：规则引擎基线

- 先在固定数据集上评估现有 ChordDetectorEngine、PitchDspEngine、OnlineScoreFollower。
- 输出 chord accuracy、note precision / recall / F1、onset F1、timing error、false-positive rate、false-negative rate。
- 按设备、路由、环境、演奏类型分层统计。
- 单独报告“系统拒绝判断 / uncertain”的比例，避免靠大量 abstain 获得虚高准确率。
- 产物：docs/quality/audio-recognition-benchmark-v1.md + 可复现 CSV / JSON 报告。

#### A2-04：校准与置信度策略

- 识别结果至少区分 verified / uncertain / mismatch / missed。
- confidence 必须可校准；输出 reliability diagram、ECE 或等效校准指标。
- 继续保留现有低置信不入账原则；默认不降低当前 0.55 / 0.62 等门槛，任何调整须有 benchmark 证据和回归测试。
- 不在模型未确认时向用户输出“第几弦闷音”等高风险细粒度建议。

### A3. 轻量模型 PoC（P1，受 A2 结果门控）

#### A3-01：先定义模型任务，不先定网络

建议按任务拆开：
- onset / note candidate enhancement；
- chord / chroma evidence；
- muted / buzz / clean articulation 的辅助特征。

不要求单个 CNN 同时输出所有最终业务结论。DSP 负责稳定的信号预处理；模型提供候选和证据；Score Follower / 规则层结合谱面、节拍和上下文做最终判定。

#### A3-02：训练与部署

- 训练在离线 GPU / 云端完成；手机端只推理。
- 输入采样率、窗长、hop、CQT / STFT 参数必须版本化。
- 模型文件必须有 model card：训练集版本、许可、指标、已知失败场景、推理耗时设备矩阵、模型 SHA、量化方式。
- 先比较 DSP-only、DSP + CNN；必须在固定 hold-out 与真实手机集上有显著增益才进入产品。
- LiteRT / ONNX Runtime Mobile 二选一，按 Android 集成复杂度、包体、delegate 覆盖和维护成本决策，不同时引入两套推理栈。
- 推理放在独立有界 worker；帧过期、队列满、模型加载失败时退回 DSP / 规则路径。

#### A3-03：暂定工程预算（不是已达成指标）

- 模型体积目标：1–3 MB，可根据实测放宽。
- 端侧推理目标：常见中端设备 p95 低于 10 ms / inference；2–5 ms 仅作为优化方向，不作为首轮门槛。
- 推理频率：根据任务与窗口设计确定，禁止未经测量固定为每 32–50 ms 推理一次。
- CPU / 内存 / 温升 / 电量必须在至少低、中、高三档设备测量。
- 只有在错误误报率不恶化、真实集主指标有显著提升且资源预算通过时，才允许灰度。

---

## 4. 项目 B：AI Music Content（与 A2 并行）

目标：解决内容供给不足，同时建立可扩展、可校验、可追溯的 Music IR 与用户私有导谱流程。

### B0. Music IR 与曲谱质量门禁（P1）

#### B0-01：定义统一 Music IR

建议新建独立 domain 模块，先不改变既有播放引擎数据契约。IR 至少覆盖：

- ScoreDocument：id、title、creator、source、license、visibility、created_at、revision。
- Arrangement：instrument、arrangement_type、difficulty、key、capo、tuning、tempo map、time signature map。
- Section：section_id、label、bar range、repeat / ending metadata。
- Measure / Beat / Event：绝对 tick、duration tick、notes、chord symbol、string / fret、technique、articulation。
- Provenance：每个事件来自人工输入、导入解析、AI 推断或用户修改。
- Validation：结构校验、节拍时值校验、音域校验、指板可演奏性、渲染可用性、人工确认状态。

时间基准统一为整数 tick；PPQ 由 IR schema 固定并版本化。若沿用现有 GPL1 960 PPQ，必须确认所有 importer / renderer 转换一致；不得在多个模块中隐式换算。

#### B0-02：IR 与旧格式适配

- 为现有 SongItem / TabMeasure / TabEvent 建 adapter。
- 旧曲库读取路径保持稳定，先双向转换测试，再逐步迁移。
- adapter 必须保留无法表达的元数据，不得静默丢弃 techniques / tuplets / repeats。
- schema 采用显式 version；升级必须有 migration 和兼容测试。

#### B0-03：Rubric 与自动校验

每份导入谱至少验证：
- schema / 字段完整性；
- 小节时值与拍号一致；
- 事件时间无负值、无越界；
- 和弦符号可解析；
- string / fret 合法且可演奏；
- 播放计划可编译；
- 渲染音频非空、无 NaN / clipping；
- provenance 与 license 信息齐全。

质量分数必须拆分为可解释维度，不允许单个总分掩盖严重错误。AI 自动质检不能替代人工确认。

### B1. 用户私有导谱 MVP（P1）

#### B1-01：首期支持范围

按风险和工程复杂度排序：
1. 纯文本 / ChordPro。
2. MusicXML / MXL。
3. 已有 Guitar Pro parser 支持的明确版本。
4. PDF / 图片 OCR 与 OMR 作为后续实验能力，不列入首个 MVP 的强承诺。

#### B1-02：导入确认流程

用户流程：
1. 选择文件 / 粘贴文本。
2. 解析并显示识别结果。
3. 检查调性、拍号、BPM、段落、小节和和弦。
4. 展示无法确认 / 低置信内容。
5. 用户修改或确认。
6. 试播与跟弹可用性检查。
7. 保存到“我的曲谱”。

状态机：
- DRAFT：刚解析完成。
- NEEDS_REVIEW：存在低置信 / 结构警告。
- VERIFIED：用户或审核人员确认。
- REJECTED：无法安全使用。
- PUBLISHED：经权属审查允许公开发布。

用户私有导入默认 private，不因用户上传而获得平台公开分发权。不得提供规避 DRM、抓取受限曲库或绕过版权访问控制的能力。

#### B1-03：解析结果安全边界

- 不得把缺失音符自动补齐后伪装成原始谱。
- 自动生成伴奏 tab 必须标记为 AI / heuristic arrangement，并展示试听。
- 原始文件与解析结果分开保存；允许用户删除。
- 对文件大小、压缩包展开大小、解析时间、XML 深度、图片尺寸设置上限，防止 zip bomb / parser DoS。
- 不上传原始文件，除非用户明确选择云端处理并同意隐私说明。

### B2. 精品内容生产（P1/P2）

- 首期不以 200 首为硬性验收目标。
- 先选 20–30 首合法、适合新手和进阶用户的精品内容作为审核样板。
- 每首歌至少有：来源与许可证据、调性 / 拍号 / BPM、段落、小节结构、编配难度、必要技能、试听、自动校验报告、人工审核记录。
- 建立多 Arrangement 结构；同一 Song 可以有弹唱、简化、指弹等多个版本。
- 只有版权与审核状态允许的内容才能进入公共推荐。
- 曲库规模目标必须与合法来源、人工审核产能和真实练习转化一起评估。

---

## 5. 项目 C：AI Learning（依赖可信识别结果）

目标：把当前 LearnerModels / LearnerEngine / LearnerRepository 从已有代码资产推进为可验证的端到端学习闭环。

### C0. 现有实现盘点与数据可靠性（P0/P1）

#### C0-01：建立真实调用链

涉及：
- android-app/app/src/main/java/com/guitatuna/app/learner/LearnerModels.kt
- LearnerEngine.kt
- LearnerRepository.kt
- LearnerSerializer.kt
- core/OnlineScoreFollower.kt
- core/ChordDetectorEngine.java
- 实际 UI 调用这些接口的 Screen / ViewModel

交付调用链图，回答：
- onboarding 是否真的写入 profile；
- 练习开始 / 结束是否创建 session；
- 每次跟弹是否生成 attempt；
- 只有 verified 结果才更新 skill；
- ResumePointer 是否在退出 / 重启后恢复；
- DailyLog / streak 是否按本地时区正确计算；
- 推荐结果是否真实显示并能进入练习；
- 周报数字是否来自持久化记录。

不允许只凭模型类或单元测试存在就宣称学习闭环完成。

#### C0-02：持久化可靠性

当前仓库使用私有目录 JSON 文件方案。首期不因“规模化”理由直接迁移 Room；先补足：
- schema_version；
- 原子写入与 fsync / rename 语义；
- 文件损坏 / 空文件 / 部分写入恢复；
- 旧 schema migration；
- 并发读写与进程重启；
- 数据导出 / 删除；
- 时区切换与夏令时边界测试。

若未来需要查询型历史记录、事务或多表关系，再基于测量结果决定 Room，不预设重写。

#### C0-03：学习证据分级

每条 PracticeAttempt 必须保留：
- source（microphone / self_report / imported / manual_confirm）；
- confidence；
- recognizer_version；
- calibration_id / audio_route；
- target score revision；
- timestamp monotonic / wall clock（若跨进程需说明转换）。
只有满足策略门槛的证据可提升 mastery。用户自报、系统推断、人工确认应使用不同权重和展示文案。

### C1. 最小成长闭环（P1）

用户路径：
1. 首次打开可跳过注册，完成简单目标 / 水平选择。
2. 调音完成后展示 3 个适合的练习入口。
3. 推荐歌曲显示所需和弦 / 技能和难度原因。
4. 进入分段练习，支持试听、慢速、等你、原速模式。
5. 识别结果可信时推进；不可信时明确显示“未能判断”，不责怪用户。
6. 保存练习记录与续练位置。
7. 第二次打开能继续上次段落。
8. 周报显示真实练习时长、活跃天数、技能变化与数据覆盖范围。

验收：
- 新用户全流程可离线完成。
- 强制杀进程 / 重启后状态正确恢复。
- 低置信样本不计入 mastery。
- 所有周报数字可由原始 session / attempt 重算。
- 断网不影响调音、播放、跟弹和本地学习数据。

### C2. 推荐系统（P1）

先用确定性规则，不需要 LLM：
- 约束：用户水平、已掌握技能、所需技能、歌曲许可状态、难度、目标、练习历史。
- 输出：PLAY_NOW（能弹）、LEARN_ONE（略有挑战）、REVIEW（复习薄弱点）。
- 每张推荐卡必须给出理由，例如“只需 3 个已掌握和弦”或“练习你最近较弱的 C→G 转换”。
- 推荐必须有 fallback：可用曲目不足时推荐单项技能练习，不返回空列表或虚假热门内容。
- 记录 impression / click / start / complete，便于评估采纳率。

验收：
- 单元测试覆盖冷启动、已掌握、无候选、版权不可用、用户目标变化等情形。
- 推荐排序可复现；相同输入、同一算法版本得到相同结果。
- 不用点击率单独判定推荐有效，需结合完成率与有效练习时长。

### C3. AI 教练（P2）

只有 C0/C1 的数据可信后启动。

职责：
- 将结构化错误与技能趋势解释为用户能理解的建议。
- 生成短小、可执行的练习处方。
- 对证据不足的诊断明确表达不确定。
- 允许用户纠正个人目标与偏好。

禁止：
- LLM 直接读取实时麦克风并独立给出权威评分。
- LLM 修改 mastery / practice records。
- 编造用户练习历史、音符错误或进步幅度。
- 将未经审核的生成曲谱直接发布。

AI 教练输入只包含必要的结构化数据；默认不上传音频。提供关闭、删除与数据导出机制。

---

## 6. 项目 D：商业化与增长验证（贯穿 90 天）

### D0. 内测漏斗与事件

建议事件：
- app_first_open
- tuner_started / tuner_completed
- onboarding_completed / skipped
- recommendation_impression / clicked
- practice_started / paused / completed
- score_verified / score_uncertain
- resume_used
- weekly_report_viewed
- reminder_opt_in / reminder_opened
- import_started / import_verified

事件字段只包含必要的匿名标识、版本、场景和结构化统计。禁止默认上传原始录音、精确位置、通讯录或不必要的个人信息。

### D1. 核心指标定义

| 指标 | 统一定义 |
|---|---|
| 首次调音完成率 | 首次打开后完成至少一次调音的用户 / 首次打开用户 |
| 首次跟弹完成率 | 新用户完成一次有目标谱面、有识别反馈的练习 / 首次打开用户 |
| 有效练习时长 | 仅累计存在目标任务、真实演奏活动和有效反馈的时段；排除空闲与后台时间 |
| 识别误报率 | ground truth 为正确 / 可接受演奏，但系统输出错误诊断的比例 |
| 识别漏报率 | ground truth 有明确错误，但系统未检出的比例 |
| D1 / D7 / D30 | 按首次有效练习 cohort 计算，定义自然日窗口并固定时区 |
| 推荐采纳率 | 推荐曝光后进入练习的用户 / 推荐曝光用户 |
| 练习完成率 | 开始练习后达到预设完成条件的 session / 已开始 session |

首轮不预设行业领先目标值。先测基线，再由产品 / 数据评审设定目标和统计置信区间，避免用小样本波动做增长结论。

### D2. 账号、支付与通知

- 首轮允许无账号离线使用。
- WorkManager 提醒必须由用户主动授权；支持关闭、静默时间与时区变化。
- 云同步先只同步结构化学习状态，采用明确冲突策略；原始录音不默认同步。
- 支付 / 订阅不作为 90 天技术闭环的前置条件；先验证核心体验与付费意愿，再设计 entitlement、恢复购买和退款流程。
- 正式 HTTPS 域名、隐私政策、用户数据删除和客服反馈渠道应在公开测试前完成。

---

## 7. 90 天里程碑与依赖

### Wave 0：基线与风险收口（第 1 周）

交付：
- 版本号 / 标签 / APK 对齐报告。
- main 现有能力清单和实际 UI 调用链。
- Oboe 生命周期与数据竞争审计。
- 当前 CI / host tests / Python tests 可复现命令。
- 评测数据授权和隐私方案。

Exit gate：没有未识别的 P0 实时线程安全问题；任务分支和测试环境可复现。

### Wave 1：Audio Quality + Recognition Benchmark（第 2–3 周）

交付：
- 至少 5 台设备的首轮矩阵。
- 30 分钟长稳报告。
- 规则识别器 benchmark v1。
- 固定 hold-out 与标签协议。
- 错误误报 / 漏报分层分析。

Exit gate：识别器能力边界清楚；所有无法可靠识别的场景有 abstain / fallback。

### Wave 2：Learning Loop + Music IR（第 3–6 周）

可并行：
- C0/C1 学习闭环调用链与持久化加固。
- B0 Music IR schema / adapter / validator。
- B1 文本、ChordPro、MusicXML 私有导入流程。

Exit gate：用户离线完成一次“选谱—跟弹—记录—续练”；导入结果可审阅、可试听、可撤销。

### Wave 3：CNN PoC + 精品内容（第 6–9 周）

- 只有 Wave 1 benchmark 显示 DSP / 规则有明确短板且数据量足够时才启动模型训练。
- 在固定 hold-out 上与 DSP-only 比较。
- 内容团队完成 20–30 首精品样板的合法来源与质量审核（若内容资源不足则按实际产能调整数量，不降低版权与质量门槛）。

Exit gate：模型有可复现增益才进入灰度；否则记录 no-go 和下一轮数据需求。

### Wave 4：AI Coach + 小规模内测（第 10–12 周）

- 接入结构化学习数据的教练解释层。
- 内测事件、反馈入口、数据导出 / 删除。
- 小规模用户观察首次跟弹、有效练习时长、D1 / D7 与推荐完成率。
- 输出 V2.0 beta readiness review。

Exit gate：核心练习链路稳定、数据可信、问题反馈闭环可用；不以“AI 功能齐全”作为发布标准。

### 依赖关系

- Wave 0 → Wave 1 是硬依赖。
- Wave 1 的 benchmark 是 CNN Go / No-Go 的硬门禁。
- Music IR 可与 Wave 1 并行，但导入 UI 必须复用现有播放器 / 跟弹接口。
- Learning mastery 更新依赖可信 Recognition event；无可信事件时可做 onboarding 和手动技能标记，但必须标注为 self-reported。
- AI Coach 依赖 C1 数据闭环，不得提前伪造学习建议。
- 商业化基础设施可以调研，但支付不阻塞内测。

---

## 8. 任务编号与交付清单

| ID | 优先级 | 任务 | 主要交付 |
|---|---|---|---|
| BASE-001 | P0 | 版本 / 标签 / APK 基线统一 | version audit |
| BASE-002 | P0 | 文档事实状态同步 | baseline inventory |
| A0-01 | P0 | Oboe 生命周期与 callback 审计 / 修复 | lifecycle tests |
| A0-02 | P0 | MixingBus 跨线程状态安全 | TSAN / regression |
| A1-01 | P0 | Android 设备矩阵 | device matrix |
| A1-02 | P0 | 30 分钟长稳与诊断 | Wave D report |
| A2-01 | P0 | Recognition 数据集与标签协议 | dataset card |
| A2-02 | P0 | 规则引擎 benchmark | benchmark report |
| A2-03 | P1 | 置信度校准与 uncertain 状态 | calibration report |
| A3-01 | P1 | CNN PoC（受 Go / No-Go 门控） | model card |
| A3-02 | P1 | 端侧推理与降级集成 | device inference report |
| B0-01 | P1 | Music IR schema | schema + ADR |
| B0-02 | P1 | 旧格式 adapter | conversion tests |
| B0-03 | P1 | 曲谱质量 validator | rubric report |
| B1-01 | P1 | 私有曲谱导入 MVP | import flow |
| B1-02 | P1 | DRAFT / VERIFIED / PUBLISHED 状态 | state machine |
| B2-01 | P1 | 20–30 首精品内容样板 | catalog QA report |
| C0-01 | P0 | Learner 真实调用链审计 | integration map |
| C0-02 | P1 | 学习状态持久化加固 | migration / recovery tests |
| C1-01 | P1 | 练习—记录—续练闭环 | end-to-end test |
| C2-01 | P1 | 确定性推荐与解释 | recommendation tests |
| C3-01 | P2 | LLM 教练解释层 | safety / quality eval |
| D0-01 | P1 | 内测漏斗事件 | event spec |
| D1-01 | P1 | 产品指标看板 | cohort report |
| D2-01 | P2 | WorkManager 召回 | opt-in reminder |
| D2-02 | P2 | 账号 / 同步 / 支付方案 | ADR / product decision |

每个任务的 PR 必须包含：问题描述、范围、文件路径、数据 / API 契约、测试、风险、回滚策略、截图或报告、未完成项。不得只提交“完成说明”。

---

## 9. 测试策略与发布门禁

### 9.1 测试金字塔

1. **Unit**：DSP 数学、时间换算、Music IR validator、推荐算法、mastery 更新、序列化迁移。
2. **Property / Fuzz**：MusicXML / MXL / GP 文件解析、时间轴边界、bank header、畸形文件。
3. **Host Integration**：C++ engine、scheduler、sample bank、离线渲染、TSAN / ASAN 可运行范围。
4. **Android Instrumented**：JNI、Oboe stream lifecycle、前后台、音频焦点、route change。
5. **Device Matrix**：真实吉他、手机麦克风、外放串音、30 分钟长稳。
6. **Human QA**：盲听音质、谱面可演奏性、错误诊断是否误导新手。

### 9.2 发布门禁

V2.0 beta 至少满足：
- P0 音频生命周期 / 数据竞争问题关闭。
- 首轮设备矩阵无阻断级崩溃、静音或不可恢复故障。
- Recognition benchmark 可复现，误报 / 漏报和 abstain 比例公开。
- 用户练习记录可重算、可导出、可删除；低置信结果不提升 mastery。
- 导入曲谱明确显示私有 / 待确认状态，版权来源可追溯。
- 无账号、无网络仍可完成核心练习。
- 内测隐私说明、数据授权、反馈渠道可用。

### 9.3 不允许的发布声明

- 未真机测试不得声称“全机型低延迟”。
- 未盲评不得声称“音质达到某竞品百分比”。
- 未在 hold-out 真实录音集验证不得声称 CNN 提升识别准确率。
- 未经授权不得声称可以合法提供热门商业歌曲曲库。
- HPSS / 频带掩码不得宣传成神经网络级高质量 stem separation。
- AI 自动生成的谱不得宣传为原曲官方谱。

---

## 10. 隐私、版权与模型治理

### 10.1 音频隐私

- 默认端侧处理、默认不上传原始音频。
- 训练数据回传必须独立 opt-in，不得捆绑基础功能授权。
- 用户可撤回授权、删除上传样本和查看数据用途。
- 上传前去除不必要元数据；对录音设置时长、大小和保留期限。
- 云端任务完成后按明确期限删除原始音频；派生结构化特征也要定义保留策略。
- 不以“匿名化”掩盖可重新识别风险。

### 10.2 版权与开源许可

- 每个公开曲目必须保存作品 / 编配 / 录音三个层面的权利来源。
- 公版作品不代表任意现代编配、录音和歌词版本均为公版。
- 导入工具只处理用户有权使用的文件，不抓取受限站点、不绕过 DRM。
- 每个模型、数据集、音源、第三方库记录许可证、用途限制和 NOTICE。
- 任何 CC BY / NC / SA / GPL 组件进入闭源商业分发前必须经过许可审查。

### 10.3 模型治理

每个模型版本必须记录：
- model_id / version / hash；
- training dataset version / license；
- validation / hold-out metrics；
- known limitations；
- quantization / runtime；
- supported device matrix；
- rollback version；
- 是否允许云端使用 / 端侧使用。

模型更新采用版本化灰度，不允许远端静默替换导致识别结果不可复现。

---

## 11. 工程交付约定

### 11.1 分支策略

- 每个 Wave 使用独立 feature branch。
- 禁止直接在 main 上进行多任务开发。
- PR 必须基于最新 main，拆分可独立回滚的变更。
- P0 修复优先小 PR，不与大规模 UI / 模型改造混合。
- main 合并后记录 merge SHA、CI run URL 和设备报告链接。

### 11.2 建议新增目录

按需要逐步创建，不要求一次性建立空目录：

- docs/quality/：音频识别、曲谱、模型、真机质量报告。
- docs/adr/：Music IR、模型运行时、数据持久化、隐私与同步决策。
- data/recognition-benchmark/：仅存公开 / 已授权数据清单、脚本和标注 schema；大体积音频不直接入 Git。
- models/：仅存小型模型元数据 / 下载说明；大权重使用受控制品存储并记录 SHA。
- android-app/app/src/main/.../recognition/：DSP / inference adapter（最终包名按当前架构评审确定）。

### 11.3 命令与可复现性

当前任务书不预设所有 Gradle / CMake / Python 命令已验证。Wave 0 必须先从仓库实际 wrapper、CMakeLists、依赖文件和 CI 配置中核实命令，再写入 CONTRIBUTING / CI。所有报告记录命令、环境、退出码和 commit SHA。

---

## 12. Go / No-Go 决策点

### G1：是否训练 CNN

Go 条件：
- 有明确、可量化的规则识别短板；
- 训练数据授权完整且 hold-out 可靠；
- DSP + CNN 在真实手机集上改善关键指标；
- 误报率不恶化；
- 中端设备资源预算通过。

否则 No-Go：继续优化 DSP、校准、时序对齐和录音体验，积累真实数据。

### G2：是否上云端 Stem Separation

Go 条件：
- 有用户明确需求与可验证付费意愿；
- 目标模型许可证适合商业使用；
- 单分钟成本、队列时延、存储和带宽预算可接受；
- 上传音频版权、隐私和删除机制明确。

否则保持本地基础功能，不把当前 HPSS 结果包装成高质量分轨。

### G3：是否启动 LLM 教练

Go 条件：
- 练习记录、技能状态和诊断证据可信；
- 有结构化错误代码和可解释推荐；
- LLM 输出经过事实一致性、安全性和有用性评测；
- 可回退到规则文案。

否则先做规则化练习建议。

### G4：是否扩张公开曲库

Go 条件：
- 合法内容来源可持续；
- 审核产能与质量门禁建立；
- 新曲目能带来真实练习启动 / 完成增益。

否则优先发展用户私有导谱与少量精品曲目。

---

## 13. 首周执行清单（立即启动）

1. BASE-001：核实 main、tag、Gradle version、APK versionCode / versionName 的对应关系。
2. BASE-002：将上位方案中的“已完成 / 待完成”状态与 main 代码逐项同步。
3. C0-01：画出 Learner 数据从 UI 到持久化、推荐和续练的真实调用链。
4. A0-01 / A0-02：对 Oboe callback、error callback、MixingBus 并发访问做定点审计并提交 P0 修复。
5. A1-01：确定首批 5 台 Android 真机和责任人。
6. A2-01：冻结音频 benchmark 标签 schema、授权与 hold-out 切分方案。
7. 输出 Wave 0 review，决定 Wave 1 设备测试与 benchmark 的正式入口。

### 首周结束必须交付

- 基线核验报告（含 commit SHA）。
- P0 风险列表及修复 PR。
- Learner 调用链图。
- 首批设备矩阵和测试日程。
- Recognition dataset card / label schema。
- 经核实的构建、测试命令。

**首周不启动大规模 CNN 训练、不开发云端分轨、不把 LLM 接入评分链路。**

---

## 14. 评审记录模板

每次 Wave 评审至少记录：

- 基线 commit / head commit：
- 本 Wave 目标：
- 已完成任务 ID：
- 代码状态：IMPLEMENTED / INTEGRATED / TESTED / DEVICE-VERIFIED / RELEASED：
- 自动化测试命令与结果：
- 真机型号、OS、路由和结果：
- Benchmark 数据版本与指标：
- 许可证 / 隐私审查：
- 未关闭 P0 / P1：
- 回滚方式：
- Go / No-Go 决策：
- 评审人 / 日期：

---

**最终原则：先把“听懂用户弹奏”做可信，再把“知道用户怎么进步”做真实，最后才让 AI 教练把这些能力表达出来。**
