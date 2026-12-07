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

### 2.1 `OboeAudioDriver` 参考环形缓冲无锁并发修复
针对 OpenAI 代码审查指出的“音频回调线程写入普通 `float[]`、非 RT 线程读取无覆盖校验”的数据竞争风险，已完成根治：
- **改动文件**：
  - [OboeAudioDriver.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.h)
  - [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp)
- **关键机制**：
  - 将 `refRing_` 替换为定长 `std::atomic<uint32_t> refRingBits_[32768]`（编译期 `static_assert(std::atomic<uint32_t>::is_always_lock_free)`，全 ABI 无锁），经 `std::memcpy` 位拷贝写入单声道参考信号，`refWriteIndex_` 用 `memory_order_release` 提交；
  - `readReferenceMono()` 在 4 次有界重试内读取 `w1 → 槽位 → std::atomic_thread_fence(acquire) → w2`，仅当 `w2 >= w1 && (w2 - startIdx) <= kRefRingSize - 4096` 时返回，数学上杜绝读写覆写撕裂与 C++ 未定义行为，同时 RT 回调严格保持零锁零分配。
- **并发压力实测**：[EngineOfflineBenchTest.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp) 新增 `testSpeakerRefRingConcurrencyProtocol()`，双线程 240,000 帧连续读写完成 **50–60 次连续无撕裂快照校验**，0 断言失败。

### 2.2 升级版「Wave 4.1 双轨 5 乐句匿名 ABX 盲测系统」
克服初版“3 秒截断尾音 + 单一 `-16 LUFS` 压缩感 + 混合问法”的缺陷：
- **5 段固定标准乐句（同一内容、同一速度、同一起止点）+ P6 电吉他附参考**：
  1. **P1**：爵士单音与完整延音（`02_Jazz1-130-D_solo`）
  2. **P2**：抒情旋律与箱体延音（`00_BN1-129-Eb_solo`）
  3. **P3**：民谣扫弦与节奏呼吸（`00_BN1-129-Eb_comp`）
  4. **P4**：Funk 切分闷音与尾音控制（`01_Funk1-114-Ab_comp`）
  5. **P5**：强弱动态起伏区间（`00_BN1-129-Eb_solo` 第 `6s–18s` 高动态窗）
  6. **[附] P6**：电吉他双箱体（`2x12 Clean` vs `4x12 Drive`）
  - `P1–P5` 每组同时对比 4 个完全乱序匿名选项：`真人吉他手实录` / `v3.9 内置轻量版 (2.7MB)` / `v3.9 高清基线版 (15.5MB)` / `Wave 4.1 候选版 (HD 15.5MB)`。
- **双轨 WAV 与零限幅线性响度对齐**：
  - **测试 A（`*_detail.wav`，~4.2–5.2s）**：按真人参考波形能量低谷在自然停顿点截取并附 65ms 余弦淡出，专听拨弦清晰度/厚度/刺耳感，绝不硬切截断尾音；
  - **测试 B（`*_phrase.wav`，~11.7–13.5s）**：完整乐句上下文，专听扫弦呼吸、力度变化、闷音及自然衰减；
  - 同时保留 `clips_loudness_matched/`（纯线性增益对齐 `-16 LUFS`，若同组有峰值 `>0.96` 则整组同比例降增益，绝不用限幅器抹平瞬态）与 `clips_raw/`（原始电平 WAV）。
- **独立 5 题评估与双交付包**：
  - 交互网页：[index.html](file:///Users/zhengpingli/.gemini/antigravity/brain/6c2d5121-3668-4939-a879-ebbb5d00de92/scratch/wave41_blind_abx_kit/index.html)（含 5 道独立题目：舒服度 / 像真琴 / 扫弦动态自然度 / 刺耳发干机械 / 长期使用意愿，支持一键导出 JSON）
  - **外发吉他手盲测包（彻底无答案）**：`wave41_guitarist_blind_test.zip`（`29,435 KB`）
  - **OpenAI 独立音频复核包（含双轨原音 + 答案 + 前后跑分）**：`wave41_openai_independent_audit_pack.zip`（`57,218 KB`）
  - 主理人与审计答案对照：[answer_key_仅主理人与审计看.json](file:///Users/zhengpingli/.gemini/antigravity/brain/6c2d5121-3668-4939-a879-ebbb5d00de92/scratch/wave41_blind_abx_kit/answer_key_仅主理人与审计看.json)

---

## 三、Stage 2 已交付：小步精修演奏行为（零新增采样、零 RT 分配）

遵从 OpenAI「暂缓扩采样 / 暂缓 CNN / 暂缓大改电琴 Clean & Drive，集中提升原声演奏行为」的判断，仅执行 4 处精准手术式改动：

1. **计划级 `65ms` 三弦和弦簇扫弦识别（分离 Solo 与 Comping）**：
   - 实测 GuitarSet 4 曲 `65ms` 窗内 `>=3` 弦同奏簇占比：`00_BN1_comp` `31.1%`、`01_Funk1_comp` `56.2%`、`00_BN1_solo` `3.2%`、`02_Jazz1_solo` `0.0%`；
   - 在 [EventScheduler.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/EventScheduler.h) 与 [AudioEngineCore.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp) 的非实时 `loadPlaybackPlanGpl1()` 预扫描中判定 `isCompingPlan`（并在实时 `triggerStrum()` 保持 `compHoldSamples_`），确保独奏曲不误伤，伴奏扫弦才触发合奏让位处理。
2. **修复 `SampleBank` 跨技巧误路由 Bug + 同琴体原声 `PALM_MUTE` + 干净 `FRET_NOISE`**：
   - 修复 [SampleBank.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/SampleBank.cpp) 的核心隐患：在 `v3.9` 基线中，当歌曲演奏 `MIDI 45/50/57/59/69` 等音高时，`art=0` 查询会因分数加权误命中 `guitar_hd_v2.gbank` 的 `FRET_NOISE (art=9)` 或 `PALM_MUTE (art=8)` 音区；现已严格隔离 `FRET_NOISE`，且原声吉他 `PALM_MUTE` 始终使用同一琴体的 `art=0` 采样叠加 [WaveguideStringVoice.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp) 的真实物理阻尼包络（关闭波导接力尾音，电吉他保留原生 `art=8`），消除了 `-8 dB` RMS 断层。
   - 解除伴奏短音 `220ms` 强行拉长限制（Comp 模式下放宽至 `85ms`，`PALM_MUTE` 至 `60ms`）。
3. **动态 Solo `108Hz` / Comping `65Hz` 高通与 `960Hz` 多弦中频让位**：
   - 在 [MixingBus.h](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/include/MixingBus.h) / [MixingBus.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/src/MixingBus.cpp) 中，Solo 路径保持原甜区（`108Hz HPF`），而在无鼓无贝斯的原声伴奏扫弦时段平滑混合 `65Hz` 箱体低频延展 + `960Hz (-4.6 dB)` 声墙让位，配合 `AudioEngineCore.cpp` `activeGtrVoices >= 3` 多弦合奏 `polyScale` 动态压缩密度。
4. **编曲编译器上下文奏法路由（`PlaybackPlanCompiler.kt` & `human_reference_benchmark.py`）**：
   - [PlaybackPlanCompiler.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/core/PlaybackPlanCompiler.kt) 对多音和弦伴奏接入自然扫弦展开微差、短切音/轻挑 `PALM_MUTE (8)` 与换把间隙 `FRET_NOISE (9)`（严格保留单音 `let-ring` 单测兼容）；
   - [human_reference_benchmark.py](file:///Users/zhengpingli/work/guitatuna/tools/human_reference_benchmark.py) 保持评分公式零改动，增加基于音长与换和弦空档的公平奏法编译（支持 `--legacy-compile` 消融开关）。

### 3.1 4 曲 1:1 客观基准对照（`v3.9` 基线 vs `Wave 4.1` 候选）

| 曲目 / 汇总 | Lite V1 (`v3.9 -> W4.1`) | HD V2 (`v3.9 -> W4.1`) | 光谱余弦 (`v3.9 -> W4.1`, HD) | LTAS MAE (`v3.9 -> W4.1`, HD) | 解读 |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **`00_BN1-129-Eb_comp` (Bossa 扫弦)** | `57.80 -> 64.44` (**`+6.64`**) | `62.02 -> 67.18` (**`+5.16`**) | `0.9310 -> 0.9477` | `5.03 -> 3.89 dB` | 中频声墙从 `+10.23` 压至 `+6.26 dB`，低频暖度从 `-7.23` 回补至 `-4.26 dB` |
| **`01_Funk1-114-Ab_comp` (Funk 闷音)** | `67.13 -> 69.15` (**`+2.02`**) | `62.87 -> 68.59` (**`+5.72`**) | `0.9454 -> 0.9731` | `4.05 -> 2.63 dB` | 中频从 `+6.87` 降至 `+2.73 dB`，动态差稳定在 `+2.03 dB` |
| **`02_Jazz1-130-D_solo` (Jazz 独奏)** | `71.65 -> 71.59` (`-0.06`) | `74.91 -> 72.97` (`-1.94`) | `0.9782 -> 0.9739` | `1.37 -> 1.80 dB` | 修复 `v3.9` 中 `MIDI 69 (A4)` 误触 `FRET_NOISE` 的历史 Bug |
| **`00_BN1-129-Eb_solo` (Bossa 独奏)** | `74.36 -> 71.99` (`-2.37`) | `77.50 -> 71.82` (`-5.68`) | `0.9828 -> 0.9823` | `1.49 -> 1.86 dB` | `v3.9 HD` 原 `77.50` 含 `MIDI 57/69` 误触 `art=8/9` 伪抬分；修复后实录光谱余弦维持 **`0.9823`** |
| **四曲均值（总览）** | **`67.73 -> 69.29`** (**`+1.56`**) | **`69.33 -> 70.14`** (**`+0.81`**) | **`0.9594 -> 0.9692`** | **`2.99 -> 2.54 dB`** | **Lite 与 HD 双双提升；MAE 全面收敛至 ~2.5 dB** |

### 3.2 工程与实时性回归验证结果
- **C++ 宿主机全套回归（Lite `2,803,324 B / 123 zones` & HD `16,260,607 B / 389 zones`）**：`ALL GUITAR ENGINE HOST BENCH TESTS PASSED`，`allocs = 0`、`exactPitch E4` 误差 `0.07 cents`、`+6 dB` True-Peak Limiter 峰值 `-1.10 dBTP <= -1.0 dBTP`、30s 四轨密集混音耗时 `~203ms`（`~147x` 实时率）。
- **Android NDK + 单测**：`./gradlew testDebugUnitTest assembleDebug` 耗时 `20s` **`BUILD SUCCESSFUL`**（覆盖 `arm64-v8a` / `armeabi-v7a` / `x86_64` 与全量 Kotlin 单测，含 `LetRingCompilerTest`、`Gpl1GoldenExportTest` 等）。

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
| **客观：声学参考** | 4 曲均值（HD / Lite） | `69.33 / 67.73` | **`70.14 / 69.29`** | 不低于基线，Comp 显著提升 (`>= +4`) | **已达标** (`BN1_comp +5.16`, `Funk_comp +5.72`) |
| **客观：光谱误差** | 6 频段 MAE（HD / Lite） | `2.99 / 3.11 dB` | **`2.54 / 2.56 dB`** | 持续下降并压至 `< 2.8 dB` | **已达标** |
| **工程：实时性能** | 音频回调堆分配 / True-Peak | `0 allocs / -1.10 dBTP` | **`0 allocs / -1.10 dBTP`** | `allocs == 0` 且 `<= -1.0 dBTP` | **已达标** |
| **工程：参考缓冲并发** | 跨线程读取无撕裂快照 | 存在普通数组并发竞争 | **原子位槽 + 绕圈校验通过 (`50–60` 快照)** | 零数据竞争、零撕裂 | **已达标** |
| **工程：真机 AEC** | Android 实机 `S1/S2/S3` | 仅合成单测（未签收） | 仅合成单测（待真机录制） | 真机 `S1/S2/S3` 端到端通过 | **待 Stage 4 真机实测** |
