# DaishuTuner & Makam Tuner 双产品全球头部对标、独立红队审计与升级 Task Book

- 版本：v1.0
- 日期：2026-12-09
- 仓库：`rogerlzp/guitatuna`
- 基线：`main @ 0aecb6df2fd1c8ad393caf86ab3d1bf59ebc662f`
- 文档性质：产品战略 + 技术审计任务书 + 商业化交付计划
- 状态：已建立基线；任务按下文状态推进，不代表全部已实现

---

## 0. 执行摘要与裁决

两个应用应当作为**独立产品经营、独立定义用户价值、独立做内容与商业化**，但可以在经过边界审查后复用音频采集、DSP 基础设施、测试工具和发布工程能力。

- **DaishuTuner**：面向全球吉他学习者与演奏者，产品主线固定为 **Song → Skill → Performance**。竞争重点不是继续堆叠音色，而是让用户从“找到一首歌”到“学会并演奏出来”形成可信闭环。
- **Makam Tuner**：面向土耳其及中东传统音乐乐手，核心是专业乐器调音、微分音音准、Makam/Usul 文化与练习工具。不能把它做成换皮吉他调音器，也不能把理论网格误当成所有真实演奏者的唯一标准。

### 当前裁决

| 产品 | 当前判断 | 商业化判断 | 最重要的下一步 |
|---|---|---|---|
| DaishuTuner | 已有相当多的音频、曲谱、练习与演奏工程资产；但产品闭环、导谱可信度、真人设备证据和版本口径仍需收敛 | 可继续做工程师辅助的 Beta / 小规模付费验证；不应仅凭现有合成音频或少量真人样本宣称达到头部 | 首次成功、可信 Song-to-Skill、真实设备验证 |
| Makam Tuner | main 已包含独立 Android 工程、理论目录、微分音 DSP、安全保护、Usul、练习、计费与测试；较此前仅有公开信息的评估已发生变化 | 可推进封闭专业用户验证；琴弦安全、理论正确性和区域乐器适配须先有专家证据 | 专家校验理论与调弦数据、真乐器测试、安全边界 |

**关键纠偏**：本 Task Book 以 2026-12-09 的 main 为新审计基线。早期评审中提及的 `resolveChordMidiAndTabNotes()` / `buildRealMeasuresAndStems()` 在当前 main 的递归文件树中未找到，不能继续当作当前代码缺陷宣称。必须对当前真实调用链重新定位。旧结论只保留为历史风险线索。

---

## 1. 产品边界与战略

### 1.1 DaishuTuner：Song → Skill → Performance

核心用户旅程：

1. 发现或导入一首合法可用的曲谱；
2. 看懂调弦、调性、和弦、节拍、段落和难度；
3. 通过分段、慢速、Wait-to-Play、循环和伴奏练习掌握技能；
4. 通过可信识别反馈知道哪里弹对、哪里需要练；
5. 形成个人曲目、技能、练习与演奏成长档案。

产品北极星不是功能数，而是 **First Song Success**：新用户首次进入产品后，能否在合理时间内完成一次有成就感、可验证的演奏。

优先级：
- P0：首次成功、导谱真实性、练习识别可信度、真机稳定性；
- P1：自适应练习、个人成长档案、精品曲谱内容；
- P2：更多音色、复杂编曲、社交与创作者生态。

SafeTune 只能根据麦克风观测到的音高变化给出调音风险提示，不能测量琴弦真实张力或承诺物理防断弦。

### 1.2 Makam Tuner：Traditional Instrument Tuning & Makam Practice

产品价值链：
1. 选定真实乐器、弦组、调弦体系与 Ahenk；
2. 以正确的音名/唱名/微分音目标进行调音；
3. 学习 Makam 的音阶、音程、Karar、Güçlü、Çeşni、Seyir；
4. 使用 Usul 节奏、Drone、参考音与耳训练习；
5. 形成适合特定地区、乐派、老师或演奏者的音准偏好。

当前代码包含 `TURKISH_53_TET` 与 `ARABIC_24_TET`。它们应作为**参考体系**，而非对真实演奏的唯一真值。后续增加 Performance Intonation / Custom Reference 时，必须由可靠录音数据、乐派专家和用户校准共同支撑，不能凭空生成“标准偏差”。

### 1.3 共享与隔离边界

允许共享：
- 音频输入生命周期、权限与设备路由诊断；
- 纯 DSP 基础工具（经算法验证后）；
- 基准测试框架、性能采样、崩溃诊断；
- 发布流水线与隐私工程模板。

必须独立：
- 领域模型、乐器/调弦目录、音律与音准规则；
- 用户任务流程、专业术语、内容与课程；
- 产品定价、订阅权益、市场定位；
- 领域验收样本与专家审核。

不得为了“复用”把 Makam 的 53-TET / 24-TET 逻辑塞进吉他 12-TET 模型，也不得把吉他和弦/指板逻辑直接复用为 Makam 理论。

---

## 2. 全球头部对标

### 2.1 DaishuTuner 竞品矩阵

| 参照产品 | 值得对标的能力 | Daishu 应补齐的差距 |
|---|---|---|
| GuitarTuna | 调音器入口、海量调弦、和弦/歌曲内容、课程、游戏化与成熟商业化 | 从单点工具走向高频使用和内容转化；完善曲谱供给、入门引导、留存与付费价值 |
| Yousician | 实时反馈、Wait To Play、自适应速度、分段循环、课程路径 | 练习反馈必须可解释且可信；把识别置信度、错误类型、练习建议形成闭环 |
| Fender Tune | 专业调音、和弦图谱、音阶与节奏工具 | 专业工具的准确性、信息架构和稳定性；不能用功能数量替代完成度 |
| Moises | 分轨、伴奏、速度/音高调整和练习素材处理 | 将伴奏工具整合到具体练习任务，而非单纯堆播放器能力 |
| Peterson Strobo 系列 | 专业调音精度、稳定读数和专业用户信任 | 量化误差、延迟、稳定性和校准方式；公开测试条件与设备矩阵 |

### 2.2 Makam Tuner 竞品/专业参照

| 参照 | 值得对标的能力 | Makam 应补齐的差距 |
|---|---|---|
| Makam Ear | Makam 音阶、唱/奏耳训、日常练习 | 从调音器扩展为结构化耳训与理论学习 |
| Cloud Atelier Makam Tuner | Perde、Makam 过滤、Ahenk、koma 偏差 | 专业音准目标、调式上下文和乐器适配 |
| Cloud Atelier Makam Ear Trainer | interval、çeşni、dizi、seyir | 建立可循序渐进的听觉训练体系 |
| 专业老师/乐器工坊 | 真实演奏习惯、调弦惯例、乐器物理差异 | 建立专家共创与审核流程；不要把网络资料当最终标准 |

### 2.3 对标原则

- 竞品功能只用于建立差距清单，不直接复制功能表。
- 所有下载量、曲库量、用户数、价格和评分必须带采集日期、地区、平台与来源。
- 用户评论抽样必须保存查询条件、原始样本与抽样方法；未经复核的内部汇总不得写成市场事实。
- 每个“头部水平”声明必须对应可重复测试、公开条件和对照结果。

---

## 3. 当前代码基线审计

### 3.1 仓库事实（main @ `0aecb6d`）

当前仓库已经同时包含：
- Daishu Android 主工程、音频 C++/Oboe 核心、Kotlin 领域与 UI、曲库/曲谱数据、测试与音频基准工具；
- `makam-tuner-android` 独立 Android 工程；
- Makam 的 `MakamTheory.kt`、`MicrotonalPitchEngine.kt`、`MakamSafetyGuard.kt`、`MakamAudioIo.kt`、`MakamPracticeEngine.kt`、`MakamSongCatalog.kt` 等模块；
- Makam 计费、遥测、多个 UI 页面和 `MakamEngineAndBillingUnitTest.kt`；
- Makam 专项痛点台账、三方评审记录与 Play 发布材料。

### 3.2 Daishu 当前审计任务（重新定位）

当前 main 的曲谱/歌曲核心路径至少包括：
- `ScoreTheoryEngine.java`：ChordPro 解析、和弦转换、移调与文本谱转换；
- `SongBackingSequencer.kt`：基于 `SongItem` 构建伴奏事件；
- `OnlineScoreFollower.kt`、`ChordDetectorEngine.java`、`PitchDspEngine.java`：实时识别与跟弹；
- `studio-backend/score_importer.py`：后台导谱入口；
- 曲库源文件与 catalog 数据。

必须沿当前 main 的真实调用链重新核验：
- 导入失败是否被伪装成成功；
- 无法解析的和弦是否被静默简化；
- 缺失小节、空事件、异常时值是否被补成看似有效的默认内容；
- 来源、许可证、导入器版本、解析警告是否能追溯；
- 低置信识别是否会污染用户成长数据；
- 试听音频是否与展示谱面一致。

**禁止静默伪造原曲内容**。允许生成启发式伴奏，但必须明确标记为生成编配，不能冒充原始曲谱或原曲和弦。

### 3.3 Makam 当前审计任务

已定位的主要实现：
- `MakamTheory.kt`：音律、音阶、调弦预设、唱名/音名、Tekne 指引；
- `MicrotonalPitchEngine.kt`：NSDF 音高检测、目标匹配、锁定与平滑；
- `MakamSafetyGuard.kt`：过高张力、Bam 八度混淆、错弦轴/读数不变、极度松弦告警；
- `MakamTunerScreen.kt`：音频结果与安全评估调用；
- `MakamEngineAndBillingUnitTest.kt`：合成音频、微分音、乐器目标和安全规则测试。

**本轮发现的具体 P0 改进点**：`MakamSafetyGuard` 的历史样本仅按时间窗口保存，自动模式下音高引擎可能从一个弦组切换到另一个弦组。如果调用方没有显式清空历史，上一弦组的样本可能参与新弦组的 rapid-rise / wrong-peg 判断，造成跨弦组污染。应把弦组身份纳入安全历史隔离；切换目标时清空历史并重新积累证据。

另外需要验证：
- 53-TET 与 24-TET 的每个 Makam 音阶数据是否经专业人士逐项签字；
- MIDI/音分/Hz 转换、A4 校准、Karar transpose、cent offset 是否无重复或遗漏；
- 起音过滤是否会丢失短促但有效的拨弦；
- 安全阈值是否有乐器物理依据，不能宣称绝对防断弦；
- 不同采样率、低频 Oud、Bam 倍频、噪声与混响下的误锁率；
- 付费墙是否会影响调音安全核心功能。

---

## 4. P0/P1 实施任务清单

### P0-A：Makam 安全历史按弦组隔离

**目标**：阻止一个弦组的历史音高污染另一个弦组的安全判定。

实施：
1. 给 `MakamSafetyGuard.evaluate` 增加可选 `courseId`；
2. 当非空 `courseId` 与上次不同，先清空历史，再记录当前弦组；
3. `reset()` 同时清除当前弦组身份；
4. `MakamTunerScreen` 调用时传入 `matchedCourse.courseIndex`；
5. 增加回归测试：弦组 A 的过高/稳定历史不得触发弦组 B 的 rapid-rise / wrong-peg；同一弦组连续采样仍能触发原有规则；
6. 不改变已有阈值，不把安全告警解释为真实张力测量。

验收：
- 现有 Makam JVM 单测全部通过；
- 新增跨弦组污染回归测试通过；
- 自动模式切弦、手动锁弦、切换预设、停止/重启麦克风均无历史残留。

### P0-B：Daishu 曲谱导入可信性

1. 梳理 `score_importer.py`、`ScoreTheoryEngine` 与曲库构建调用链；
2. 对未知和弦、损坏小节、缺失节拍、非法音符返回结构化 warning/error；
3. 将原始输入、解析结果、修订结果分开保存；
4. 未知和弦不得静默映射到常见和弦；如需 fallback，只能进入显式 `NEEDS_REVIEW`；
5. 生成伴奏必须有 `arrangement_source=heuristic/generated` 标记；
6. 对无法确认的谱面停止自动发布与自动成长数据入账；
7. 增加恶意/异常文件测试（超大文件、深层 XML、空文件、损坏压缩包）。

验收：坏输入不会生成看似可信的错误谱；所有自动修复都有来源、原因和可撤销记录。

### P0-C：Makam 音准与理论可信性

1. 建立专家审核的 Makam/Perde 数据清单；
2. 每个目标音记录理论来源、体系、版本、Ahenk、参考频率与专家审核状态；
3. 把理论参考模式与真实演奏偏差分开；
4. 对真实演奏录音建立匿名、授权、按乐派/演奏者分组的 hold-out；
5. 输出音高误差分布、误锁率、拒绝判断率、延迟和设备分层结果。

验收：没有专家确认的数据不得标为“专业标准”；不以合成正弦测试代替真实乐器验证。

### P0-D：真机与安全验证

Daishu 与 Makam 分别建立设备矩阵，至少覆盖低/中/高端 Android、不同麦克风路由、蓝牙/有线耳机、扬声器回灌、后台/来电/音频焦点中断。记录 APK SHA、源码 SHA、设备型号、Android build、采样率、callback frames、CPU、温升、电量、崩溃与 xrun。

Makam 必须额外覆盖真实 Bağlama、Oud、Tanbur 等目标乐器；细钢弦安全告警须由专业琴师与乐器物理数据复核。

### P1-A：Daishu First Song Success

- 首次启动后快速完成调音；
- 给出 3 个与水平/目标相关的合法曲目；
- 解释歌曲需要的和弦与技能；
- 提供分段、慢速、循环、Wait-to-Play；
- 识别不确定时明确说“无法判断”，不把错误归咎用户；
- 练习结束形成真实记录并能续练。

### P1-B：Daishu Adaptive Practice 与 Growth Profile

只有可信识别结果可以更新 mastery。每条练习证据必须保存 source、confidence、recognizer_version、score_revision、timestamp 与设备/路由上下文。自报、模型推断、人工确认分级处理。

### P1-C：Makam 专业学习闭环

按专业教师审核后的顺序建设：
- interval / perde 听辨；
- Makam dizi 与上/下行；
- Çeşni、Karar、Güçlü；
- Seyir 与短句模仿；
- Usul 节奏识别；
- 录音回放与个人音准偏好。

### P1-D：商业化与信任

Daishu：
- 基础调音与核心安全/可用功能保持免费；
- 订阅卖学习路径、个性化练习、进阶内容和创作工具；
- 不在调音、录音和演奏关键流程插入打断式广告。

Makam：
- 基础调音、基础乐器预设和核心安全提醒保持免费；
- 专业音阶包、扩展乐器、耳训课程可作为 Pro；
- 恢复购买、权益状态、地区定价、续费条款必须可解释；
- 不得把“安全功能”作为付费墙施压手段。

---

## 5. 质量门禁与指标

### Daishu

| 维度 | 必须记录的指标 |
|---|---|
| 首次成功 | 首次调音完成率、首首曲目启动率、首次完整练习完成率、完成耗时 |
| 导谱 | parse success、结构错误率、未知和弦率、人工修订率、误发布率 |
| 识别 | note/chord precision/recall/F1、onset F1、false positive、uncertain 比例 |
| 音频 | callback p50/p95/p99、xrun、端到端延迟、CPU、内存、耗电、温升 |
| 留存 | D1/D7、每周有效练习天数、续练率、练习转化 |
| 商业 | 免费到付费转化、退款、续费、取消原因、地区 ARPPU |

### Makam

| 维度 | 必须记录的指标 |
|---|---|
| 音高 | cents MAE/P95、目标误锁率、稳定锁定时间、拒绝判断率 |
| 微分音 | 53-TET / 24-TET 目标误差、A4 校准误差、偏差显示一致性 |
| 乐器 | 每个乐器/弦组/弦型的成功率、倍频混淆率、错弦轴误报率 |
| 安全 | 告警触发延迟、误报/漏报、切弦后历史污染、用户理解度 |
| 可用性 | 无障碍任务成功率、离线可用率、音频中断恢复率 |
| 商业 | 核心免费功能可达性、恢复购买成功率、退款/取消率 |

不得预设尚未测量的指标为已达成。任何宣传指标必须附测试集、设备、版本和日期。

---

## 6. 90 天路线图

### 第 1–2 周：冻结事实与 P0 红队

- 固定 main SHA 与构建说明；
- 完成 Daishu 导谱真实调用链；
- 完成 Makam 安全历史隔离与单测；
- 由土耳其传统乐器教师/琴师审查音阶、弦组、调弦与安全阈值；
- 建立真机测试协议和数据授权模板。

### 第 3–4 周：首次成功与专业调音

- Daishu 完成 First Song Success 原型和埋点；
- Makam 完成核心调音流程可用性测试；
- 修复导谱未知和弦、空谱、异常时值的静默回退；
- 完成至少一轮 Bağlama/Oud 真乐器录音验证。

### 第 5–6 周：练习闭环

- Daishu 上线/灰度分段练习、慢速、Wait-to-Play、循环；
- Makam 完成专家确认的核心 Makam 数据包；
- 两个产品分别输出识别与音准质量报告。

### 第 7–8 周：成长与耳训

- Daishu 可信练习记录、续练位置、技能档案；
- Makam interval、perde、dizi 与 Usul 耳训 MVP；
- 加入错误反馈与不确定状态的用户测试。

### 第 9–10 周：商业化验证

- Daishu Premium 价值与价格实验；
- Makam Pro 权益与地区价格验证；
- 审查隐私政策、录音授权、数据删除、订阅恢复与退款流程。

### 第 11–12 周：发布门禁

- 完成设备矩阵与崩溃/性能门禁；
- 由真实用户与专业教师完成验收；
- 统一版本、Release Notes、商店素材、隐私/许可证与功能状态；
- 决定扩大灰度、继续 Beta 或阻止发布。

---

## 7. 发布阻断项（Release Blockers）

任一项成立即不得宣称“头部专业级”或扩大付费推广：
1. 导入错误被静默转换成有效曲谱；
2. 未知和弦/音符被无来源地替换；
3. 识别不确定结果污染用户技能成长数据；
4. Makam 理论/弦组/调弦目标未由专家确认却标注为权威标准；
5. 安全告警被宣传成绝对防断弦；
6. 真机音频中断、后台切换或音频路由存在不可恢复问题；
7. 录音采集、遥测、订阅权益或隐私声明与实际行为不一致；
8. 版本号、APK、源码 SHA、测试报告无法对应。

---

## 8. 交付物与状态追踪

| ID | 交付物 | 优先级 | 状态 |
|---|---|---:|---|
| DOC-01 | 本双产品全球对标与升级 Task Book | P0 | 本次建立 |
| MAK-01 | 安全历史按弦组隔离 + 回归测试 | P0 | 代码完成；Android Gate 已通过（run 48294365296） |
| DAI-01 | 当前 main 曲谱导入调用链与静默回退审计 | P0 | 后端与 Android 端首轮修复已实施；Python Gate 23 passed；Android 最新回归待确认 |
| MAK-02 | Makam 理论数据专家审计表 | P0 | 待实施 |
| QA-01 | 两产品真机音频测试矩阵 | P0 | 待实施 |
| DAI-02 | First Song Success 原型与指标 | P1 | 待实施 |
| MAK-03 | Performance Intonation 需求与数据规范 | P1 | profile/校准采样器已实现并通过先前 Android Gate；UI采集、持久化、专家实测待做 |
| DAI-03 | 可信成长档案与练习闭环 | P1 | 待实施 |
| MAK-04 | Makam Ear Training MVP | P1 | 待实施 |
| REL-01 | 全球发布、隐私、版权、订阅门禁 | P0 | 待实施 |

每次状态变更必须附 commit、测试命令、测试结果与证据链接。未执行的项目保持“待实施”，不得用文档完成替代代码完成。

---

## 9. 参考产品与资料

- GuitarTuna：<https://www.guitartuna.com/>
- Yousician：<https://yousician.com/>
- Fender Tune：<https://www.fender.com/online-guitar-tuner>
- Moises：<https://moises.ai/>
- Peterson：<https://www.petersontuners.com/>
- Makam Ear：<https://makamear.com/>
- Cloud Atelier：<https://cloudatelier.net/>
- Makam Tuner Android 源码：<https://github.com/rogerlzp/guitatuna/tree/main/makam-tuner-android>
- DaishuTuner 产品战略：<https://github.com/rogerlzp/guitatuna/blob/main/docs/DaishuTuner-2.0-Personal-Guitar-Performance-Platform-Product-Strategy.md>
- DaishuTuner V2 实施任务书：<https://github.com/rogerlzp/guitatuna/blob/main/docs/DaishuTuner-V2.0-Implementation-Task-Book.md>

> 竞品网页和公开商店数据会变化；正式决策前应记录抓取日期、地区、平台与版本。Makam 音律理论必须由专业资料和实践者审核，不能仅凭竞品 UI 或单一理论网格定案。


---

## 10. 2026-12-09 本轮实施记录（追加）

### 10.1 已提交的代码改动

| Commit | 改动 | 说明 |
|---|---|---|
| `fb8e181` | 新建本 Task Book | 固化双产品对标、差距、红队任务和 90 天路线 |
| `0716ec9` | MakamSafetyGuard 按 courseId 隔离历史 | 自动切换弦组时清空上一弦组历史；reset 同时清除身份 |
| `94973dc` | MakamTunerScreen 传入当前 courseIndex | 让运行时安全判断使用真实匹配弦组身份 |
| `d6a0016` | 新增跨弦组历史污染回归测试 | 验证同一弦组可触发 stuck-peg，而切换弦组首样本不继承旧历史 |
| `94536cd` | CI 增加 Makam Android 工程路径与构建/单测步骤 | 以前工作流未监听 `makam-tuner-android/**`，Makam 改动不会触发 CI |
| `2b59200` | 修正 CI Android SDK action 与 Python 测试依赖 | 升级 setup-android 至 v4；增加 python-multipart |

### 10.2 CI 实测结果与阻断

对 `94536cd` 触发的 GitHub Actions run `48281562804` 进行了日志核验，结果为 **FAIL**，且失败发生在 Makam Gradle 测试步骤之前：

1. Python Gate：测试收集失败，缺少 `python-multipart`。已在 `2b59200` 中加入依赖，尚待后续 CI run 确认。
2. Android Gate：`android-actions/setup-android@v3` 尝试安装已被 Google 移除的 `tools` SDK package，导致 SDK 初始化失败。已升级到 v4，尚待后续 CI run 确认。
3. C++ Gate：构建成功，但 `GuitarEngineOfflineSuite` 在 CTest 中发生 Segmentation Fault。该问题不由本次 Makam 改动引入，但属于现有 main 的独立 P0 发布阻断，必须单独定位与修复。

**重要状态**：本轮新增 Makam JVM 回归测试尚未得到 CI 通过证据。不能宣称 Makam Android build 或 testDebugUnitTest 已通过。待新的 CI run 完成后，必须确认实际执行到 `Build Makam Debug APK & run Kotlin unit tests`，并取得通过结果。

### 10.3 下一步执行顺序

- **P0-1**：确认 `2b59200` 后续 Actions run 是否触发；若未触发，检查 workflow 事件与分支配置。
- **P0-2**：先使 Python Gate、Android SDK 初始化恢复，再确认 Daishu 与 Makam 两个 Gradle 工程均实际构建并运行单测。
- **P0-3**：独立复现并定位 C++ `GuitarEngineOfflineSuite` Segmentation Fault；禁止以跳过 CTest 或关闭断言作为修复。
- **P0-4**：Makam 跨弦组历史隔离测试通过后，再开展真实 Bağlama/Oud 录音验证；本次代码修复不等于琴弦安全模型已通过物理验证。


---

## 11. 2026-12-09 第二轮专项实施记录

### 11.1 DaishuTuner：曲谱可信性专项已进入代码

本轮针对当前 \`studio-backend/score_importer.py\` 的真实实现，修复以下静默伪造问题：

- 纯歌词/无和弦输入不再自动补 \`C-G-Am-Fmaj7\`；
- ChordPro/双行和弦文本导入不再凭空生成固定六线谱小节；
- 无法识别的 inline token 不再进入已识别和弦集合，而是写入 warning；
- MusicXML 缺少和弦时不再补出 Key / G / Am 等虚构和弦；
- MusicXML 小节没有可映射音符时不再生成虚构的第三弦空弦音；
- 超出当前 6 弦、15 品映射范围的音符不再伪装成合法指法；
- 缺少拍号不再默认猜成 4/4；
- 增加文件大小上限、严格 UTF-8 解码、DTD/ENTITY 拒绝与根节点校验；
- API 对不可可靠解析的文本/MusicXML 返回 422，而不是服务器内部错误。

导入结果现在区分：
- \`arrangement_source=none\`：没有来源六线谱，不得显示为原谱；
- \`arrangement_source=source_musicxml_notes\`：六线谱音符来自 MusicXML 原始音符并经当前映射；
- \`parse_status=NEEDS_REVIEW\`：无法从来源可靠建立必要结构；
- \`parse_status=PARSED_UNVERIFIED\`：解析成功但仍是用户导入、未经人工校验。

新增 \`studio-backend/tests/test_score_importer_truthfulness.py\`，覆盖无和弦、无六线谱、非法和弦、超大文本、无源和弦 MusicXML、不可映射音符、缺失拍号与 DTD 拒绝。

**已知限制**：MusicXML 的节奏时值转换仍需更深入审计（当前代码按简化 beat cursor 生成事件），多声部/多 part、复杂连音、附点、休止符、跨小节延音、调号/临时记号、和弦 kind 的完整语义仍不能宣称无损。超过 16 小节当前仍截断并返回 warning，后续应支持完整导入或明确分页/截断策略。

### 11.2 Makam：理论网格与演奏者音准参考开始分层

新增：
- \`MakamIntonationMode\`：\`THEORY_GRID\`、\`PERFORMER_CALIBRATED\`、\`CUSTOM\`；
- \`MakamIntonationProfile\`：包含 profile ID、来源说明、按 Makam/degree 的 cent 偏移和专家审核状态；
- \`MakamScale.targetDegreesHz(..., intonationProfile)\`：把来源明确的演奏者/自定义偏移应用到实际 Hz 目标；
- \`MicrotonalTarget.referenceMode/referenceAdjustmentCents\`：保留目标音准的参考模式与偏移证据；
- MakamScalesScreen 明确展示当前使用理论参考网格，并提示真实演奏音准因演奏者与传统而异、当前版本没有随包提供专家审核的演奏者数据集；
- 音阶音符试听与识别目标使用同一套 profile 偏移，避免 UI 显示和播放目标不一致。

新增 JVM 测试：
- 演奏者校准 +12.5 cents 后，实际目标 Hz 发生精确偏移；
- 未经专家审核的 profile 必须显示 unverified；
- 超过 ±100 cents 或非有限值的校准数据被拒绝。

**重要边界**：当前只是把可审计的 profile 数据模型和目标频率应用路径接入；没有声称已经完成土耳其/阿拉伯乐派的专业实测数据集，也没有声称已有专家签字。下一阶段必须采集有授权的真实演奏录音，按乐器、地区/乐派、演奏者、Makam、上/下行、乐句上下文分层，并以独立 hold-out 评估。

### 11.3 当前 CI 状态

本轮代码提交触发 Actions run：\`48293467193\`（head \`05dc34a\`）。

在记录本节时：
- Python Gate：运行中；
- Android Gate：正在安装 NDK/CMake，尚未完成两个 Gradle 工程测试；
- C++ Gate：仍失败于 \`GuitarEngineOfflineSuite\` 的 CTest 阶段。

因此，本轮新增 Python 与 Kotlin 测试尚不能标记为通过。待该 run 结束后必须逐项读取日志，确认新增测试确实被执行。C++ Segmentation Fault 继续作为独立发布阻断项，不能通过跳过测试处理。


### 11.4 第二轮补充：演奏者校准采样器与验证证据

新增 \`MakamPerformanceCalibration.kt\`：
- 只累计音分偏差，不保存原始音频；
- 创建校准会话时必须提供来源 ID、来源描述、乐器、传统/地区上下文与明确授权；
- 每个 Makam degree 至少 5 个样本才允许生成 profile；
- 使用中位数抵抗偶发拨弦/识别异常；
- 校准 profile 默认 \`expertValidated=false\`，不得被标注为专家标准；
- 偏移必须是有限数值且处于 ±100 cents 范围。

新增测试覆盖中位数鲁棒性、样本不足、缺失来源与未授权录音。

### 11.5 最新验证更新（Actions run 48294365296）

- **Python Gate：PASS，21 passed in 3.87s。** 已确认新增的 7 项 \`test_score_importer_truthfulness.py\` 全部实际执行并通过。
- **Android Gate：仍在执行 Daishu Debug APK + Kotlin 单测；Makam Gradle 步骤尚未开始。** 当前不能声明 Makam Kotlin 测试通过。
- **C++ Gate：FAIL，仍为 \`GuitarEngineOfflineSuite\` Segmentation Fault。** 构建成功，崩溃发生在 CTest 运行阶段；这是现存独立阻断项。

本轮专项交付状态：
- Daishu 文本/MusicXML 导入防伪逻辑与 Python 回归测试：代码完成，Python CI 通过；
- Makam 理论/演奏者 profile 模型、偏移应用、校准采样器与 Kotlin 回归测试：代码已提交，等待 Android Gate 实测；
- Makam 专业真实演奏数据集、专家审核和实体乐器测试：仍待真实采集，不得宣称完成。


### 11.6 Daishu Android 端和弦真实性修复

对 \`ScoreTheoryEngine.java\` 进一步审计后发现，移动端原有 \`SIMPLIFY_MAP\` 会把：
- \`F\` 替换成 \`Fmaj7\`；
- \`C#m\` 替换成 \`Amaj7\`；
- \`Gm\` 替换成 \`Em7\`；
- 其他若干和弦也被替换成不同和声。

这不是等价的指法简化，而是改变原曲和声。本轮已：
- 移除和弦符号替换表；简化开关不再改变和弦身份；
- 和弦符号必须通过严格 token 校验，未知 bracket token 保留为原始文本，不进入和弦集合；
- 移动端纯歌词导入不再补 \`C/G/Am/Fmaj7\`；
- 不再从第一个和弦推断调性；
- 未提供 BPM 时不在 ChordPro 中伪装成来源 tempo；
- 新增 \`DspAndTheoryUnitTest.testScoreImportNeverSubstitutesHarmonyOrInventsDefaultChords\`。

将来真正的“简化和弦”必须通过独立的 voicing/fingering 结果实现，并保留原始 chord symbol 与替代指法之间的映射、可解释原因和用户确认；不能直接篡改和弦语义。

### 11.7 最新 Python Gate（Actions run 48295647765）

- **22 passed in 3.57s**；
- 8 项 \`test_score_importer_truthfulness.py\` 全部通过；
- 新增 MusicXML unsupported harmony kind 测试通过，证明不支持的和弦类型不会被降级伪装成大三和弦；
- 验证文本导入的缺省拍号/速度会留下来源警告，不能被误认为原始谱面元数据。

Android Gate 当前仍在运行；需待 Daishu 和 Makam 两个 Gradle 工程均完成后，再记录最终结果。


### 11.8 Android 简化练习与来源曲谱语义隔离

第一次 Android 回归运行 \`48295647765\` 发现 1 项既有练习规划测试失败：\`LearnerEngine.findBestArrangement\` 曾依赖 \`ScoreTheoryEngine.transformChord(..., simplify=true)\` 的隐式和弦替换。移除错误替换后，练习规划没有切换到独立的教学改编器。

已在 \`1e3e3b1\` 修复：
- \`ScoreTheoryEngine.transformChord\` 只负责移调/级数转换，不再承担和弦替代；
- \`LearnerEngine.findBestArrangement\` 先执行纯移调，再显式调用 \`AdaptiveArrangementEngine.simplifyChordForLevel\` 生成练习级替代和弦；
- 原始曲谱和弦仍保留在 \`SongItem\`；练习计划通过 \`simplifyBarre\`、\`adaptationReason\` 和改编来源表达其为学习改编，不回写原谱。

这样把“原曲和弦”和“学习时采用的替代按法”分成两个层次。简化改编仍不是原曲原和弦，后续 UI 必须持续显示改编提示，不能把替代和弦写回曲谱源数据。

### 11.9 2026-12-09 最新验证

Actions run \`48296923794\`：
- Python Gate：**23 passed in 4.16s**；
- Android Gate：**PASS**。Daishu \`assembleDebug + testDebugUnitTest\` 成功（59 tests completed，0 failed）；Makam \`assembleDebug + testDebugUnitTest\` 成功；
- C++ Gate：仍在 CTest 的 \`GuitarEngineOfflineSuite\` 处 Segmentation Fault，独立阻断整个 workflow。

本轮 Daishu Android 修复已获得构建和单测通过证据；Makam 的理论/演奏者 profile、来源授权校验与校准采样器也已通过 Android 构建和 JVM 单测。C++ Segmentation Fault 不属于本轮两个专项的改动，但在修复前整个 CI workflow 仍不能标为全绿。


---

## 11. 2026-12-09 第二轮专项实施记录

本节记录 Daishu 曲谱可信性与 Makam 专业音准验证的代码改动。状态以 GitHub Actions 和真实乐器验证为准；提交代码不等于质量门禁通过。

### 11.1 Daishu：移除保存时伪造六线谱/和弦

发现的当前 main 风险：
- `studio-backend/app.py::save_or_update_song` 在 `tab_measures` 为空时自动生成固定指法；
- 当用户未提供任何和弦时，使用默认 `C / G / Am / Fmaj7`；
- 这会将歌词/和弦图伪装成可演奏六线谱。

已实施：
- 删除自动生成固定指法与默认 C-G-Am-Fmaj7 的回退；
- 没有六线谱的内容可以保存为私人草稿，但不能以 `public + VERIFIED` 发布为完整可演奏曲谱；
- 无六线谱草稿不再调用伴奏编曲器，保存空 stems 和 `arrangement_source=none`；
- 记录 `arrangement_status=NO_SOURCE_TAB` 或 `SOURCE_TAB_PRESENT`。

### 11.2 Daishu：无来源和弦不得自动补 C 调伴奏

修改：
- `data/scripts/build_seed_catalog.py`：没有本小节和弦时，只允许沿用此前真实出现过的来源和弦，不再从空值补 C；
- `studio-backend/ai_groove_arranger.py`：没有来源和弦的小节跳过和弦伴奏、贝斯和鼓组生成；在和弦边界止音阶段也不再把空和弦当作 C。

验收目标：纯旋律/六线谱可以保留 Lead；没有和弦来源时不得出现 C 调 Guitar/Bass/Drums 伴奏。

### 11.3 Daishu：MusicXML 失败关闭

当前 MusicXML 导入器仍未完整处理多声部、`backup/forward`、休止符时值、连音/复杂节奏和同时发声的和弦音。此前虽然加了 review warning，但仍把简化事件放进 `tab_measures`，下游可能误把它当成可播放来源谱。

已实施：
- 当解析存在节奏简化风险时，保留 ChordPro/警告供人工预览，但不向下游输出可播放 `tab_measures`；
- 显式拒绝尚未实现的 `score-timewise`，不再声称支持；
- MXL 在读取前检查 XML 解压后大小与异常压缩比；
- 返回 parser ID/version、source format、SHA-256，便于追踪原始输入与解析器版本。

当前限制：MusicXML 仍属于“可提取信息、待人工重建/确认”的导入路径；在完整节奏/声部解析器完成前，不应宣传为无损 MusicXML 转六线谱。

### 11.4 Makam：专业音准评估引擎

新增 `MakamPitchValidation.kt`：
- 输入带标注的参考频率、检测频率、音级、乐器、传统/地区、参考模式与 clarity；
- 输出 mean bias、MAE、median absolute error、P95 absolute error、容差内比例、有效/拒绝样本数；
- 低 clarity、非法频率和无效样本被排除并计数；
- 单份报告强制同一乐器、同一传统/地区、同一参考模式，禁止把不同群体或理论网格/演奏者参考混成一个平均值。

### 11.5 Makam：完整音级覆盖门禁

新增 `MakamPerformanceCalibration.buildCompleteProfile`：
- 要求调用方提供明确的 scale-degree manifest；
- 实际观测的 Makam 集合必须与 manifest 完全一致；
- 每个预期 degree 都必须有足够样本；
- 不接受缺失音级或意外额外音级；
- 输出的 performer profile 仍保持 `expertValidated=false`，必须有可追溯专家审核引用才能升级为专家确认。

同时增加测试，验证 Performer-Calibrated profile 可以改变目标音高，但不会覆盖/污染原 Theory Grid。

### 11.6 本轮新增测试覆盖

- Daishu：无来源和弦的小节不得生成 C 调伴奏；
- Daishu：MusicXML timewise 明确拒绝；
- Daishu：MXL 高膨胀率压缩包拒绝；
- Daishu：MusicXML 简化节奏不再输出可播放 tab，并记录 SHA-256；
- Makam：验证 bias / MAE / median / P95 / tolerance rate；
- Makam：混合乐器、混合参考模式的报告拒绝；
- Makam：不完整音级集合不能构建完整 performer profile；
- Makam：演奏者参考偏移与理论网格分离。

### 11.7 尚未完成的专业验证

以下项目不得标记为 PASS：
1. Daishu MusicXML 完整节奏、声部、休止符、连音、和弦同时发声的无损解析；
2. Daishu Android/Kotlin 端是否对 `NEEDS_REVIEW` 和 `NO_SOURCE_TAB` 做了所有播放/发布入口阻断；
3. Daishu 真实歌曲/真实 Guitar Pro/MusicXML gold set 的精确率、召回率和人工修订率；
4. Makam Bağlama、Turkish Oud、Arabic Oud 的真实乐器录音 hold-out；
5. Makam 各音级、各乐派/地区、不同乐器/弦组的专家标签；
6. Makam 53-TET / 24-TET 理论目标的专业资料逐项复核；
7. Makam 在低音 Bam、倍频、起音、混响、噪声和不同手机麦克风下的误锁/拒判率；
8. 专业教师/琴师签署的数据审核记录与授权/同意证明。

真实乐器验证建议每个 cohort 独立报告：instrument × tradition/region × tuning preset × scale × reference mode。训练/校准集与 hold-out 测试集按 recording session 或 performer 分割，不能把同一段录音切片随机分到训练和测试两边。



### 11.8 本轮代码提交与自动化证据

本轮代码均已进入 `main`，当前基线：`e4dbcf100160e5bb833f51bc14af9362153a09b8`。

| Commit | 交付 |
|---|---|
| `f0f0c94` | 保存接口删除固定指法与默认和弦回退；无谱草稿不再生成 stems |
| `d139389` | 曲库 stems 派生不再把无和弦小节默认成 C |
| `8fa1b96` / `5a5b881` | 编曲器无来源和弦小节跳过伴奏/贝斯/鼓组及 C 默认边界 |
| `c2dfa1f` / `64c9315` | MusicXML 复杂节奏失败关闭、timewise 拒绝、MXL 解压限制、源 SHA-256 |
| `a2f7eeb` | Daishu 导谱与伴奏回归测试 |
| `dba8e33` / `e1b9c84` | Makam 专业音准评估指标；增加按 scale degree 分组与 session 覆盖统计 |
| `2ff1cca` | 完整音级 manifest 门禁 |
| `db2843a` / `0620478` / `363414a` / `e4dbcf1` | Makam 评估、校准、参考模式隔离和完整 profile 测试 |
| `eac2f94` | 导谱 review_required 状态传递到 provenance |
| `55610f3` | Makam Scales UI 支持注入显式 IntonationProfile，并显示参考来源 |
| `8d5fd71` | 增加 API 不得伪造六线谱/和弦的静态回归断言 |

自动化证据：
- GitHub Actions run [48300389282](https://github.com/rogerlzp/guitatuna/actions/runs/48300389282) 的 Python Gate：**26 passed**（包含本轮导谱、MXL 防膨胀、timewise 拒绝、无和弦不造伴奏和 API 静态断言）。
- GitHub Actions run [48300061873](https://github.com/rogerlzp/guitatuna/actions/runs/48300061873) 的 C++ Gate：仍因既有 `GuitarEngineOfflineSuite` Segmentation Fault 失败；与本轮 Python 导谱修改无关，必须单独修复。
- 同一 run 的 Android job 已完成 SDK/NDK 初始化，Gradle Daishu build/test 仍在运行；Makam build/test 尚未开始。不能据此宣称 Kotlin tests 通过。
- 最新提交 `e4dbcf1` 后的 Android build/test 仍待 GitHub Actions 完成确认。

### 11.9 发布状态裁决

- Daishu：**导谱可信性专项第一批 P0 已实施；Python Gate 通过；Android/Kotlin 端对所有播放入口的阻断仍需专项核验。**
- Makam：**专业音准评估与数据模型已实施；合成/单元测试待 Android Gate 结果；真实乐器、真实演奏者与专家签核仍未完成。**
- 双产品整体：**不得宣称本轮已达到头部专业级或全量商业发布标准。**


---

## 12. 2026-12-09 Android 端信任边界核验与 Makam Kotlin CI 复验

本节以 GitHub main 的代码基线 `e4dbcf100160e5bb833f51bc14af9362153a09b8` 为核验对象；随后 main 的 `ea5971a3` 为文档更新提交，未改变本节审计的 Android/Kotlin 源码。Actions run：[48300622380](https://github.com/rogerlzp/guitatuna/actions/runs/48300622380)。

### 12.1 Makam Kotlin：PASS

Actions job `Android NDK (Oboe C++17) Build & Kotlin Contract Tests` 成功完成：
- Daishu：`assembleDebug` 成功，`testDebugUnitTest` 成功，Gradle 输出 `BUILD SUCCESSFUL`；
- Makam：`assembleDebug` 成功，`testDebugUnitTest` 成功，Gradle 输出 `BUILD SUCCESSFUL`；
- Makam 新增的 `MakamPitchValidation`、按 scale-degree 分组、recording-session 覆盖、混合 cohort 拒绝、完整 degree manifest 和 performer profile 隔离测试均包含在该次测试源代码基线中，且对应 Gradle 测试任务成功结束。

Makam 代码核验确认：
- `MakamScalesScreen` 接受显式 `MakamIntonationProfile`，默认仍为 `THEORY_GRID`；
- 目标频率计算同时应用注入的 profile，界面显示 profile 状态与来源；
- UI 明确提示当前没有随包提供专家审核的真实演奏者数据集；
- `MakamPitchValidation` 按乐器、传统/地区、参考模式隔离报告，并提供按 scale-degree 指标和 session 覆盖数；
- `buildCompleteProfile` 要求预期 scale/degree manifest 完整匹配，不能以部分音级生成完整 profile。

**裁决：Makam Kotlin 工程构建与 JVM 单元测试通过。** 这只证明软件实现和合成/单元测试可运行，不等于真实 Bağlama、Turkish Oud、Arabic Oud 的物理录音验证或专家认证完成。

### 12.2 Daishu Android：信任状态端到端核验 FAIL

核验范围：`CatalogRepository.kt`、`PlaybackPlanCompiler.kt`、`SongDetailScreen.kt`、`MainActivity.kt`。

发现以下问题，说明后端的 `NEEDS_REVIEW` / `NO_SOURCE_TAB` 目前没有形成 Android 端完整的信任边界：

1. **状态模型不完整**
   - Android `SongItem` 只有 `reviewState`，没有 `arrangementStatus` / `arrangementSource`；
   - JSON 解析只读取 `review_state`，没有读取后端的 `confidence_status`、`review_required`、`arrangement_status`；
   - 缺少 `review_state` 时默认 `VERIFIED`。这会把没有明确审核证据的同步数据静默升级为已验证状态。

2. **播放与跟弹入口没有信任门禁**
   - `SongDetailScreen` 没有根据 `reviewState` 或来源谱状态限制练习/跟弹；
   - `PlaybackPlanCompiler.compile` 不检查审核状态和来源六线谱状态，直接消费 `tabMeasures` 与 stems；
   - 因此后端即使标记 `NEEDS_REVIEW` 或 `NO_SOURCE_TAB`，Android 侧也没有可证明的阻断逻辑。

3. **移动端导入仍可能伪造可演奏内容**
   - `CatalogRepository.buildRealMeasuresAndStems` 在空和弦输入时仍回退到 `C / G / Am / Fmaj7`；
   - `importPastedWebTab` 会从和弦结果派生固定节奏的六线谱事件及 Guitar/Bass/Drums stems；
   - 这与后端本轮“没有来源六线谱不得伪装成可演奏原谱、没有来源和弦不得生成 C 调伴奏”的原则不一致。
   - 导入结果虽写入 `PRIVATE_DRAFT`，但练习界面没有相应状态限制或醒目的草稿/非来源谱提示。

4. **公开发布入口**
   - 本次 Android 端代码范围未发现独立的公开发布入口；公开发布的最终权限仍应由后端 API 强制执行。
   - 不能把“Android 没有发布按钮”当作发布安全门禁；后端必须持续拒绝 `NEEDS_REVIEW`、`NO_SOURCE_TAB` 内容以 `public + VERIFIED` 状态发布。

**裁决：Daishu Android 构建和 Kotlin 单测 PASS；但曲谱信任状态的端到端接线 FAIL。** 不得把 Android build/test 成功误报为 `NEEDS_REVIEW` / `NO_SOURCE_TAB` 已被正确限制。

### 12.3 Daishu Android 后续 P0 整改

- **P0-1 状态映射**：扩展 `SongItem`，显式保存 `reviewState`、`arrangementStatus`、`arrangementSource`；解析 `confidence_status` / `review_required` / `arrangement_status`。未知状态必须 fail-closed，不能默认 `VERIFIED`。
- **P0-2 单一策略函数**：新增可单测的 `SongTrustPolicy`，至少区分“可信来源谱完整练习”“仅本地草稿预览”“禁止生成伴奏/跟弹”“禁止公开发布”。UI 与播放编译器共同调用同一策略，不能各自复制判断。
- **P0-3 播放编译门禁**：`PlaybackPlanCompiler` 不得把无来源 tab 或待复核数据编译成完整跟弹/伴奏播放计划；若允许本地预览，必须明确限定预览能力，不得输出伪造 Guitar/Bass/Drums stems。
- **P0-4 移动端导入去伪造**：删除空和弦默认 C-G-Am-Fmaj7；无来源 tab 不得由和弦自动构造六线谱；无来源和弦不得生成 Guitar/Bass/Drums。保留 ChordPro/文本供人工复核。
- **P0-5 回归测试**：覆盖旧缓存缺字段、`NEEDS_REVIEW`、`NO_SOURCE_TAB`、`PARSED_UNVERIFIED`、`PRIVATE_DRAFT`、完整来源谱，以及空和弦导入；断言播放、跟弹、伴奏与发布能力矩阵。
- **P0-6 端到端验证**：用后端真实 API 响应构造 Android fixture，验证状态从 API/同步缓存 → `SongItem` → Library/SongDetail → PlaybackPlanCompiler 全链路不丢失、不升级、不绕过。

### 12.4 最新 CI 总裁决

Actions run `48300622380`：
- Python Gate：**PASS，26 passed**；
- Android Gate：**PASS**，Daishu 与 Makam 两个工程均完成 Debug APK 构建和 `testDebugUnitTest`；
- C++ Gate：**FAIL**，`GuitarEngineOfflineSuite` 的 CTest 仍发生 Segmentation Fault，后续渲染步骤被跳过。

因此，本轮两项工作结果分别为：
- Makam Kotlin 构建/单测：**PASS**；
- Daishu Android 构建/单测：**PASS**，但状态信任边界审计：**FAIL，P0 待整改**。

C++ Segmentation Fault 仍是独立的全工作流阻断项；不得通过跳过 CTest、降低断言或把 Android job 的成功表述为全量 CI 通过。

---

## 13. 2026-12-09 C++ Gate 修复、Daishu Android 端信任闭环与 Makam 离线评估工具链落地

### 13.1 C++ Gate SegFault 根因定位与修复

- **根因**：`.github/workflows/audio-engine-ci.yml` 使用 `-DCMAKE_BUILD_TYPE=Release`（隐式定义 `-DNDEBUG`）。`android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp` 中 63 处 `assert(...)` 不仅做断言，还包裹了 `engine.loadPlaybackPlanGpl1(...)`、`bank.loadGbankV1(...)`、`std::fread(...)` 等关键状态初始化调用；Release 构建下 `assert` 被预处理器整体剥离，导致后续空向量下标访问触发 Segmentation Fault。
- **修复**：在 `EngineOfflineBenchTest.cpp` 引入在 Release 与 Debug 下均强制生效的 `CHECK(expr)` 宏（失败时打印文件名/行号并 `std::abort()`），替换全部 63 处 `assert(...)`。
- **本地验证**：
  - Release 构建 + `ctest --output-on-failure -V`：`1/1 Test #1: GuitarEngineOfflineSuite Passed`；
  - `guitar_engine_bench --gbank android-app/app/src/main/assets/samples/guitar_v1.gbank`：打印 `ALL GUITAR ENGINE HOST BENCH TESTS PASSED`（exit 0）；
  - Clang `-fsanitize=address,undefined` 构建运行：打印 `ALL GUITAR ENGINE HOST BENCH TESTS PASSED`，无 ASan/UBSan 报错。

### 13.2 DaishuTuner Android 端信任边界闭环（P0-1 ~ P0-5 整改）

- **统一策略层**：新增 `android-app/app/src/main/java/com/guitatuna/app/core/ScoreTrustPolicy.kt`，统一收敛 `hasPlayableSourceTab`、`needsReview`、`canPlayMultiTrackBacking`、`canRunNoteHighwayOrFollow`、`canPublishToPublicCatalog` 及阻断原因文案。
- **数据层与本地导入去伪造**：修改 `android-app/app/src/main/java/com/guitatuna/app/data/CatalogRepository.kt`：
  - `SongItem` 扩展 `arrangementSource`、`arrangementStatus`、`confidenceStatus`、`warnings`、`sourceSha256`、`parserVersion`；
  - `parseCatalogJson` 解析 `provenance`、`review_required`、`warnings` 等字段，取消缺失 `arranged_key` / 吉他 stem `chord` 时静默回退 `"C"` 的行为，并对非内置或带警告/无来源谱数据执行 fail-closed（置为 `NEEDS_REVIEW`）；
  - `buildRealMeasuresAndStems` 在空和弦时直接返回空，不再回退 `C-G-Am-Fmaj7`；
  - `importPastedWebTab` 不再根据和弦伪造六线谱或四轨 stems，也不再做 `F→Fmaj7`/`Bm→Bm7` 偷换或首和弦猜调，而是以 `NO_SOURCE_TAB` 私有草稿形式保存歌词与和弦，并写入对应警告与状态字段。
- **引擎与 UI 双重门禁**：
  - `PlaybackPlanCompiler`、`AndroidGuitarAudioEngine`、`NativeOboeAudioEngine`、`SwitchableGuitarAudioEngine`、`NoteHighwayEngine`、`OnlineScoreFollower` 均在入口处调用 `ScoreTrustPolicy` 强制阻断 `NO_SOURCE_TAB` 与 `NEEDS_REVIEW`（并移除 `NoteHighwayEngine`/`OnlineScoreFollower` 的 `C-G-Am-Fmaj7` / `C-G` 兜底）；
  - `SongDetailScreen` 顶部展示谱源可信度与警告卡片，并在「试听」、底部「播放伴奏」、六线谱视图、Note Highway 与麦克风跟弹入口执行阻断；`LibraryScreen` 同步更新导入示例说明及 `NEEDS_REVIEW` / `NO_SOURCE_TAB` 标签；
  - 更新 `PhaseBCoachFeaturesUnitTest.kt` 与 `GuitarAudioEngineContractTest.kt`（按真实可演奏夹具），新增 `ScoreTruthfulnessGateUnitTest.kt`。

### 13.3 Makam Tuner 运行态接线与离线评估工具链

- **持久化与 UI 运行态接线**：
  - 新增 `makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MakamIntonationProfileStore.kt`（JSON 编解码 + `SharedPreferences` 持久化，严格校验 `expertValidated=true` 必须带可追溯 `expertValidationReference`）；
  - 更新 `MainActivity.kt`、`MakamScalesScreen.kt`、`MakamSettingsScreen.kt`，支持在 UI 中切换/重置 `THEORY_GRID`、查看来源与验证状态，并提供带明确知情同意开关、乐器/传统标记与 `buildCompleteProfile()` 完整音级门禁的本地采集入口（输出明确标记 `Performer-calibrated · unverified`）。
- **纯 JVM 离线 WAV 评估与专家审核模板**：
  - 新增 `makam-tuner-android/app/src/main/java/com/daishu/makamtuner/core/MakamOfflineDatasetEvaluator.kt`，支持 PCM16 WAV 读取、`calibration` vs `holdout` 跨 `recording_session_id` / `performer_id` 防泄漏校验、分 `instrument × tradition × tuning × reference_mode` 评估报告与理论音分审核表导出；
  - 在 `docs/评审记录/makam-validation-kit/` 下提供 `cohort-manifest-template.csv` 与 `makam-theory-53tet-24tet-expert-audit-sheet.csv`（涵盖 `MakamTheoryCatalog.MAKAM_SCALES` 全部 8 个 Makam 共 56 个音级，状态均为 `PENDING`）；
  - 新增 `MakamOfflineEvaluatorAndStoreUnitTest.kt` 验证合成 WAV 评估、hold-out 泄漏拒绝、Profile Store 往返序列化及伪造专家标志拒绝。

### 13.4 本轮本地全门禁结果与未完成边界

- **Python Gate**：`python3 -m pytest -v studio-backend/tests` — **26 passed**。
- **C++ Gate**：Release `ctest` (`GuitarEngineOfflineSuite`) + `guitar_engine_bench` + ASan/UBSan — **全部通过**。
- **Daishu Android Gate**：`assembleDebug testDebugUnitTest` — **62 tests, 0 failures, 0 skipped**。
- **Makam Android Gate**：`assembleDebug testDebugUnitTest` — **19 tests, 0 failures, 0 skipped**。
- **仍需真实数据与专业人员完成（不得由自测替代）**：
  1. Daishu MusicXML 多声部/`backup`/`forward`/休止符/连音完整无损解析器及真实曲谱 Gold Set 评测；
  2. Makam Bağlama、Turkish Oud、Arabic Oud 真实演奏录音采集与 session-isolated hold-out 实测；
  3. 由专业乐手/琴师审核并签署 `docs/评审记录/makam-validation-kit/makam-theory-53tet-24tet-expert-audit-sheet.csv`。

---

## 14. 2026-12-09 MusicXML v3.0 完整时间轴解析、开源语料/实录采集验证与测试 APK 交付

先记录前序远端验证：GitHub Actions Run [#48316155709](https://github.com/rogerlzp/guitatuna/actions/runs/48316155709)（对应提交 `b5ae8d79`）全量三路门禁（Python / C++ / Android & Makam）均已 **PASS**。

### 14.1 DaishuTuner：MusicXML v3.0 完整时间轴解析与 Gold Set 评测

- **解析器升级（`studio-backend/score_importer.py`, `parser_version = "3.0.0"`）**：
  - 引入基于 `fractions.Fraction` 的精确有理数拍点时间轴，支持 `<divisions>` 及小节内变拍/变分度、`<backup>`、`<forward>`、`<rest/>`、`<grace/>`、`<chord/>` 同时发声、`<voice>`/`<staff>` 多声部与双谱表（五线+六线）去重、跨小节 `<tie>` 延音合并、`<time-modification>` 连音、`<staff-tuning>` 与扩展和声（含 slash bass）；
  - 新增 `score-timewise` 自动归一化转换（`_normalize_timewise_to_partwise`）；
  - 新增无冲突吉他多音和弦指法求解器 `assign_polyphonic_guitar_tab`（保持原生 `<technical><string>/<fret>`，对其余音高在同一拍点内分配不撞弦且把位跨度最小的 0..15 品指法；超域音高仍报错拒绝伪造空弦）；
  - 保留安全边界：拒绝内部 `<!ENTITY`/`<!DOCTYPE ... [>` 子集，同时兼容剥离标准 MusicXML 外部 `PUBLIC` DOCTYPE 声明；无拍号文件仍 fail-closed 拒绝。
- **真实 Gold Set 评测（`data/goldsets/musicxml/` + `tools/eval_musicxml_goldset.py`）**：
  - 拉取 `cuthbertLab/musicxmlTestSuite`（W3C/LilyPond 回归集）15 份真实样本 + 1 份 `score-timewise` 吉他多声部样本，共 **16 份**（来源与 SHA-256 见 `data/goldsets/musicxml/PROVENANCE.json`）；
  - 评测结果（见 `docs/评审记录/musicxml-goldset-report.md`）：可演奏吉他音域 `(bar, beat, midi, voice)` **Recall = 100.00% (174/174)**、**Precision = 100.00% (174/174)**、和弦召回率 **100.00%**、**0 伪造和弦**，无拍号片段 `71e-TabStaves.musicxml` 正确 fail-closed 拒绝。

### 14.2 Makam Tuner：SymbTr 53-TET 学术语料与 Wikimedia 真实乐器实录验证

- **SymbTr 53-TET 符号乐谱交叉验证（`tools/fetch_and_validate_makam_corpora.py`）**：
  - 从 UPF CompMusic `MTG/SymbTr` 拉取全部 8 个目标调式（`rast`、`ussak`、`hicaz`、`huseyni`、`kurdi`、`segah`、`saba`、`nihavend` / `nihavent`）共 **154 首真实乐谱、56,908 个音符**，按时长加权统计相对 Karar 的 53-TET Holdrian comma 分布；
  - 56 个理论音级核验结果（`docs/评审记录/makam-validation-kit/symbtr-53tet-corpus-audit-report.md` & `symbtr-53tet-corpus-cross-check.csv`）：**55/56 精确命中 53-TET 音位**、**1/56（`nihavend#7`: 理论 `49k` vs 语料主峰 `48k`）在 ±1 Holdrian comma 内**、**0/56 冲突**。
- **Wikimedia Commons 真实开源乐器录音采集与声学评估**：
  - 采集 10 份明确 CC BY-SA / Public Domain 开源录音（涵盖土耳其/阿拉伯 Oud、Bağlama/Saz、Turkish/Arabic Kanun 与 Makam 音阶示范，来源与 SHA-256 见 `docs/评审记录/makam-validation-kit/open-audio-provenance.json`），通过 `ffmpeg` 转为 22050 Hz PCM16 单声道 WAV（存放在 gitignore 的 `artifacts/makam_open_audio/`）；
  - 使用独立于 Kotlin MPM/NSDF 的 Python YIN 基频提取器提取 **71 段稳态音调窗口**，按文件隔离 `recording_session_id` 与 `performer_id`，经 `MakamOpenAudioCorpusValidationTest` 调用 Kotlin `MicrotonalPitchEngine` + `MakamOfflineDatasetEvaluator` 输出 `docs/评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md`：
    - `oud_turkish` (10 窗口): MAE **0.58c**, P95 **1.22c**, 100.0% 容差内；
    - `oud_arabic` (3 窗口): MAE **0.75c**, P95 **1.27c**, 100.0% 容差内；
    - `baglama_long` (10 窗口): MAE **0.72c**, P95 **1.63c**, 100.0% 容差内；
    - `baglama_ensemble` (10 窗口): MAE **2.82c**, P95 **6.56c**, 100.0% 容差内；
    - `kanun_turkish` (3 窗口): MAE **0.51c**, P95 **0.88c**, 100.0% 容差内；
    - `kanun_arabic` (4 窗口): MAE **1.45c**, P95 **2.66c**, 100.0% 容差内；
    - `makam_ref_turkish` (8 窗口): MAE **0.87c**, P95 **4.01c**, 100.0% 容差内；
    - `makam_ref_arabic` (23 窗口, 3 sessions): Median AE **0.55c**，但 `hicaz#1`（15 窗口）出现 **1 条八度跳变离群样本（-1198.47c）** 导致 Mean AE 拉高至 80.39c（14/15 命中，93.3%）。
  - **边界说明**：`makam-theory-53tet-24tet-expert-audit-sheet.csv` 仍保持 `PENDING`；学术符号语料与开源录音交叉评估不能替代真人专业乐手实地签核。

### 14.3 全门禁验证与可测 APK 打包产物（`releases/`）

- **Python Gate**：`python3 -m pytest -v studio-backend/tests` — **27 passed**（含 MusicXML Gold Set 回归）。
- **C++ Gate**：Release `ctest` (`GuitarEngineOfflineSuite`) + `guitar_engine_bench` — **全部通过**。
- **Daishu Android Gate**：`assembleDebug testDebugUnitTest assembleRelease` — **BUILD SUCCESSFUL（62 tests, 0 failures, 0 skipped）**。
- **Makam Android Gate**：`assembleDebug testDebugUnitTest assembleRelease` — **BUILD SUCCESSFUL（20 tests, 0 failures, 0 skipped）**。
- **已打包 APK 产物（均位于本地 `releases/` 目录）**：
  - `releases/DaishuTuner-v3.9.0-beta1-trust-musicxml-debug.apk`（14 MiB, SHA-256: `052674982c9a0e3d63cde83b737c1b825e9da78273a763bf9410c2d37ce24ea1`）
  - `releases/DaishuTuner-v3.9.0-beta1-trust-musicxml-release.apk`（5.4 MiB, SHA-256: `cd7a2cc2ecd2db81bf7b0b7e86e7b29b7906596d278a5236cf905c9404fbb181`）
  - `releases/MakamTuner-v1.0.0-beta1-validation-debug.apk`（9.2 MiB, SHA-256: `456c2a6f7eb507e378b8529cf9f1f90d204c8e9d2378ab1f90c8cd520a2be914`）
  - `releases/MakamTuner-v1.0.0-beta1-validation-release.apk`（1.5 MiB, SHA-256: `4530aae6f8b800130c680f21fd2cf4b2da31e22e9bfd4646a3eecdad1f09280c`）
