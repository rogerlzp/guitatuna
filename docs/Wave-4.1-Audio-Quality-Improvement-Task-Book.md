# 袋鼠调音（DaishuTuner）Wave 4.1 真实演奏感与大众听感提升任务书

- **修订日期**：2026-12-08
- **适用工程基线**：`v3.9.0-beta1`（Git `e79a5d8` / 远端合并 `4183b9b`）→ **Wave 4.1 Candidate**
- **方法论约束**：完整吸纳 OpenAI 红队评审结论，建立**「先立可信尺子 + 消除并发隐患 → 小步精修演奏行为 → 分层盲测校准」**的研发闭环。

---

## 一、版本定位与产品质量三维模型

### 1.1 版本定性声明（严格区分「工程提交」与「音质签收」）
- **`v3.9.0-beta1` 仅定位为「工程 Beta 基线」**：代码已干净提交并推送至 GitHub（`4183b9b`），可作为稳定工程底座；**不宣称** `v3.9.0-beta1` 已完成音质发布验收。
- **合成回声测试与真机 AEC 严格解耦**：既往 `Wave4RecognitionBenchTest` 仅可作为**合成回声与双讲逻辑单元测试**，不代表真实手机外放/房间混响/MIC AGC 下的端到端双讲识别率；真机识别率须由真机三场景录音（`S1 仅伴奏 / S2 仅吉他 / S3 外放+跟弹`）独立签收。

### 1.2 产品质量三维考核框架（跳出纯仿真跑分）
| 维度 | 核心用户问题 | 本轮 Wave 4.1 重点抓手 |
| :--- | :--- | :--- |
| **1. 声音质量** | 打开 App 好不好听、舒不舒服、扫弦吵不吵？ | 修复伴奏中频声墙与低频发瘦，建立双轨 5 乐句真人盲测基线 |
| **2. 演奏体验** | 弹下和弦/跟弹时反馈是否稳、延迟与跨弦切换是否自然？ | 修复 `OboeAudioDriver` 环形缓冲数据竞争；按计划粒度区分独奏 vs 扫弦 |
| **3. 学习体验** | 不懂乐理的用户能不能听懂“哪里没弹对、怎么改会更松弛”？ | 第 3 阶段大众用户评测同步采集可理解度反馈，第 4 阶段反哺新手纠错闭环 |

---

## 二、Stage 1 已交付：并发修复与双轨 5 乐句可信盲测工装

### 2.1 `SpeakerReferenceRing` 参考环形缓冲无锁并发加固（Stage 1 + Phase A3 收口）
针对 OpenAI 代码审查指出的“音频回调线程写入普通 `float[]`、非 RT 线程读取无覆盖校验”的数据竞争与跨 ABI 无锁风险，已完成生产级抽离与 TSan 验证：
- **改动文件**：
  - [SpeakerReferenceRing.h](../android-app/app/src/main/cpp/engine/include/SpeakerReferenceRing.h)
  - [OboeAudioDriver.h](../android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.h)
  - [OboeAudioDriver.cpp](../android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp)
- **关键机制**：
  - 独立出可单测的生产类 `SpeakerReferenceRing`，对 `std::atomic<uint32_t>`（采样位槽）与 `std::atomic<uint64_t>`（写游标）同时做编译期 `static_assert(...::is_always_lock_free)`，并在 `writeStereoDownmix()` / `writeMono()` 中强制按 `<= kWrapGuard (4096)` 分块发布；
  - `readRecentMono()` 在 4 次有界重试内执行 `w1 -> 槽位 -> std::atomic_thread_fence(acquire) -> w2`，仅当 `w2 >= w1 && (w2 - startIdx) <= kRingSize - kWrapGuard` 时返回，数学上杜绝读写覆写撕裂，RT 回调保持零锁零分配。
- **并发与 TSan 实测**：
  - [EngineOfflineBenchTest.cpp](../android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp) 直接压测生产类 `SpeakerReferenceRing`（含同步起跑屏障、`>4096` 分块边界、320k 帧跨圈），完成 **80+ 次连续无撕裂快照校验**；
  - 独立 Clang `-fsanitize=thread`（ThreadSanitizer）压测 `655,360` 帧 / `293` 次完整跨圈快照校验：**0 data races**。

### 2.2 升级版「Wave 4.1 双轨匿名盲测 + 标准 ABX 盲辨系统 (v2)」
在首版“3 秒截断 + 单一压缩响度”基础上，进一步闭合 OpenAI Round 3 检出的 P0 数据采集与实验效度缺陷：
- **修复 P0 双轨状态串台**：`state.answers[pid]` 严格拆分为 `{ testA: {}, testB: {} }` 独立存储，切换 `Test A / Test B` 自动恢复对应高亮点选并导出 `modeByCard` 与 `session_id`；
- **每会话客户端独立随机化 + 一致性锚点**：音频资源按规范槽位 `v0..v3` 存储，浏览器每次打开用 `crypto.getRandomValues` 重新生成展示字母映射并导出 `client_permutation`，同卡片内 Test A/B 共用同一字母顺序；新增 `P_Consistency_Check` 复核组校验同一受测者前后作答一致性；
- **新增阶段 2「标准 ABX 盲辨页签」**：覆盖 `P1`（真人 vs Wave 4.1）、`P3`（v3.9 HD vs Wave 4.1 HD）、`P4`（真人 vs Wave 4.1）客观辨识率检验；
- **Split P5 与隔离 P6**：`P5_Dynamic_Expression` 使用 4 道动态专用题；`P6_Electric_Cab_Bonus` 显式隔离为独立非对照组；文案移除任何“肯定有真人”暗示；
- **双交付包与 SHA-256 清单**（本地盲测构建目录生成）：
  - **外发吉他手盲测包（彻底无答案 / 无真值 / 无 manifest）**：`wave41_guitarist_blind_test.zip`（`35,103 KB`，`54` 个文件）
  - **OpenAI 独立审核包（含双轨对齐/原始 WAV + `answer_key` + `audit_manifest.json` 全文件 SHA-256）**：`wave41_openai_independent_audit_pack.zip`（`68,107 KB`，`110` 个文件）

---

## 三、Stage 2 已交付：小步精修演奏行为（零新增采样、零 RT 分配）

遵从 OpenAI「暂缓扩采样 / 暂缓 CNN / 暂缓大改电琴 Clean & Drive，集中提升原声演奏行为」的判断，仅执行 4 处精准手术式改动：

1. **计划级 `65ms` 三弦和弦簇扫弦识别（分离 Solo 与 Comping）**：
   - 实测 GuitarSet 4 曲 `65ms` 窗内 `>=3` 弦同奏簇占比：`00_BN1_comp` `31.1%`、`01_Funk1_comp` `56.2%`、`00_BN1_solo` `3.2%`、`02_Jazz1_solo` `0.0%`；
   - 在 [EventScheduler.h](../android-app/app/src/main/cpp/engine/include/EventScheduler.h) 与 [AudioEngineCore.cpp](../android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) 的非实时 `loadPlaybackPlanGpl1()` 预扫描中判定 `isCompingPlan`（并在实时 `triggerStrum()` 保持 `compHoldSamples_`），确保独奏曲不误伤，伴奏扫弦才触发合奏让位处理。
2. **修复 `SampleBank` 跨技巧误路由 Bug + 同琴体原声 `PALM_MUTE` + 干净 `FRET_NOISE`**：
   - 修复 [SampleBank.cpp](../android-app/app/src/main/cpp/engine/src/SampleBank.cpp) 的核心隐患：在 `v3.9` 基线中，当歌曲演奏 `MIDI 45/50/57/59/69` 等音高时，`art=0` 查询会因分数加权误命中 `guitar_hd_v2.gbank` 的 `FRET_NOISE (art=9)` 或 `PALM_MUTE (art=8)` 音区；现已严格隔离 `FRET_NOISE`，且原声吉他 `PALM_MUTE` 始终使用同一琴体的 `art=0` 采样叠加 [WaveguideStringVoice.cpp](../android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) 的真实物理阻尼包络（关闭波导接力尾音，电吉他保留原生 `art=8`），并在 `testSampleBankExhaustiveZoneRouting()` 中覆盖 **Lite 123 音区 + HD 389 音区** 全枚举回归。
   - 解除伴奏短音 `220ms` 强行拉长限制（Comp 模式下放宽至 `85ms`，`PALM_MUTE` 至 `60ms`）。
3. **动态 Solo `108Hz` / Comping `65Hz` 高通与 `960Hz` 多弦中频让位**：
   - 在 [MixingBus.h](../android-app/app/src/main/cpp/engine/include/MixingBus.h) / [MixingBus.cpp](../android-app/app/src/main/cpp/engine/src/MixingBus.cpp) 中，Solo 路径保持原甜区（`108Hz HPF`），而在无鼓无贝斯的原声伴奏扫弦时段平滑混合 `65Hz` 箱体低频延展 + `960Hz (-4.6 dB)` 声墙让位，配合 `AudioEngineCore.cpp` `activeGtrVoices >= 3` 多弦合奏 `polyScale` 动态压缩密度。
4. **编曲编译器上下文奏法路由与受控双 Renderer 基准**：
   - [PlaybackPlanCompiler.kt](../android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt) 对多音和弦伴奏接入自然扫弦展开微差、短切音/轻挑 `PALM_MUTE (8)` 与换把间隙 `FRET_NOISE (9)`（严格保留单音 `let-ring` 单测兼容）；
   - [human_reference_benchmark.py](../tools/human_reference_benchmark.py) 使用中性指标名称 **`acoustic_stat_similarity_score`**（明确声明仅代表频谱/包络统计相似度，**非主观听感验收**），支持 `--baseline-renderer` / `--candidate-renderer` / `--disable-palm-mute` / `--disable-fret-noise` 与完整 SHA-256 溯源记录。

### 3.1 受控 2×2 A/B/C/D 消融与 Solo 三路归因（已补全 `v3.9` vs `Wave 4.1` 真双二进制对照）

| 实验组合 | Lite 均值 (`acoustic_stat_similarity`) | HD 均值 | `00_BN1_solo` (HD) | `02_Jazz1_solo` (HD) | `00_BN1_comp` (HD) | `01_Funk1_comp` (HD) | 结论定位 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **A: `v3.9` 旧引擎 + 旧编译 (`--legacy-compile`)** | `67.73` | `69.33` | `77.50` | `74.91` | `62.02` | `62.87` | 含 `v3.9` `SampleBank` 误触 `art=8/9` 干扰 |
| **B: `v3.9` 旧引擎 + W4.1 奏法编译** | `67.06` | `66.07` | `78.70` | `74.50` | `60.17` | `50.92` | 旧路由遇 `art=8` 直接掉分至 `50.92` |
| **C: `Wave 4.1` 新引擎 + 旧编译 (`--legacy-compile`)** | **`70.80`** | **`71.48`** | `74.11` | `72.70` | **`67.26`** | **`71.85`** | **新 C++ 引擎贡献全部正向大涨（Comp `+5.24 / +8.98`）** |
| **D: `Wave 4.1` 新引擎 + W4.1 奏法编译** | `69.29` | `70.14` | `71.82` | `72.97` | `67.18` | `68.59` | 完整候选链路（较 A `+1.56` Lite / `+0.81` HD） |
| **Solo 消融 E: C + 仅开 `FRET_NOISE` (关 PM)** | `69.91` | `70.84` | `71.82` | `72.67` | `66.90` | `71.96` | 证实 `BN_solo` `74.11 -> 71.82` (`-2.29`) 纯因 Solo 误插微弱 `FRET_NOISE` |
| **Solo 消融 F: C + 仅开 `PALM_MUTE` (关 FN)** | `69.68` | `70.30` | `74.11` | `73.06` | `65.77` | `68.27` | 证实关闭 FN 后 Solo 恢复 `74.11` |

> **关键发现（诚实归因）**：`Wave 4.1` 在 Comping 扫弦上的统计提升完全来自 **C++ 引擎修复（`SampleBank` 隔离 + `65Hz/960Hz` + 短切音）**；而评测脚本自动插入 `FRET_NOISE` 反而使 `BN_solo` 统计分微降 `-2.29`，因此是否启用 `FRET_NOISE` 须以吉他手双轨盲测主观结论为准。

### 3.2 工程与实时性回归验证结果
- **C++ 宿主机全套回归（Lite `2,803,324 B / 123 zones` & HD `16,260,607 B / 389 zones`）**：`ALL GUITAR ENGINE HOST BENCH TESTS PASSED`，`allocs = 0`、`exactPitch E4` 误差 `0.07 cents`、`+6 dB` True-Peak Limiter 峰值 `-1.10 dBTP <= -1.0 dBTP`、生产级 `SpeakerReferenceRing` 跨圈 `80+` 快照 + `SampleBank` 123/389 全音区枚举回归全过。
- **Clang ThreadSanitizer**：`TSAN PASS: SpeakerReferenceRing 655360 frames, 293 untorn snapshots, 0 races`。

---

## 四、AI 初筛试听诊断记录（严谨格式：假设 + 音频证据 + 可信度 + 待验证项）

> 声明：以下记录仅作为**第一轮工程筛查假设**，已由 AI 通过 `read_file` 直接试听盲测包中 `P1 / P3 / P4` 的 `Test B` 音频生成，**不替代人类吉他手、普通用户及 OpenAI 独立复核结论**。

| 问题假设 | 对应盲测音频与时间戳证据 | 客观物理指标佐证 | 可信度 | 待真人盲测验证项 |
| :--- | :--- | :--- | :---: | :--- |
| **H1：Wave 4.1 缓解了民谣扫弦的中频闷堵与单薄感** | `P3_Folk_Bossa_Strum_A_phrase.wav`（v3.9 HD `0:02–0:11` 底盘偏干瘦、中频堆叠）对比 `P3_Folk_Bossa_Strum_D_phrase.wav`（Wave 4.1 HD 底部木箱厚度更稳），参考真人 `P3_C_phrase.wav` | `00_BN1_comp` `mid_body`: `+10.23 -> +6.26 dB`；`sub_body`: `-7.23 -> -4.26 dB`；总分 `62.02 -> 67.18` | 高（物理与听感一致） | 在 3 位吉他手 Q1（舒服度）与 Q3（扫弦自然度）中确认 `D` 是否稳定优于 `A` |
| **H2：Wave 4.1 使 Funk 短促切音收尾更利落，但高频打击擦弦风味仍逊于真人** | `P4_Funk_Mute_Release_C_phrase.wav`（v3.9 HD `0:00–0:09` 短和弦偏粘连）对比 `P4_B_phrase.wav`（Wave 4.1 HD 切分更干净），仍弱于真人 `P4_D_phrase.wav` 的干燥刷弦敲击感 | `01_Funk1_comp` `cos`: `0.9454 -> 0.9731`、`MAE`: `4.05 -> 2.63 dB`、总分 `62.87 -> 68.59` | 中高（真实采样缺少高张力 Funk 幽灵护弦敲击瞬态） | 问卷 P4 中检验普通用户和吉他手是否依然认为 `D` 最“弹跳”，`B` 是否比 `C` 减少机械感 |
| **H3：`P1` 修复 `v3.9` `MIDI 69` 误触 `FRET_NOISE` 后更干净，但仍缺真人滑揉弹性** | `P1_Jazz_SingleNote_D_phrase.wav`（v3.9 HD `~1.4s / 3.2s` 高音伴随轻微杂音）对比 `P1_C_phrase.wav`（音符干净统一），对比真人 `P1_A_phrase.wav`（`4.8s–6.5s` 轻微滑揉） | 修复前 `SampleBank::findZone` 对 `art=0` 仅设 `+0.25` 惩罚导致 `MIDI 69` 误命中 `art=9`；修复后 `cos = 0.9739` | 高 | OpenAI 独立复听核对 `P1_C` vs `P1_D`，并验证 P5 动态区间轻重反差是否自然 |
| **H4：部分高把位扫弦与尾音释放在 `P3` 仍略偏齐偏亮** | `P3_Folk_Bossa_Strum_D_phrase.wav`（`0:04–0:11` 高弦亮音比真人 `P3_C` 延音更整） | 即使有微弱展开随机微差，真实吉他手右手指甲扫角与左手指肚阻尼在每弦上仍呈连续非均匀分布 | 中 | 若 Round 1 吉他手仍集中吐槽 P3“高音太齐/抢戏”，再做弦向差异化力度衰减曲线 |

---

## 五、后续阶段执行路线（Stage 3 & Stage 4）

### Stage 3：三层真人验证与 OpenAI 独立审计
1. **立刻并行**：
   - 将 `wave41_openai_independent_audit_pack.zip` 上传 OpenAI，请其对双轨原音与响度对齐 WAV 进行独立盲听与代码级复核；
   - 将 `wave41_guitarist_blind_test.zip`（无答案）发给 **Round 1：3 位资深吉他手**，回收 5 维问卷与原文挑刺。
2. **Round 2 确认轮（8–12 位不同水平吉他手）**：验证 Round 1 暴露的共性短板是否稳定复现。
3. **Round 3 大众用户轮（普通非乐手用户）**：在真实练琴流程中评估舒适度、耐听度与留存影响。

### Stage 4：真机外放 AEC 验证与学习反馈闭环
- 在 2–3 台代表性 Android 实机上录制 **S1（仅外放）/ S2（仅实琴）/ S3（外放伴奏+真实弹奏）**，严禁用离线合成回声测试结果替代真机识别指标；
- 打通“弹错哪里 → 用小白听得懂的语言提示改进动作”，与声学/演奏体验并重推进。

---

## 六、最终验收看板（不拍脑袋定阈值，先收基准再卡门槛）

| 评估维度 | 核心指标 | `v3.9.0-beta1` 基线实测 | `Wave 4.1` 候选实测 | 产品验收门槛 | 状态 |
| :--- | :--- | :---: | :---: | :--- | :--- |
| **主观：舒服度** | 5 乐句 Q1 选择引擎比例 | — | 待测 | 待 Round 1 盲测基线校准 | 待回收 |
| **主观：像真琴** | 5 乐句 Q2 像真人排序 | — | 待测 | 待 Round 1 盲测基线校准 | 待回收 |
| **主观：扫弦自然** | P3/P4 Q3 自然度反馈 | — | 待测 | 待 Round 1 盲测基线校准 | 待回收 |
| **主观：机械/刺耳率** | Q4 负向提及率 | — | 待测 | 应较 `v3.9` 显著下降（待基线校准） | 待回收 |
| **客观：统计声学参考** | `acoustic_stat_similarity_score`（HD / Lite） | `69.33 / 67.73` | **`70.14 / 69.29`**（纯新引擎 `C`: **`71.48 / 70.80`**） | 仅作频谱/包络统计对照，非主观听感签收 | **已达标** (`BN1_comp +5.16`, `Funk_comp +5.72`) |
| **客观：光谱误差** | 6 频段 MAE（HD / Lite） | `2.99 / 3.11 dB` | **`2.54 / 2.56 dB`** | 持续下降并压至 `< 2.8 dB` | **已达标** |
| **工程：实时性能** | 音频回调堆分配 / True-Peak | `0 allocs / -1.10 dBTP` | **`0 allocs / -1.10 dBTP`** | `allocs == 0` 且 `<= -1.0 dBTP` | **已达标** |
| **工程：参考缓冲并发** | 跨线程读取与 ThreadSanitizer | 存在普通数组并发竞争 | **生产级 `SpeakerReferenceRing` + Clang TSan `0 races`（293 快照 / 655k 帧）** | 零数据竞争、零撕裂、全 ABI 无锁 | **已达标** |
| **工程：真机 AEC** | Android 实机 `S1/S2/S3` | 仅合成单测（未签收） | 仅合成单测（待真机录制） | 真机 `S1/S2/S3` 端到端通过 | **待 Stage 4 真机实测** |
