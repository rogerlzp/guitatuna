# 袋鼠调音（DaishuTuner）双外部评审合并档案与调整路线（OpenAI + Mcode，2026-12-08）

> 本文档完整合并记录 **OpenAI 代码与实包双轮红队评审** 及 **Mcode 产品战略、AI 三层架构与合规盘点** 的全部关键意见、证据边界、工程与盲测整改项，以及永久落盘的数据集台账。所有路径采用仓库相对路径，不包含本机绝对路径。

---

## 一、评审元信息与当前版本快照

| 维度 | 当前状态 / 快照 | 对应交付物（仓库相对路径） |
| :--- | :--- | :--- |
| **代码主线** | `main @ 6e12488`（含 Wave 4.1 提交 `9e52fe7` / 标签 `v3.9.1-wave41`） | [`docs/Wave-4.1-Audio-Quality-Improvement-Task-Book.md`](docs/Wave-4.1-Audio-Quality-Improvement-Task-Book.md) |
| **OpenAI Round 2（代码与文档评审）** | **`PASS WITH REVISIONS`**（方向肯定，并发/基准/Solo 回归/文档链路需收口） | [`docs/WAVE-4.1-Audio-Quality-Improvement-Review.md`](docs/WAVE-4.1-Audio-Quality-Improvement-Review.md) |
| **OpenAI Round 3（93 文件 ZIP 实包审计）** | **素材完整性与 RMS 对齐通过；双轨网页 P0 评分缺陷不通过（整改前勿外发吉他手）** | 本地审校对象：`wave41_openai_independent_audit_pack.zip` |
| **Mcode 产品与技术评审** | **战略定位于“某一格头部”；盘点 AI 真实层数、版权口径、CI 红灯、埋点空跑与 `/tmp` 风险** | [`private/competitor-research-20261208/reports/01-克制路线与AI学习方案-20261208.md`](private/competitor-research-20261208/reports/01-克制路线与AI学习方案-20261208.md) |
| **本次永久落盘数据集** | **`private/datasets/`（共 `2.2G`，已由 `.gitignore` 严格隔离，永久保留不删除）** | `private/datasets/{freepats_cc0,guitarset_ccby,s1_s2_s3_eval}` |

---

## 二、OpenAI Round 2 评审记录（代码与架构：`PASS WITH REVISIONS`）

### 2.1 认可的三项实质性进展
1. **[`SampleBank.cpp`](android-app/app/src/main/cpp/engine/src/SampleBank.cpp) 跨技巧误路由修复**：堵住了 `art=0` 普通音符误命中 `FRET_NOISE (art=9)` 或低电平不同麦位 `PALM_MUTE (art=8)` 的资源路由缺陷，并保持电吉他原生 `PALM_MUTE` 独立路径。
2. **扫弦/伴奏行为方向**：从计划级和弦簇分离 Solo 与 Comping，改善伴奏低频延展与多弦中频拥堵（但**频谱统计改善 ≠ 扫弦自然度已过关**）。
3. **双轨盲测包设计方向**：区分 4–5 秒细节与 12–14 秒乐句，并保留 `clips_raw/` 原始电平版本与多维拆分题项。

### 2.2 必须收口的 P0 / P1 技术项
| 编号 | 问题实质 | 要求收口动作 | 本地补充核实结果 |
| :---: | :--- | :--- | :--- |
| **P0-1** | `OboeAudioDriver` 参考环形缓冲仅有 `std::atomic<uint32_t>` 断言，缺 `atomic<uint64_t>` ABI 断言；`kRefWrapGuard = 4096` 依赖未受代码约束；压测未直调生产类且缺并发起跑屏障 | 抽出生产级环形缓冲头文件；对 `uint64_t` 做无锁 `static_assert`（若某 ABI 不满足则改用 32 位方案）；约束或分块写入大 `numFrames`；用生产类加起跑屏障与强行环绕跑 **ThreadSanitizer** | 本机 NDK `llvm-objdump` 实查 `armeabi-v7a` [`OboeAudioDriver.cpp`](android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) 编译产物：实际已生成硬件 `ldrexd` + `dmb ish`，无 `libatomic` 锁调用；仍需按要求补齐断言、代码边界与 TSan 证明 |
| **P0-2** | [`tools/human_reference_benchmark.py`](tools/human_reference_benchmark.py) 单次仅接收一个 `--renderer`，缺双引擎对照与全链路 SHA 留痕 | 扩展脚本形成 **A (`v3.9`+Lite) / B (`W4.1`+Lite) / C (`v3.9`+HD) / D (`W4.1`+HD)** 四组合，并记录双 renderer Git SHA、`gbank`/`gpl1`/脚本/原始 WAV SHA-256 及编译参数 | 待在 Phase A 改造并重跑 |
| **P0-3** | ① 综合分更名；② Solo 退步未彻底归因；③ 缺全音区路由枚举断言 | ① 将「真人贴近度」改名为**「多维声学统计相似度评分」**；② 跑 **`v3.9` 原版 vs `v3.9` 仅修 `SampleBank` 路由 vs 完整 Wave 4.1** 三对照（按 `Solo / Comping / Funk / Jazz / Bossa` 分列，不准均值掩盖 Solo）；③ 枚举 Lite `123` + HD `389` 全部音区验证 `art=0/8/9` | 待在 Phase A 落地 |
| **P1-2** | 文档中出现本地绝对 `file` URI 路径 | 仓库 Markdown 全部改为 GitHub 相对路径；盲测包改为受控静态分发，严防 `answer_key` 进公开盲测包 | `wave41_guitarist_blind_test.zip` 经 `unzip -l` 核验确定**零答案文件**；文档路径已在 Phase A 收口全部清除 |

---

## 三、OpenAI Round 3 评审记录（`wave41_openai_independent_audit_pack.zip` 93 文件实查）

> OpenAI 已解包检查压缩包内 93 个文件（网页、问卷、私有答案、前后指标、RAW 与响度匹配 WAV 及生成脚本），并声明本次完成了**结构、信号格式与 RMS 统计核查**，**尚未进行真人耳朵试听主观评价**。

### 3.1 核验通过部分
- 93 个文件结构完整；抽查 WAV 均为 **48 kHz、单声道、16-bit PCM**，片段时长与答案 JSON 一致。
- `P1–P5` 在各组内已做组间 `A/B/C/D` 顺序打乱。
- 线性响度匹配版完整乐句 RMS（`dBFS`）组内差 `<= 0.11 dB`，有效规避“更响 = 更好听”偏差：
  - `P1`: `-21.39` / `-21.39` / `-21.40` / `-21.42`
  - `P2`: `-23.04` / `-23.04` / `-23.04` / `-23.04`
  - `P3`: `-20.94` / `-20.94` / `-20.84` / `-20.95`
  - `P4`: `-22.94` / `-22.92` / `-22.95` / `-22.93`
  - `P5`: `-23.97` / `-23.96` / `-23.95` / `-23.95`
  - （同时峰值保持 `-4.33 .. -0.35 dBFS` 的原始瞬态差异，未用限幅器抹平。）

### 3.2 阻断发包的 P0 / P1 审计结论（**整改前暂勿外发吉他手**）
1. **P0（阻断级）— 双轨 A/B 评分状态覆盖 Bug**：
   - 现有网页 `index.html` 的 `state.answers[pid][qKey] = label` 未按 `testA` / `testB` 拆分，且导出 JSON 未记录 `modeByCard`，导致先听测试 A 再测测试 B 时**后者直接覆盖前者**。
   - **修复方案**：重构为 `state.answers[pid].testA[qKey]` 与 `state.answers[pid].testB[qKey]` 双轨独立存储并独立导出。
2. **P1 — 跨测试者静态顺序风险**：
   - 生成脚本使用固定种子把顺序写死进 HTML，所有受测者看到相同顺序。
   - **修复方案**：改在客户端每次打开网页时生成随机会话种子与映射（同一受测者在测试 A 与 B 内保持同一映射），导出时一并写入匿名会话 ID、随机种子与该会话实际映射表；同时不向测试者暗示“每组必有真人”，并在问卷中插入至少 **1 组隐藏重复锚点**检验测试者自身一致性。
3. **P1 — 测试方法名实校准（两阶段拆开）**：
   - 当前网页实为**「第一阶段：四版本匿名偏好测试」**，而非严格 ABX；需额外提供**「第二阶段：标准 ABX 模块（已知 A/B 参考 + 随机 X 验证能否稳定分辨 Wave 4.1 与 `v3.9` HD）」**。
4. **P1 — P5 动态与 P6 剥离**：
   - `P5`（动态表现）需拆分为：**弱音细腻度 / 强音拨弦冲击 / 力度过渡连续性 / 音色随力度变化**，不能只给单题综合分；
   - `P6`（电吉他 2x12 Clean vs 4x12 Drive）属于音色展示而非 `Wave 4.1 vs v3.9` 回归，**从 Wave 4.1 主版本通过率中剥离**。
5. **P1 — 逐文件审计 Manifest**：
   - 在审计包中补充全量逐文件 `audit_manifest.json`（WAV SHA-256、来源、renderer Git SHA、编译参数、gbank SHA-256、GPL1 SHA-256、脚本版本与响度增益参数）。

---

## 四、Mcode 评审记录（产品定位、AI 三层、版权与可复用底座）

> 取证来源：15,905 条 App Store 一手评论 + 78 份媒体/投诉/Play 数据 + 仓库实测（完整见 [`private/competitor-research-20261208/reports/01-克制路线与AI学习方案-20261208.md`](private/competitor-research-20261208/reports/01-克制路线与AI学习方案-20261208.md)）。

### 4.1 定位与克制原则
- **能争的位置**：「**不坑钱的调音器 + 只教你弹你想弹的歌的 AI 私教**」，切三个外部验证过的真实空位：
  1. **钱**（头部调音器可无内购无广告作为免费入口，教学竞品 65–77% 低星差评集中于扣费/订阅套路）；
  2. **安全**（断弦是国内调音器差评中唯一伤硬件的失效类，行业少有正面响应）；
  3. **内容**（不和百万曲库硬拼，把“我们的曲库”换成“**你自己的歌（本机私有导谱 + AI 辅助标注）**”）。
- **硬原则**：**不做**社交/社区、**不做**曲库版权军备竞赛、**不做**订阅与自动续费/广告；**只做**调音 + 跟弹 + 诊断 + 公版/用户私有谱，未来若收费仅保留**一次性买断**。

### 4.2 AI 真实层数盘点（先去魅，再建设）
- 澄清现实：现有 `studio-backend/ai_transcriber.py` 是 NumPy/SciPy 信号处理（Chroma + HMM + MPM），`ai_groove_arranger.py` 是规则律动——**仓库内真实 ML/DL 模型当前为 `0` 个**。
- **L0 规则诊断（✅ 已有）**：[`LearnerEngine.diagnoseAttempt`](android-app/app/src/main/java/com/guitatuna/app/core/LearnerEngine.kt) 每次只给 1 条核心问题 + 1 分钟处方，可直接用。
- **L1 端侧轻模型（❌ 缺，1–3 MB CNN）**：在目标候选和弦约束内校验 + 抗外放串音，需完整 GuitarSet（CC BY 4.0）与自造合成/真机 S1/S2/S3 数据。
- **L2 大模型表达（❌ 缺）**：将结构化事实改写成“老师的话”；**硬约束：只改写、绝不评判弹奏对错**，守住“不瞎报（宁可低置信度拒答 + 允许 `👎 这条不对` 纠错）”护城河。

### 4.3 版权与数据源分级
- **已核验可商用**：
  - `CC0`（无署名要求）：freepats 西班牙尼龙吉他、Meta Open Sound 钢弦、Karoryfer 黑绿电吉他/闷音/擦弦 & 贝斯/鼓、McGill Billboard 2.0 标注集；
  - `CC BY 4.0`（有版权、可商用、**必须署名**）：**GuitarSet**（NYU MARL, Zenodo `#3371780`）；
  - `逐首不同`：Mutopia Project（入库前逐首核查）。
- **暂不入库（缺一手许可核验）**：PDMX、OpenAIR、第三方工具站标注 CC0 的电吉他箱体 IR、ChordPro/W3C 示例；
- **严禁触碰**：DadaGP（数据集本体许可未核验）、任何现代流行歌原谱/原声/歌词。

### 4.4 立即可用的资产与必须修复的三处工程卡点
- **高价值复用底座**：`LearnerRepository` / `LearnerEngine`（10 实体 + 间隔复习 + 变调夹推荐）、`sample_pack_builder.py` 许可白名单门禁、干净室 DSP、`build_seed_catalog` / `catalog_scale_pipeline`、Rubric v2 & 审计链。
- **卡点 1（CI 红灯）**：`tests/test_cleanroom_audio_dsp.py:232` 仍按旧上限 `2,650,000` 字节断言（现包体为 `2,803,324` 字节），导致全量 pytest `12 passed / 1 failed`。
- **卡点 2（埋点静默空跑）**：`OpsTelemetryClient` 架构完整且不采任何音频，但 Release 未配置 HTTPS `OPS_HUB_URL` 时直接 `return`，线上等于零回传；另缺“调音防断弦安全”与“私有导谱”埋点。
- **卡点 3（`/tmp/freepats_cc0` 易失风险）**：98 MB 原始素材原先仅在 `/tmp` 下，系统清理即丢失，导致 `build_cc0_gbank_v1.py` / `build_hd_gbank_v2.py` 无法重建（**本轮已立即迁移固化，见第六节**）。

---

## 五、整合后的总体推进顺序（Wave 4.1.1 + Mcode P0/P1/P2）

> 原则：**先修复盲测工具、CI 红灯与并发/基准可信度，再集中回收真实吉他手与大众测试数据**；不盲目增加采样或堆复杂模型。

### Phase A：立刻收口与工程止血（1–2 天，发包前置门禁）
1. **P0 — 盲测网页与审计包整改（发吉他手前必做）**：
   - 修复 `index.html` `testA` / `testB` 独立评分与导出 JSON 结构；
   - 实现客户端按会话独立随机化（导出会话 ID + 随机种子 + 映射表），去掉“必有真人”暗示，插入隐藏重复锚点；
   - 拆分 `P5` 动态评分维，剥离 `P6` 到独立体验项，新增**第二阶段标准 ABX（Wave 4.1 vs `v3.9` HD）**；
   - 输出逐文件 `audit_manifest.json`（WAV / renderer / gbank / GPL1 SHA-256），重新打包回传 OpenAI 核验后发测。
2. **P0 — CI 红灯 + 构建脚本持久化指向**：
   - 修复 `tests/test_cleanroom_audio_dsp.py:232`（按 `MANIFEST` 动态上限校验）；
   - 将 `build_cc0_gbank_v1.py` 与 `build_hd_gbank_v2.py` 默认音源目录切到持久路径 `private/datasets/freepats_cc0`。
3. **P0 — Native 并发与跨版本基准严谨证明（Wave 4.1.1）**：
   - 抽出生产级 `SpeakerReferenceRing.h`（编译期双 `static_assert` `uint32_t` & `uint64_t` 无锁 + 大 `numFrames` 分块保护）+ 生产类起跑屏障压测 + **ThreadSanitizer** 验证 + 3 ABI 汇编/符号审计；
   - 升级 [`tools/human_reference_benchmark.py`](tools/human_reference_benchmark.py) 为双 renderer 四组合（A/B/C/D + 全链路 SHA），执行 **Solo 退步归因三对照**（`v3.9 原版` vs `v3.9 仅修 SampleBank 路由` vs `完整 Wave 4.1`）与 **Lite 123 / HD 389 全音区回归**；
   - 文档改用纯相对路径，清除所有本机绝对路径 URI。
4. **P0 — 调音防断弦护栏**：
   - `TunerScreen` 增加过度拧紧/过松异常差值保护提示，新增回归单测与 `tuner_over_tighten_warning` 安全埋点。

### Phase B：真人验证与克制产品闭环（1–2 周）
1. **分层盲测**：用整改后的盲测包先跑 **5–8 位吉他手探索轮** + OpenAI 独立复审，再扩至 **8–12 位吉他手确认轮**与 **普通大众用户舒适度测试**。
2. **私有导谱提至首屏**：配套“仅本机、不上传、不分发”合规说明与导谱漏斗埋点。
3. **最小 HTTPS 埋点接收端**：激活 `OpsTelemetryClient` 离线队列上行聚合（无用户画像、纯聚合留存事件）。
4. **公版曲库 60 → 200 首**：用现有管线优先补齐入门四和弦（`C / G / Am / F`）常见练习曲。

### Phase C：端侧 CNN 与真机 AEC 壁垒（中长期，依托本次永久保留的数据集）
1. **L1 端侧轻模型与真机 AEC 门禁**：使用已永久下载保存的 `private/datasets/guitarset_ccby/`（360 轨 player 隔离冻结切分）+ `private/datasets/s1_s2_s3_eval/` 真机三场景实录，训练 1–3 MB 和弦校验 CNN 并完成真机双讲验收。
2. **L2 老师话术表达层**：把 L0 规则事实与纠错处方改写为温暖自然的练习建议（严格不越权评判正误）。

---

## 六、永久保留的数据集与评测资产台账（`private/datasets/`，永不删除）

> 所有下列资产均存放在 `.gitignore` 已隔离的 [`private/`](.gitignore) 目录下（总体积 **`2.2G`**），**禁止清理或删除**，既供离线重编 `gbank` 与 1:1 跑分，也是 Phase C 端侧 CNN 与真机 S1/S2/S3 验收的永久数据底座。

| 目录（仓库相对路径） | 内容与数量 | 磁盘占用 | 许可口径 | 核心完整性凭证（SHA-256） |
| :--- | :--- | :---: | :--- | :--- |
| `private/datasets/freepats_cc0/` | 从 `/tmp` 完整迁移的 `744` 个原声/电琴/贝斯/鼓原始 WAV/SFZ 源文件 | `98M` | **CC0**（freepats / Meta Open Sound / Karoryfer） | 全量 `744` 文件清单：`private/datasets/freepats_cc0/SHA256SUMS.txt` |
| `private/datasets/guitarset_ccby/archives/` | Zenodo `#3371780` 官方压缩包原件（`annotation.zip` + `audio_mono-mic.zip`） | `~664M` | **CC BY 4.0（需署名）** | `annotation.zip`: `8daa02e6417ccca1685feb44b135e95928ad7037e5032ecb326b5791856fda99`<br>`audio_mono-mic.zip`: `237cdc58353d25c3c9683f4565a0f1cf2db30a9051abca545a919f8f1296dc28` |
| `private/datasets/guitarset_ccby/{annotation,audio_mono-mic,selected}/` | 完整解压 **`360` 个 `.jams` 标注 + `360` 个单声道麦克风 `.wav`**，以及 `selected/` 4 首精简 benchmark 素材 | `2.1G`（含压缩包总计） | **CC BY 4.0（见 `ATTRIBUTION_CC_BY_4.0.txt`）** | `ATTRIBUTION_CC_BY_4.0.txt`: `b382576d0ffd984263621818f0f40ad01b4810c4ade1b1298141545010492606` |
| `private/datasets/guitarset_ccby/splits/player_group_split_v1.json` | 严格按乐手隔离防泄漏切分：**Train `240`**（`player 00..03`）/ **Val `60`**（`player 04`）/ **Frozen Holdout `60`**（`player 05`） | `~60K` | 同上 | Split 清单：`dc8c844c83cc2976ce3fc021a9b693bffcfd01dfb5066bddd4d971c8bcd2477e`<br>Holdout 内容指纹：`99f29ba489be0a39b0204fd2e06b369f3170fb755854b11ee2f8d1212b48d28f` |
| `private/datasets/s1_s2_s3_eval/` | 真机外放评测目录骨架（`S1_backing_only/` / `S2_guitar_only/` / `S3_backing_plus_guitar/` + 采集协议 `RECORDING_PROTOCOL.md`） | `4.0K`（待真机实录填充） | 自有真机实录 | 见 `private/datasets/s1_s2_s3_eval/RECORDING_PROTOCOL.md` |

---

## 七、Phase A + B + C 工程落盘与端到端实测结果（2026-12-08）

| 阶段 | 已落盘交付物（相对路径） | 实测验证结论（本地真实运行） |
| :--- | :--- | :--- |
| **Phase A** | [SpeakerReferenceRing.h](android-app/app/src/main/cpp/engine/include/SpeakerReferenceRing.h)、[OboeAudioDriver.h](android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.h)、[OboeAudioDriver.cpp](android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp)、[EngineOfflineBenchTest.cpp](android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp)、[human_reference_benchmark.py](tools/human_reference_benchmark.py)、[test_cleanroom_audio_dsp.py](studio-backend/tests/test_cleanroom_audio_dsp.py)、[build_cc0_gbank_v1.py](data/scripts/build_cc0_gbank_v1.py) | • Clang TSan：`TSAN PASS: SpeakerReferenceRing 655360 frames, 293 untorn snapshots, 0 races`；<br>• 3 ABI（`arm64-v8a` / `armeabi-v7a` / `x86_64`）编译期 `uint32_t`+`uint64_t` `is_always_lock_free` 全过；<br>• Lite 123 音区 + HD 389 音区全枚举路由回归全过；<br>• 2×2 A/B/C/D 消融证明 Comp 统计分抬升全来自 C++ 引擎（`C`: Lite `70.80` / HD `71.48` vs `A`: `67.73 / 69.33`）；<br>• 盲测包 v2（双轨独立 `testA`/`testB` + ABX 阶段 2 + 每会话洗牌 + `audit_manifest.json`）已重建 |
| **Phase B** | [TunerSafetyGuard.kt](android-app/app/src/main/java/com/guitatuna/app/core/TunerSafetyGuard.kt)、[TunerScreen.kt](android-app/app/src/main/java/com/guitatuna/app/ui/screens/TunerScreen.kt)、[AdaptiveArrangementEngine.kt](android-app/app/src/main/java/com/guitatuna/app/core/AdaptiveArrangementEngine.kt)、[SongDetailScreen.kt](android-app/app/src/main/java/com/guitatuna/app/ui/screens/SongDetailScreen.kt)、[LibraryScreen.kt](android-app/app/src/main/java/com/guitatuna/app/ui/screens/LibraryScreen.kt)、[OpsTelemetryClient.kt](android-app/app/src/main/java/com/guitatuna/app/core/OpsTelemetryClient.kt)、[telemetry_store.py](studio-backend/telemetry_store.py)、[app.py](studio-backend/app.py) | • 4 层防断弦护栏 + 新换弦保护 + 遥测单测通过；<br>• Lv.1–Lv.4 降维编配 + 转换瓶颈 2 小节「等你微循环」+ 首屏高亮私有导谱单测通过；<br>• `POST /api/telemetry/events` & `GET /api/telemetry/summary` 严格拦截 `pcm`/`wav_base64`/`audio`（HTTP 400） |
| **Phase C** | [train_chord_cnn.py](tools/train_chord_cnn.py)、[chord_verifier_v1.gcnn](android-app/app/src/main/assets/models/chord_verifier_v1.gcnn)、[OnDeviceChordCnnVerifier.java](android-app/app/src/main/java/com/guitatuna/app/core/OnDeviceChordCnnVerifier.java)、[ChordDetectorEngine.java](android-app/app/src/main/java/com/guitatuna/app/core/ChordDetectorEngine.java)、[CoachPhrasingEngine.kt](android-app/app/src/main/java/com/guitatuna/app/core/CoachPhrasingEngine.kt)、[PhaseBCoachFeaturesUnitTest.kt](android-app/app/src/test/java/com/guitatuna/app/PhaseBCoachFeaturesUnitTest.kt) | • GuitarSet `player_group_split_v1` 训练 **`28,009` 参数 / `112,096 B`（109.5 KB）** 端侧 `GCNN1` 模型；<br>• 冻结未见乐手 **Player 05 holdout**：`comp_top1 = 56.56%`、`comp_top3 = 76.02%`（`-10 dB` 串音 `comp_top3 = 69.82%`）；<br>• Java 与 Python 黄金 logits 逐样本一致且单帧推断 `< 5 ms`；<br>• `POST /api/coach/rewrite-diagnosis` 与本地事实护栏单测全过 |
