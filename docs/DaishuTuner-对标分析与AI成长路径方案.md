# 袋鼠调音（Daishu Tuner）对标头部、学习者成长路径与 AI 原生方案

- 版本：v2.1（补充 AI 追赶矩阵与端侧 CNN 训练/数据方案）
- 日期：2026-12-07
- 工程基线：Android `com.daishu.tuner`（`v3.4.0-beta2`，`versionCode = 8`，内部代码路径 `com/guitatuna/app`）、18 首无争议公版曲目（含 5 首 L3 旗舰精修曲目）、`2.43 MiB / 109` 音区 CC0 真采样库 `guitar_v1.gbank`
- 关联文档：
  - [`GuitaTuna-v1.0-评审意见与修订方案.md`](./GuitaTuna-v1.0-%E8%AF%84%E5%AE%A1%E6%84%8F%E8%A7%81%E4%B8%8E%E4%BF%AE%E8%AE%A2%E6%96%B9%E6%A1%88.md)
  - [`DaishuTuner-v1.0-冻结版技术产品方案.md`](./DaishuTuner-v1.0-%E5%86%BB%E7%BB%93%E7%89%88%E6%8A%80%E6%9C%AF%E4%BA%A7%E5%93%81%E6%96%B9%E6%A1%88.md)
  - [`Guitar-Audio-Engine-V1.0-技术架构升级方案.md`](./Guitar-Audio-Engine-V1.0-%E6%8A%80%E6%9C%AF%E6%9E%B6%E6%9E%84%E5%8D%87%E7%BA%A7%E6%96%B9%E6%A1%88.md)
  - [`Guitar-Audio-Engine-V1.0-Stabilization-与-V1.1-执行计划.md`](./Guitar-Audio-Engine-V1.0-Stabilization-%E4%B8%8E-V1.1-%E6%89%A7%E8%A1%8C%E8%AE%A1%E5%88%92.md)
  - [`DaishuTuner-合规开源音频替代与演进路线图.md`](./DaishuTuner-%E5%90%88%E8%A7%84%E5%BC%80%E6%BA%90%E9%9F%B3%E9%A2%91%E6%9B%BF%E4%BB%A3%E4%B8%8E%E6%BC%94%E8%BF%9B%E8%B7%AF%E7%BA%BF%E5%9B%BE.md)
  - [`music-qa/ITERATION-SUMMARY.md`](./music-qa/ITERATION-SUMMARY.md) · [`music-qa/RUBRIC-V2.md`](./music-qa/RUBRIC-V2.md)

> **核心主线**：功能不应堆成工具箱，而要串成「**调音 → 推荐能弹的歌 → 分段渐进练 → 可信单点反馈与 1 分钟处方 → 次日续练 → 成长周报**」的用户成长闭环。2026-12-07 这一轮迭代已将**学习者数据层、`S0–S7` 成长闭环、`C++17 + Google Oboe` 低延迟真采样音频引擎、干净室商用合规 DSP 与自动化 CI 门禁**全面落地；下一阶段的胜负手在于 **真机矩阵验收、合法曲库规模化扩充、端侧多音小模型升级与商业化/召回基建**。

---

## 第一部分：对标分析

### 1.1 总判断（已落地闭环 vs 剩余结构性缺口）

经过本轮端云协同改造，项目已从“四个模块各自为战的原型”演进为“**成长闭环 + 专业音频底座均已跑通可测基线**”的准内测产品：

| 理想的用户成长路径 | v1.0 初始状态 | **当前状态（2026-12-07）** | 已落地能力与剩余缺口 |
|---|---|---|---|
| ① 不注册，直接调音 | 🟡 能用 | ✅ **已落地** | 首次进入调音台展示麦克风隐私前置说明，不强制注册即初始化本地 `learner_id`（[`TunerScreen.kt`](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/TunerScreen.kt)） |
| ② 调音完成后推荐 3 首歌 | ❌ | ✅ **已落地** | 锁定 4+ 弦触发 `tuner_session_complete`，展示 1 题可跳过水平问答，实时输出「现在就能弹 / 再学 1 个和弦就能弹 / 偏好或热门」3 卡 |
| ③ 按已掌握的和弦推荐能弹的歌 | ❌ | 🟡 **闭环已通，缺曲库规模** | 已落地 `LearnerEngine.recommendTop3`、`findBestArrangement`（变调夹+免横按搜索）与曲库「一键代入已会和弦」；剩余缺口是内置曲库仅 18 首，需扩充至 200+ 首 |
| ④ 分段练习（试听→慢速→等你→原速） | 🟡 | ✅ **已落地** | `extractSections` 语义切分前奏/主歌/副歌，支持 4 级渐进模式、`OnlineScoreFollower` 等你模式与 `C++17 + Oboe` 960 PPQ 采样级伴奏 |
| ⑤ 检测弹奏，指出要改进的地方 | 🟡 | 🟡 **可信基线已通，待升级模型** | 已落地 10 秒延迟校准、`verifyTargetChord` 限定候选校验、单点诊断→1 分钟节拍器处方及「👎 这条不对」纠错；剩余缺口为端侧 CNN 多音小模型与 Wave 4 外放参考谱减 |
| ⑥ 第二天接着练 | ❌ | 🟡 **本地续练已通，缺系统级召回** | 已落地 `ResumePointer` 续练卡片、到期间隔复习（1/3/7/14 天）与提醒开关；尚未接入 Android `WorkManager` 真定时推送与微信订阅消息 |
| ⑦ 一周后生成成长报告 | 🟡 | ✅ **已落地** | 已落地 `WeeklyReport` 真实练习数据派生（时长/活跃天/连续打卡/最大进步/下周计划）与 1080×1440 周报海报生成分享（[`PosterAndHomeworkHelper.kt`](../android-app/app/src/main/java/com/guitatuna/app/core/PosterAndHomeworkHelper.kt)） |

**当前总判断**：最大的“无学习者数据层”和“音频品质电子味/协程抖动”两大历史短板已在工程基线层面补齐。**现阶段最制约大盘增长与口碑的结构性瓶颈收敛为：合法曲库供给规模、Wave D 真机矩阵长稳签收、端侧识别深模型上限，以及账号/支付/召回基础设施。**

---

### 1.2 按五个标杆逐一拆解

#### 1. GuitarTuna：调音体验、入门引导、工具到课程的转化

| 维度 | 头部 | 我们（当前基线） | 差距与结论 |
|---|---|---|---|
| 调音判定 | 稳定锁定、抗噪、自动切弦 | **已重构落地**：自发声屏蔽（1700ms/650ms）、自适应 3×底噪门限、起音 90ms 跳过、5 帧中值滤波、八度 3 帧确认、滞回切弦与 ≥0.5s 锁定；[`TunerRegressionSuiteTest`](../android-app/app/src/test/java/com/guitatuna/app/TunerRegressionSuiteTest.kt) 4 项全绿 | **已接近头部工程基准**（待真机复杂环境噪声验证） |
| 调弦预设 | 上百种，支持自定义，覆盖多种乐器 | 8 种（标准/Drop D/降半音/Open G/DADGAD/尤克 High-G & Low-G/贝斯），暂不支持自定义 | 中 |
| 和弦库 | 数千个按法，可在指板上点按反查和弦 | 32 个常用指法，尚不能在指板上点按反查 | 大 |
| 入门引导与转化 | 调完音就问水平和目标，接着推荐课程或歌曲 | **已落地**：调音完成事件 → 1 题可跳过水平问答 → 固定 3 张推荐卡（`recommend_impression` / `recommend_click`） | 小（待上线内测验证漏斗转化率） |
| 音准诊断（差异化优势） | 一般只有调音指针 | **已落地差异化训练**：实时音分滚动轨迹 + 延音稳定度 `%` + 调音台「推弦/延音训练（±5c）」微训练记录 `pitch:sustain_hold` | **保持领先方向**，可继续扩展推弦目标半音曲线 |

#### 2. Ultimate Guitar：曲库、搜索、谱面质量、用户内容生态

- **规模（仍是头号瓶颈）**：内置 18 首无争议公版曲目（含 5 首 L3 旗舰精修曲目），对面是百万量级正版商业曲库。UG 靠出版商授权与版税分成支撑。**“想弹流行新歌时首先想到这里”的问题，技术无法直接替代，必须靠合法版权路线解决。**
- **数据模型与适配能力（已补齐逻辑层）**：已通过 [`LearnerEngine.kt`](../android-app/app/src/main/java/com/guitatuna/app/learner/LearnerEngine.kt) 的 `AdaptiveArrangement` 在“变调夹 `0..7` 品 × 免横按简化”空间内搜索最适配用户已会和弦的编配版本（`findBestArrangement`），并在曲库卡与详情页展示自适应适配横幅；曲库数据层仍可随后续多版本正式编配扩展为一对多存储。
- **搜索（已明显改善）**：[`LibraryScreen.kt`](../android-app/app/src/main/java/com/guitatuna/app/ui/screens/LibraryScreen.kt) 已落地中文拼音/首字母搜索（如 `kn`、`sb`、`mlh`）、按和弦名搜索、以及「✨ 一键代入已会和弦」反向筛歌。仍缺全量模糊纠错与百万级分词索引。
- **谱面质量与分级（已建立体系）**：已建立 `L1 / L2 / L3` 三级质量标准，完成 **《送别》《卡农》《爱的罗曼史》《绿袖子》《日升之屋》** 5 首旗舰曲目 L3 逐音精修与 `tab_lead_parity_ok` 校验，并落地了 `Music Quality Rubric v2`（含跨和弦串音与共同音延续直测）。用户导入双行网谱功能已明确标注<strong>“仅限本机私有曲库，不提供公开分享或分发”</strong>的合规边界。

#### 3. Songsterr：交互六线谱、自动滚屏、音轨同步与音乐品质

这是本轮仓库跃迁最显著的一块——音频底座已从“Compose 协程 `delay(45ms)` 驱动的合成器原型”彻底重构为**独立 C++17 低延迟引擎 + 真采样混合音源 + 量化品控体系**：

| 维度 | 头部 | 我们（当前基线） | 差距与现状 |
|---|---|---|---|
| 音频 I/O 与调度精度 | 原生低延迟混合播放 | **已落地**：`C++17 engine_core` + **Google Oboe (`Apache-2.0`)** + 960 PPQ `GPL1` 二进制计划 + `SpscRingBuffer` 无锁指令队列，回调 **0 堆分配**、内部调度误差 `≤ 1 sample`、离线渲染 `101.7x–186.9x RT` | 架构对齐头部（待 Wave D 真机长稳压测签收） |
| 乐器音色与真采样 | 真实采样/多轨音源库 | **已落地 V1.2**：`guitar_v1.gbank`（`2.43 MiB / 109` 音区 CC0，`IMA-ADPCM`），涵盖尼龙弦 14 区、钢弦 72 区（3 力度 × 2 RR）、0 移调原声贝斯 11 区与原声架子鼓 12 区 + 零延迟木箱腔体 + 手机外放/耳机双母带 | 听感专家总分由 `65.71 → 89.75 / 100`（《送别》`94.45`，`Bleed=0`）；V1.3 仍需补尼龙双力度、提响度与扩立体声 |
| 自动滚屏与跟弹 | 与小节、速度精确绑定 | **已修复并上线**：歌词按 `BPM × speed` 比例平滑推进；`OnlineScoreFollower` 实现段落级「等你模式」步进与切换耗时记录 | 仍缺逐音符级动态跟随渲染（当前为小节/和弦切换点步进） |
| 记谱完整度与格式 | 全部常见技法 + `.gp` (GP7/8) | 渲染层支持击勾弦/滑音/推弦/揉弦/泛音与切音闷音（Chuck）；后台仅支持 GP3–GP5 与 MusicXML，**暂不支持 GP7/8 (`.gp`)** | 中（后续可集成 `alphaTab` `MPL-2.0`） |
| 量化音乐品控门禁 | 内部音频质检 | **已建成领先级 CI 门禁**：`Music Quality Rubric v2`（4 项硬门槛含 `4×` 过采样 `-1.0 dBTP` + 8 维度 100 分制 + 7 个 Canary 埋雷回归）与 [`.github/workflows/audio-engine-ci.yml`](../.github/workflows/audio-engine-ci.yml) 三道自动门禁 | **工程品控已具备专业水准** |

#### 4. Moises：音源分离、变速变调、节拍强拍与 AI 音频处理

本轮在 `studio-backend/` 完成了最关键的**开源许可证排雷与干净室替代**：

- **已完成的替代（100% 清除 GPL 与非商用许可隐患）**：
  - **去 Rubber Band（GPL）**：新建 [`studio-backend/audio_stretch.py`](../studio-backend/audio_stretch.py)（Clean-Room MIT），采用 Laroche & Dolson 相位锁定相位声码器 + 起音瞬态相位重置，支持 `0.4x–2.0x` 不变调变速与 `±12` 半音不变速变调，并预留 `SIGNALSMITH_CLI` 钩子以对接 `Signalsmith Stretch (MIT)`。
  - **去 madmom（CC BY-NC-SA）**：新建 [`studio-backend/beat_downbeat_tracker.py`](../studio-backend/beat_downbeat_tracker.py)（Clean-Room MIT），实现 SuperFlux 抗揉弦谱通量起音检测 + 梳状自相关 BPM 估计 + Ellis (2007) DP 节拍追踪 + `4/4` 与 `3/4` 强拍推断。
  - **已挂载接口与单测**：[`studio-backend/app.py`](../studio-backend/app.py) 已上线合规矩阵、变速变调、节拍强拍分析与 AI 律动接口，[`test_cleanroom_audio_dsp.py`](../studio-backend/tests/test_cleanroom_audio_dsp.py) 6 项全绿；同时 [`sample_pack_builder.py`](../studio-backend/sample_pack_builder.py) 在打包端强制拦截 `GPL / AGPL / CC BY-NC*`。
- **与 Moises 仍存在的代际差距**：
  - 分轨接口 [`stem_separator.py`](../studio-backend/stem_separator.py) 目前仍是 CPU 传统 HPSS（非 Demucs/RoFormer 深度模型），分离质量明显弱于 Moises；
  - 端侧 C++ Wave 4 的真歌 `Signalsmith Stretch (MIT)` 流式变速尚未合入 App，且云端 GPU 任务队列、对象存储、CDN 与单用户分钟成本核算尚未建设。

#### 5. Yousician：游戏化教学、实时反馈、课程订阅

| 维度 | 头部 | 我们（当前基线） | 差距与现状 |
|---|---|---|---|
| 实时识别 | 神经网络多音识别，强抗噪 | **已收窄可信范围**：[`ChordDetectorEngine.java`](../android-app/app/src/main/java/com/guitatuna/app/core/ChordDetectorEngine.java) 新增 `verifyTargetChord` 仅在目标谱面候选和弦内做 Chroma 校验与边际置信度门控；停止低置信瞎报“几弦闷音” | 从“不可信误报”转向“限定场景可控”；复杂分解/嘈杂环境仍需升级端侧 CNN（1–3MB） |
| 节奏与延迟校准 | 校准输入输出延迟 | **已落地**：`SongDetailScreen` 上线 10 秒外放/有线/蓝牙拍手拨弦延迟校准弹窗（`DeviceCalibration`），扣除 `roundTripLatencyMs` 后以 `±75ms` 判 `EARLY/PERFECT/LATE`；外放开麦自动静音伴奏吉他轨防串音 | 校准闭环已通；Wave 4 仍需在 Oboe 全双工下实现参考伴奏谱减替代系统语音 AEC |
| 课程与反馈闭环 | 技能树 + 数百练习 + 打卡经验 | **闭环已建**：`S0–S7` 完整闭环 + 单点诊断→1 分钟节拍器小练习 + `👎 这条不对` 反馈 + 7 天入门 + 技能图谱（`1/3/7/14` 天间隔复习） | 内容厚度仍只有 7 天入门，缺数百级分阶练习与自适应练耳页面 |
| 订阅与教师闭环 | 账号、支付、教师后台 | 仍无账号体系、支付与云端教师点评后台（保留离线作业码 `GT3:` 与本地周报海报） | 大（属商业化阶段重点） |

---

### 1.3 五个结构性不足（按当前最新优先级重排）

1. **合法内容供给规模严重不足（最高业务缺口）**：18 首公版曲远不足以支撑长期留存与丰富“按和弦推歌”，需通过「公版+原创扩充（至 200+ 首，其中旗舰曲持续滚动升级至 L3）+ 私有导谱工具（拍照/PDF 识谱）」补齐。
2. **端侧识别算法上限与外放抗串音**：当前仍是 Chroma 模板匹配 + 规则延迟校准，在噪杂环境、手指分解琶音与高音量外放合奏场景下，需按计划推进 **1–3MB 端侧 CNN 和弦校验模型** 与 **Wave 4 全双工参考谱减**。
3. **商业化与真实召回基础设施仍为零**：账号同步、内购/订阅权益、Android `WorkManager` 真定时练琴提醒、微信订阅消息、以及海外 Play 正式 HTTPS 遥测域名仍待建设。
4. **Wave D 真机矩阵与真琴测试集验收尚未签收**：离线回归（Android 24 项单测 + Python 6 项 `pytest` + C++ 离线渲染基准）已通过，但尚缺 **低/中/高端安卓真机 30 分钟长稳零 XRun 验收** 与 **GuitarSet 真实吉他录音离线基准评测**。
5. **真歌云端分轨与端侧不变调慢放尚未接入主流程**：Moises 赛道的云端 Demucs 异步服务与端侧 `Signalsmith Stretch (MIT)` 集成仍处于阶段 2/3 待开发状态。

### 1.4 建议的取舍（当前节点最务实的推进原则）

- **稳住既有成果，不重开并行底座战线**：C++17/Oboe 音频底座与 `S0–S7` 成长闭环均已成形，先通过 **Wave D 真机矩阵** 和 **Google Play 12 人 × 14 天内测** 拿到真实激活与留存数据。
- **内容与识别小步快跑**：优先把曲库从 18 首扩充到 **60–200 首**（延续 `L1/L2/L3` 标准与 `AdaptiveArrangement`），并用自有 `GuitarSet` 离线数据集把端侧 `verifyTargetChord` 实测准确率压到 `≥ 95%`。
- **继续坚持“先评分伴奏、后重分轨”**：云端 Demucs 与大模型教练按额度可控方式在阶段 2 逐步上线，避免过早背上重算力成本。
- **强化三大差异化长板**：**① 高音质混合真琴伴奏（89.75 分基线持续打磨）**、**② 推弦/揉弦/延音微训练**、**③ 琴行师生作业口令 + 周报海报裂变**。

---

## 第二部分：学习者数据模型（已落地 v1 本地实现）

### 2.1 设计原则与落地说明

- **离线优先（已落地）**：Android 端以零第三方依赖的纯 Kotlin 原子持久化（[`LearnerRepository.kt`](../android-app/app/src/main/java/com/guitatuna/app/learner/LearnerRepository.kt) + [`LearnerSerializer.kt`](../android-app/app/src/main/java/com/guitatuna/app/learner/LearnerSerializer.kt) 写入 `daishu_learner_state.json`）先行落地，保证离线可编译与 100% JVM 单测覆盖，后续接入云端同步可平滑扩展至 Room。
- **渐进绑定**：首次打开不强制注册，自动生成本地随机 `learner_id`（`ds_<uuid>`），后续再绑定 `account_id`。
- **隐私默认**：默认不上传任何音频，仅上报结构化脱敏事件；训练音频收集须独立明示授权且支持随时撤回删除。
- **高置信入账**：实测证据置信度 `< 0.55` 拒收；用户点按「我会了」按 `0.5x` 弱证据入账。

### 2.2 10 个核心实体（已定义于 [`LearnerModels.kt`](../android-app/app/src/main/java/com/guitatuna/app/learner/LearnerModels.kt)）

| 实体 | 核心字段 | 用途与当前状态 |
|---|---|---|
| **1. `LearnerProfile`**（用户档案） | `learnerId`、`instrument`、`selfLevel`（`UNSET`/`BEGINNER`/`FEW_CHORDS`/`STRUM_SING`/`ADVANCED`）、`goals`、`weeklyTargetMinutes`、`handedness`、`targetSongId`、`createdAtMs`、`accountId`、`reminderEnabled`、`reminderHour`、`onboardingAnswered` | ✅ **已落地**：驱动调音后冷启动问答与推荐起点 |
| **2. `SkillNode`**（技能图谱） | `skillId`、`displayName`、`category`（`CHORD`/`CHANGE`/`RHYTHM`/`TECH`/`PITCH`/`EAR`）、`prerequisites[]`、`difficulty` | ✅ **已落地**：内置 `SKILL_GRAPH`，统一 `chord:C`、`change:C>G`、`pitch:sustain_hold` 等命名 |
| **3. `SkillState`**（掌握度状态） | `skillId`、`mastery`（`0–1`）、`stage`（`UNSEEN`/`LEARNING`/`OK`/`MASTERED`）、`evidenceCount`、`distinctDays`、`lastPracticedAtMs`、`nextReviewAtMs`、`reviewStep`、`bestChangeMs`、`accuracy`、`timingStdMs` | ✅ **已落地**：支撑按和弦推歌、间隔复习提醒与周报统计 |
| **4. `Song` / `AdaptiveArrangement` / `SongSection`** | 曲库 `SongItem`（含 `qualityTier` `L1/L2/L3`）+ 动态搜索派生 `AdaptiveArrangement`（变调夹/免横按/缺少技能/适应原因）+ `SongSection`（`barStart..barEnd`、`hardestChange`） | ✅ **已落地逻辑层**：动态适配陌生和弦；后续持续扩充多版本持久化曲库 |
| **5. `PracticeSession`**（练习会话） | `sessionId`、`startedAtMs`、`durationSec`、`entry`（`tuner`/`recommend`/`continue`/`course`/`drill`/`import`）、`attempts[]` | ✅ **已落地**：记录上下文与来源入口（保留最近 60 条会话） |
| **6. `PracticeAttempt`**（分段尝试） | `arrangementId`、`sectionId`、`bpmRatio`、`mode`（`LISTEN`/`SLOW`/`WAIT`/`FULL`）、`chordAccuracy`、`changeLatencyMs`、`timingMeanMs`、`timingStdMs`、`completion`、`confidence`、`primaryIssue`、`issues[]`、`userDisputed` | ✅ **已落地**：沉淀单点诊断、1 分钟处方与误报纠错状态 |
| **7. `ResumePointer`**（续练指针） | `songId`、`songTitle`、`arrangementId`、`sectionId`、`sectionLabel`、`lastBpmRatio`、`nextSuggestedBpmRatio`、`lastMode`、`transposeSemitones`、`simplifyBarre`、`updatedAtMs` | ✅ **已落地**：驱动首页调音台「接着练」卡片自动建议提速 |
| **8. `DailyLog` / 连续天数** | `date`、`minutes`、`sessions`、`goalMet`（连续天数由 `computeStreakDays` 实时计算） | ✅ **已落地**：追踪每日目标与连续练琴天数 |
| **9. `DeviceCalibration`**（设备校准） | `inputLatencyMs`、`outputLatencyMs`、`audioRoute`（`speaker`/`wired`/`bluetooth`）、`micGainProfile`、`calibratedAtMs`、`isCalibrated`、`roundTripLatencyMs` | ✅ **已落地**：消除不同机型与蓝牙耳机延迟导致的节奏误判 |
| **10. `WeeklyReport`**（成长周报） | `periodLabel`、`totalMinutes`、`activeDays`、`streakDays`、`sessionsCount`、`newlyMasteredSkills[]`、`bestImprovementText`、`songsPracticed[]`、`songsCompleted[]`、`nextWeekPlan[]`、`narrativeSummary` | ✅ **已落地**：完全基于近 7 天真实记录派生并渲染分享海报 |

### 2.3 掌握度更新与推荐规则（已在 `LearnerEngine.kt` 实现并单测验证）

- **掌握度更新公式**：`mastery ← mastery + k · (result - mastery)`，其中 `k = 0.35 · clamp(confidence, 0.2, 1.0) · (isSelfReport ? 0.5 : 1.0)`；`confidence < 0.55` 且非自报直接忽略。
- **阶段阈值**：`LEARNING`（`≥ 0.20`）→ `OK`（`≥ 0.60`）→ `MASTERED`（`≥ 0.85` 且在 `≥ 3` 个不同日期练过）。
- **间隔复习**：`nextReviewAtMs` 按 `[1, 3, 7, 14]` 天递进（达标晋级、低于 `0.50` 重置回 1 天）。
- **推荐算法 v1（6 维度打分 + 固定 3 卡）**：联合评估可弹性（<i>i</i>+1）、目标匹配、难度接近度、解锁价值、热度与多样性，对每首歌先跑 `findBestArrangement` 寻找最优变调夹/免横按方案，再输出「现在就能弹 / 再学 1 个和弦就能弹 / 按你的偏好或热门」3 张卡片。

---

## 第三部分：最小成长路径（`S0–S7` 闭环落地现状）

### 3.1 闭环步骤与代码映射

| 阶段 | 界面交互与系统行为 | 写入数据与埋点事件 | 落地代码 |
|---|---|---|---|
| **S0 首次打开** | 直接进入调音台；开麦前先弹出隐私说明，再申请系统权限；初始化 `learner_id` | `LearnerProfile`；`mic_permission_result` | `TunerScreen.kt` |
| **S1 调音完成** | 6 弦琴锁定 ≥4 弦（4 弦琴全锁）触发完成卡片，附 1 题可跳过的水平选择并种子化基础和弦 | 更新 `selfLevel` 与初始 `SkillState`；`tuner_session_complete` | `TunerScreen.kt`、`LearnerEngine.kt` |
| **S2 推荐 3 首** | 展示「现在就能弹 / 再学 1 个和弦就能弹 / 偏好或热门」3 张卡片，点按带入适配参数进入练琴 | `recommend_impression`、`recommend_click` | `TunerScreen.kt`、`MainActivity.kt` |
| **S3 分段练习** | 呈现语义段落、难点换把提示、4 级渐进模式（试听→慢速 60%→等你模式→原速）与 10 秒延迟校准弹窗 | `DeviceCalibration`、`PracticeSession`；`calibration_complete`、`practice_start` | `SongDetailScreen.kt` |
| **S4 检测与反馈** | `verifyTargetChord` + `OnlineScoreFollower` 校验；结束本段仅展示 1 条最核心问题 + 60 秒节拍器小练习 + `👎 这条不对` | `PracticeAttempt`、`SkillState`；`practice_attempt_scored`、`drill_start` | `SongDetailScreen.kt`、`ChordDetectorEngine.java` |
| **S5 结束本次练习** | 展示今日练琴分钟数、连续天数与「开启明日练琴提醒」开关，自动更新 `ResumePointer` 建议下次速度 | `ResumePointer`、`DailyLog`；`practice_end`、`reminder_opt_in` | `SongDetailScreen.kt`、`LearnerRepository.kt` |
| **S6 第二天回来** | 调音台顶部展示续练卡片（例：“继续上次：《送别》主歌 · 75% → 85%”）与到期复习技能提示 | 新建 `PracticeSession`（`entry = continue`）；`resume_click` | `TunerScreen.kt` |
| **S7 第 7 天周报** | 「成长与课程」页顶部展示本周成长周报面板，支持一键绘制 1080×1440 周报海报保存与分享 | 派生 `WeeklyReport`；`weekly_report_view`、`weekly_report_share` | `CourseScreen.kt`、`PosterAndHomeworkHelper.kt` |

### 3.2 漏斗观测指标（内测期验证门槛）

- 麦克风授权率：`≥ 70%`；授权后 60 秒内锁定至少 1 根弦：`≥ 70%`
- 调音完成 → 点击推荐：`≥ 40%`；点击推荐 → 开始练习：`≥ 50%`；首次练习时长：`≥ 5 分钟`
- 次日留存（D1）：`≥ 25%`；7 日留存（D7）：`≥ 12%`（结合周回访率评估）；崩溃率 `< 0.5%`

### 3.3 最小闭环交付核验与收尾重点

- **已交付且通过测试**：学习者 10 实体数据层、9 项学习者引擎单测、24 项 Android 单元/回归测试、6 项后端干净室 `pytest`、2.43 MiB 109 区 `.gbank` V1.2 真采样库及 GitHub Actions 三道 CI 门禁。
- **内测上线前 3 项必补实操**：① 接入 `WorkManager` 真定时本地提醒与海外正式 HTTPS 上报域名；② 完成 Wave D 低/中/高端真机 30 分钟长稳与 `AudioTrack`/Oboe 实机延迟标定；③ 用 `GuitarSet` 真实录音跑通 `verifyTargetChord` 离线准确度基准。

---

## 第四部分：AI 原生方案（后来者的机会）

### 4.1 为什么这是后来者的机会

- **头部产品背负“大模型前架构”包袱**：Yousician 依赖人工编写固定课程线；Ultimate Guitar 本质是静态谱库；Moises 是单点工具不承担教学闭环。
- **AI + 专业合成底座重塑了上限**：**C++17 + Oboe + `.gbank`** 解决了“听感好不好、跟弹稳不稳”的声学底座；AI 则把真人老师的**听、诊断、开练习处方、按人改编曲谱、按风格生成律动**边际成本降到接近零。
- **真正壁垒**：不是调通用大模型 API，而是<strong>“低延迟、高置信地听懂你的吉他演奏” + “用户对齐练琴数据飞轮” + “高质量可版权控的音频与曲谱资产流水线”</strong>。

### 4.2 四条设计原则

1. **用在反馈闭环与内容适配上，不做噱头。**
2. **端云分工明确**：实时渲染（C++17/Oboe）、实时音高/和弦校验、在线乐谱跟随、规则诊断在端侧离线完成；重计算（Demucs 分轨、OCR 拍照识谱、大模型教练、曲目质检）放云端异步执行。
3. **可信度优先**：大模型只负责把结构化事实“讲得像好老师”，绝不绕过置信度门控凭空评价演奏。
4. **合规先行**：开源零传染性许可（去 GPL / 去 CC BY-NC*）、导谱仅限私有、隐私明示授权。

### 4.3 AI 机会地图（含当前落地进展）

#### 练习（实时陪练，核心）

| 能力 | 用户得到什么 | 技术做法 | 当前进展 | 优先级 |
|---|---|---|---|---|
| **知道谱子的识别与跟随** | 可靠「等你模式」与随演奏走的滚屏 | 限定候选 `verifyTargetChord` + `OnlineScoreFollower`（v0 已上）；下一步升级端侧 1–3MB CNN（CQT/log-mel + LiteRT / WASM）与 DTW/HMM 对齐 | ✅ **v0 已落地**（待升级 CNN） | **P0** |
| **从诊断到处方** | 每次只收 1 条最关键建议 + 1 分钟小练习 | `LearnerEngine.diagnoseAttempt` 规则引擎确定性生成处方与 60s 节拍器训练，后续接入大模型口语化组织 | ✅ **v1 规则引擎已落地** | **P0** |
| **音准 / 技巧微训练** | 推弦、揉弦、延音稳定度实时可视化训练 | 复用 `PitchDspEngine` 音分轨迹，调音台上线 `±5c` 延音微训练并计入 `pitch:sustain_hold`；可扩展目标推弦曲线 | ✅ **v1 延音训练已落地** | **P1** |
| **跟随式伴奏** | 伴奏适应人而不是人追节拍，卡住等待 | 基于 C++ `SampleClock` 动态调节 `EventScheduler` 速度因子，结合乐谱跟随进度平滑过渡 | 🟡 **调度底座已建** | **P1** |
| **录音回放 + AI 点评** | 听见错在哪一拍，7 天前后音色对比 | 本地内录时间轴标定偏差小节，基于结构化指标生成 D1 vs D7 对比点评 | 🟡 **48kHz 内录已备** | **P1** |

#### 学习（个性化课程）

| 能力 | 用户得到什么 | 技术做法 | 当前进展 | 优先级 |
|---|---|---|---|---|
| **知识追踪 + 间隔复习** | 每天知道最该练什么、什么快忘了 | 基于 `SKILL_GRAPH` + `SkillState`（1/3/7/14 天调度），样本积累后升级 BKT/IRT | ✅ **v1 规则版已落地** | **P0** |
| **目标倒推计划** | 选一首 4 周想学会的歌自动拆解每日 10–20 分钟 | 从 `required_skills` 扣减已掌握技能按前置依赖排期，大模型生成鼓励与说明 | ⏳ **待启动** | **P1** |
| **AI 对话教练** | 随时问指法/乐理/卡点，贴合个人近期弱项 | 自有吉他知识库 RAG + 注入近期 `SkillState` / `PracticeAttempt` 结构化摘要 + 安全护栏 | ⏳ **待启动** | **P1** |
| **自适应练耳** | 结合真吉他音色训练音程、和弦色彩听辨 | 由 Native/Kotlin 真吉他音源实时生成题目，难度随正确率自适应 | 🟡 **音源已就绪** | **P1** |
| **摄像头左手姿态** | 视觉辅助定位“哪根手指碰闷了弦” | 端侧手部关键点识别（MediaPipe Hands）+ 音频联合诊断 | ⏳ **P2 研究项** | **P2** |

#### 歌曲与音频供给（内容与 AI 编配）

| 能力 | 用户得到什么 | 技术做法 | 当前进展 | 优先级 |
|---|---|---|---|---|
| **难度自适应改编** | 会的和弦不多也能先弹上喜欢的歌 | `findBestArrangement` 联合搜索变调夹 `0..7` 品与免横按替代，自动减少生词和弦 | ✅ **v1 已落地** | **P0** |
| **AI 人性化扫弦律动编排** | 伴奏带微时差、强弱动态、切音与过门加花 | [`ai_groove_arranger.py`](../studio-backend/ai_groove_arranger.py) 支持 4 种风格模板 + 过门填充，对接端侧 `PlaybackPlanCompiler` | ✅ **后端引擎已落地** | **P1** |
| **用户自带谱结构化** | 把文本谱、截图、照片、PDF 变成可交互练琴谱 | 双行网谱自动对齐 ChordPro（已落地私有导谱）；阶段 2 扩至多模态拍照/PDF OCR 识谱（仅限私有曲库） | 🟡 **文本导谱已落地** | **P0** |
| **曲谱 L3 质检与音频品控** | 彻底告别错拍、串音、音量忽大忽小的烂谱 | `Music Quality Rubric v2` 8 维度自动打分（含 `Bleed=0`、`tab_lead_parity_ok`、`LUFS/-1dBTP`）+ GitHub CI 自动化门禁 | ✅ **门禁体系已落地** | **P1** |
| **AI 原曲分轨与不变调慢放** | 去原曲吉他轨合奏、任意调速/变调练真歌 | 云端 Demucs (`MIT`) 4 轨分轨 + 干净室 [`audio_stretch.py`](../studio-backend/audio_stretch.py) / `Signalsmith Stretch (MIT)` + [`beat_downbeat_tracker.py`](../studio-backend/beat_downbeat_tracker.py) 自动打轴 | 🟡 **干净室 DSP 已备** | **P1–P2** |
| **符号级原创练习曲生成** | 针对个人短板定制全新练习曲 | 大模型/规则生成 ChordPro + 六线谱事件经 C++ 真琴引擎发声，人工审核入库，不用端到端音频生成规避版权风险 | ⏳ **待启动** | **P2** |

### 4.4 壁垒：数据飞轮

1. **谱曲已知的音频对齐飞轮**：用户自愿明示授权且可随时撤回删除的练琴录音天然带有目标和弦与小节时间标注 → 微调吉他专用端侧识别模型 → 复杂扫弦与分解识别更准 → 反馈更可信、留存更高。
2. **三项结构化资产复利**：细粒度技能图谱与 L3 级多版本曲库、`109` 音区起持续扩充的 CC0 `.gbank` 商业音频资产、以及覆盖不同安卓机型与外放/蓝牙通路的真实延迟校准库。

### 4.5 AI 与四层解耦音频架构

```mermaid
flowchart LR
    subgraph AudioCore["Layer 1 端侧 C++17 + Oboe 实时音频核（零堆分配 / ≤1 sample 精度）"]
        GPL1["GPL1 960PPQ 计划槽位 + EventScheduler"] --> Voices["WaveguideStringVoice 6弦状态机 + 109区 CC0 .gbank"]
        Voices --> BodyIR["1024-pt Short Body IR + 分总线避让"]
        BodyIR --> MixBus["MixingBus（外放谐波激励 / 耳机声场 / 两级母带）"]
        MixBus --> Oboe["Google Oboe 低延迟输出"]
    end

    subgraph Recog["Layer 2 端侧实时识别与教学引擎"]
        Mic["麦克风 PCM + 10s 延迟校准"] --> Pitch["PitchDspEngine（MPM + 延音微训练）"]
        Mic --> ChordVal["verifyTargetChord（v1 校验 → v2 LiteRT CNN）"]
        Pitch --> Follow["OnlineScoreFollower（等你模式 / 跟随）"]
        ChordVal --> Follow
        Follow --> Diag["LearnerEngine（单点诊断 + 60s 处方）"]
    end

    subgraph Data["Layer 3 本地数据与热更新资产层"]
        LocalDB["本地持久化（LearnerProfile / SkillState / ResumePointer / DailyLog）"]
        GbankOTA["OTA 音色资产（.gbank + CRC32 自动兜底回退）"]
    end

    subgraph Cloud["Layer 4 云端智能、干净室 DSP 与品控门禁"]
        CleanDSP["Clean-Room DSP（audio_stretch / beat_downbeat_tracker / ai_groove_arranger）"]
        AsyncAI["云端异步服务（Demucs 分轨 / OCR 识谱 / RAG 大模型教练）"]
        QA["Music Quality Rubric v2 + CI 三道门禁"]
    end

    Diag --> LocalDB
    Diag -->|"仅传脱敏结构化指标"| AsyncAI
    AsyncAI -->|"周报润色 / 对话解答"| Recog
    GbankOTA --> Voices
    CleanDSP --> AudioCore
    QA -.->|"守护内核与资产发布"| AudioCore
```

- **端云职责边界**：实时发声、实时调音/和弦校验、乐谱跟随与单点诊断**全部在端侧零音频上传完成**；云端只承载异步重计算（Demucs 分轨、OCR 识谱、LLM 对话润色）与资产/曲库热更新。

### 4.6 对比头部差距的 AI 追赶矩阵与能力边界

对照第一部分的现状差距，应把 AI 清晰划分为<strong>“可直接弯道超车 / 追平”</strong>与<strong>“不可指望 AI 替代的硬约束”</strong>两类：

#### 1. 可通过 AI 追赶甚至局部反超头部的 5 个方向

| 对标差距 | 头部壁垒 | 我们的 AI 追赶打法 | 投入性价比 |
|---|---|---|---|
| **实时识别抗噪 & 不插耳机外放跟弹**（对标 Yousician） | 自研多音神经网络 + 强抗噪 | **端侧 `1–3 MB` 谱面约束 CNN** + **端侧轻量参考伴奏消除**（利用已知本机伴奏做参考谱减 / 轻量神经 AEC 如 DTLN-Lite），将外放伴奏从麦克风采集信号中剥离 | **极高** |
| **课程厚度与个性化教学**（对标 Yousician 数百节人工课） | 重人力教研团队录制固定阶梯课 | **知识追踪（`SkillGraph` + BKT）+ LLM 对话教练 + 符号级动态练习曲**：针对卡点（如 `C→F` 慢）实时生成 8 小节 ChordPro/六线谱送入 `C++17 + .gbank` 发声，零边际成本做到千人千面 | **极高** |
| **曲库规模冷启动 & 制谱产能**（对标 UG / Songsterr） | 百万级曲库与海量制谱生态 | ① **多模态拍照/截图/PDF 识谱（VLM + OMR）** 打造私有可跟弹曲库；<br>② **AI 辅助批量制谱 + 自动生成简化指法 + `Rubric v2` 自动质检**，将 L3 精修曲目产能提升 5–10 倍 | **高** |
| **小包体真琴听感与“活人律动”**（对标 Songsterr 大采样库） | 数百 MB 商用多轨采样库 | ① 升级 [`ai_groove_arranger.py`](../studio-backend/ai_groove_arranger.py)，用真实乐手数据学习微时差、扫弦速度梯度、力度呼吸与过门加花；<br>② 中长期引入 **DDSP-Lite（数百 KB）** 神经声学模型增强箱体共鸣与拨弦瞬态 | **高** |
| **真歌伴奏与原曲慢练**（对标 Moises） | 深度音源分离 + 自动拍子/和弦对齐 | **云端 Demucs / BS-RoFormer (`MIT`) 4 轨分轨** + 已有 [`beat_downbeat_tracker.py`](../studio-backend/beat_downbeat_tracker.py) + **Audio-to-Chords 自动扒和弦** + `Signalsmith Stretch (MIT)` 不变调慢放（叠加教学闭环） | **中高（阶段 2/3）** |

- **进阶差异化扩展**：阶段 2/3 可探索<strong>端侧 MediaPipe Hands 轻量视觉 + 音频联合诊断</strong>——当音频检出 2 弦闷音且视觉判定无名指关节塌陷时，直接给出“无名指指腹碰到了 2 弦”的跨模态具体指正。

#### 2. 不能指望 AI 直接解决的 3 类硬边界

1. **热门流行歌的公开商业曲库版权**：AI 识谱和扒谱再准，也不能将未获授权的流行歌对外公开分发；合规路线仍是「私有导谱工具 + 公版/原创扩充 + 营收后洽谈正版授权」。
2. **真机音频底层稳定性（Wave D）**：低端 Android 机型的 AAudio 兼容、蓝牙延迟抖动与 30 分钟 `0 xrun` 稳定性必须靠真机矩阵压测与 C++ 工程打磨。
3. **留存召回与商业化基建**：`WorkManager` 真定时提醒、账号云同步、内购/订阅体系与内测漏斗转化验证依赖产品工程闭环而非模型能力。

- **AI 投入 ROI 优先级顺序**：① 多模态私有识谱 + AI 辅助 L3 扩库（先解供给缺口） → ② 端侧 `1–3 MB` 谱面约束 CNN + 外放伴奏消除（打穿实时陪练核心壁垒） → ③ LLM 私人教练 + 动态练习曲生成（放大留存与付费） → ④ 云端 Demucs 真歌分轨与和弦对齐（拓展高客单价会员权益）。

### 4.7 端侧 CNN 识别小模型训练与数据集实施方案

- **端云算力分工原则**：**模型训练全部在云端/本地 GPU 离线完成，绝不在手机端训练**；手机端只执行 `1–3 MB` 轻量推理（`2–5 ms/帧`、纯离线零流量），仅在用户**独立明示授权**时异步回传脱敏练琴切片与标签用于云端下一轮迭代微调。

#### 1. 模型定位：谱面约束校验型小 CNN（非开放域万能扒谱）

练琴场景中系统已知此刻目标和弦（例如目标为 `C`，常见误弹集中于 `Am / G / F / 按闷 / 漏弹根音`）：
- **声学输入**：对麦克风 `16 kHz / 22.05 kHz` PCM 滑窗提取 **CQT（常数 Q 变换）频谱图**，天然对齐吉他 `82 Hz–1.2 kHz` 半音网格。
- **轻量化骨架**：深度可分离 2D-CNN + 1 层极小 GRU（参数量 `200K–600K`），多任务输出 `12 维 Pitch-Class (Chroma) + 起音 Onset + 弦/闷音干净度`。
- **可信度融合**：模型输出不独立脱离谱面瞎报，而是接入 `OnlineScoreFollower` 候选集比对，并严格沿用 `< 0.55` 不入账、`< 0.62` 不判定命中的置信度门控。

#### 2. 三层低成本数据集金字塔

| 数据层级 | 数据来源 | 建设方式与核心价值 |
|---|---|---|
| **L1 公开基准层（冷启动）** | **GuitarSet**（360 段真实木吉他六弦分轨与精确标注，`CC BY 4.0`）、IDMT-SMT-Guitar、EGDB | **零采购成本**。划出固定 Hold-out 测试集（永不参与训练），首先量化测定当前规则版 `verifyTargetChord` 基准，作为后续 CNN 迭代对比标尺。 |
| **L2 合成数据工厂（核心降本杠杠）** | 复用本仓库 **C++17 + `guitar_v1.gbank`**（`101.7x–186.9x` 离线高速渲染引擎） | **低成本批量造出数万条毫秒级真值样本**。程序化生成常见和弦、分解琶音、扫弦、故意漏弦/闷音/抢拍，并叠加**领域随机化**：真实房间 RIR 混响、手机麦克风频响仿真、家庭环境噪声、以及本机外放伴奏模拟串音。 |
| **L3 真实手机数据与飞轮（核心壁垒）** | ① 内部 3–5 台高中低端 Android 真机 + 多把真琴录制 `10–20 小时`真实练琴（含刻意误弹与外放）；② 上线后自愿授权回传的困难样本（重点标注「👎 这条不对」触发片段） | 弥合合成到真实麦克风的域偏移（Sim-to-Real Gap），让模型越练越准，形成竞争对手难以复制的对齐数据飞轮。 |

#### 3. 五步工程落地路线

1. **建基准（第 1 周）**：用 GuitarSet Hold-out 集跑通现有 `ChordDetectorEngine.verifyTargetChord` 离线评测，固定准确率/误报率基线。
2. **云端训练（2–3 周）**：使用 PyTorch 在单张消费级 GPU（如 RTX 4090 或云端 A10，单轮训练数小时）完成多任务训练与消融实验。
3. **量化导出（3–5 天）**：执行 INT8 / FP16 量化并验证掉点可控，导出为 **LiteRT（原 TFLite）** 或 **ONNX Runtime Mobile**（小程序可同源导出 WASM），模型包严格控制在 **`1–3 MB`** 以内。
4. **端侧无锁集成（1–2 周）**：运行在独立低优先级推理线程，每 `32–50 ms` 滑动推理 1 帧（单帧耗时 `2–5 ms`），**严禁阻塞 Oboe 实时音频回调线程**。
5. **灰度 AB 验收**：对比 CNN 版与规则版的「👎 这条不对」点踩率、「等你模式」卡顿率与端侧功耗发热，达标后全量切流。

---

## 第五部分：合并演进路线图

| 阶段 | 时间窗口 | 核心定位与交付内容 | 当前状态 |
|---|---|---|---|
| **阶段 1（基线已达成）** | **已完成**<br>（`v3.4.0-beta2`） | ① 学习者 10 实体数据层、`S0–S7` 成长闭环与 10 秒延迟校准；<br>② `verifyTargetChord` + `OnlineScoreFollower` 等你模式 + 单点 1 分钟处方；<br>③ 难度自适应改编 + 拼音搜歌 + 周报海报与品牌清扫；<br>④ `C++17 + Oboe + GPL1 + 109区 CC0 .gbank V1.2`（听感 `89.75/100`）；<br>⑤ 去 Rubber Band / 去 madmom 干净室 DSP + AI 律动编排 + GitHub Actions CI | ✅ **代码与自动化测试已全部落地** |
| **阶段 1.5（内测与放量准备）** | **未来 2–4 周** | ① **Wave D 真机矩阵验收**（低/中/高端 Android 30 分钟 `0 xrun` 长稳 + 外放/耳机听感定标）；<br>② 补齐 `WorkManager` 真定时提醒 + 正式备案 HTTPS 上报域名；<br>③ 曲库扩充至 **60–200 首**（L3 旗舰曲持续扩展）；<br>④ Google Play `12人 × 14天` 封闭测试 + 小程序同步提审，实测 `S0–S7` 漏斗数据 | 🔄 **当前聚焦推进中** |
| **阶段 2（AI 陪伴与真歌扩展）** | **2–4 个月** | ① 端侧 `1–3MB` CNN 多音/和弦模型（基于 GuitarSet + 合成数据训练，LiteRT/WASM 部署）；<br>② Wave 4 Oboe 全双工参考谱减（彻底解放不插耳机外放跟弹）；<br>③ 拍照/截图/PDF 多模态识谱导入（私有曲库）；<br>④ AI 对话教练（RAG + 个人练琴数据）与目标倒推 4 周计划；<br>⑤ 自适应练耳 + V1.3 尼龙双力度 & 推弦课程树 + 独立录音授权数据飞轮 | ⏳ **规划待启动** |
| **阶段 3（商业化与完整生态）** | **4 个月以后** | ① 云端 Demucs (`MIT`) 4 轨真歌分轨 + 端/云 `Signalsmith Stretch (MIT)` 不变调慢放（额度/按时长付费）；<br>② `alphaTab (MPL-2.0)` 接入支持 `.gp`（GP7/8）；<br>③ 用自有对齐练习数据微调吉他专用识别模型；<br>④ 琴行师生云端作业点评后台与会员订阅商业化闭环 | ⏳ **远期规划** |

---

## 第六部分：风险与待决策

### 6.1 核心风险与控制措施

1. **AI 反馈误报伤信任**：坚持**置信度门控（`< 0.55` 不入账、`< 0.62` 不判定命中）+ 模板化事实陈述 + 一键「👎 这条不对」纠错回收**。
2. **开源许可证与音色资产版权风险（已机制化防守）**：
   - 严禁引入 GPL（如 Rubber Band）、AGPL（如 JUCE）与非商用权重（如 madmom `CC BY-NC-SA`）；
   - 通过 [`sample_pack_builder.py`](../studio-backend/sample_pack_builder.py) 与 CI 自动审计 `MANIFEST.json`，仅放行 `CC0 / Public Domain / MIT / Apache-2.0 / Original-Owned`。
3. **曲谱版权边界**：用户导入的文本/图片/PDF 谱及本地音频**仅限个人私有曲库，严禁提供任何公开广场分享或打包分发**；AI 简化的版权作品编配不得对外公开发布。
4. **生成式 AI 与隐私合规**：国内上架大模型服务须选用已完成备案接口并做好服务评估；麦克风与摄像头需独立明示授权，默认本地保存不上传；配套未成年人保护设计。
5. **推理成本控制**：云端分轨与大模型服务上线前配置单用户额度、结果缓存及“规则/小模型优先、复杂请求再路由大模型”的降本机制。

### 6.2 待拍板决策

1. **内容扩充主路线**：阶段 1.5 扩充至 200 首以上曲库时，确定「公版编配 + 原创练习曲」与「国内/海外词曲授权谈判」的资源配比。
2. **Wave D 真机矩阵与内测启动时间**：确认首批参与 Google Play `12 人 × 14 天` 封闭测试与国内小程序提审的发版节点及正式 HTTPS 备案域名。
3. **端侧 CNN 训练与数据集投入**：确认在阶段 2 启动 GuitarSet + 合成数据微调 LiteRT/WASM 识别小模型的人力排期。
4. **数据飞轮与大模型供应商选型**：确定国内合规已备案大模型供应商，以及练琴录音匿名化自愿贡献的授权文案与激励方案。
