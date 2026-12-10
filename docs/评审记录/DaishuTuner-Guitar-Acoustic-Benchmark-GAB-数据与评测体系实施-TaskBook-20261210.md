# DaishuTuner Guitar Acoustic Benchmark（GAB）数据与评测体系实施 Task Book

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：\`rogerlzp/guitatuna\`
- **归属**：Audio V1.6 / Wave 2（W2-02、W2-03）
- **性质**：数据治理、数据集引入、声学评测与盲听体系实施规范
- **前置规范**：\`DaishuTuner-吉他声音真实性原理与质量验收规范-20261210.md\`
- **状态**：任务书已建立；数据尚未下载、许可尚未逐项复核、GAB 尚未形成真实录音验收结论

---

## 1. 执行摘要

建立 **Guitar Acoustic Benchmark（GAB）**，为 DaishuTuner 的音源引擎提供可追溯、可重复、可比较、可用于商业产品质量决策的评测基础设施。

GAB 不是“下载一些音乐 WAV 后算频谱分数”，而是由五部分组成：

1. **数据来源与许可治理**：每个数据集、文件、标签、代码和派生物均有来源及许可记录。
2. **数据导入与标准化**：保留原始文件只读，标准化处理可重建，文件有 SHA-256。
3. **分层评测集**：DEV、VALIDATION、FROZEN-TEST、LISTENING 严格隔离。
4. **多维自动化分析**：音高、起音、衰减、谐波、动态、技法、和弦/复音和混音场景。
5. **受控听音与发布证据**：ABX、属性评分或 MUSHRA 等按问题选用；自动指标不能单独认证“真实吉他音色”。

**本任务书只要求建立下载/导入/审计和评测基础设施，不要求把数据集提交到 Git。** 数据由其他 AI 或本地执行代理下载时，必须遵守本文件的许可隔离和验收要求。

## 2. 目标、非目标与硬性原则

### 2.1 目标

- 获得可用于音频算法研发的公开音乐/乐器数据及真实吉他录音。
- 将真实吉他声学评测与音乐理解/音符识别评测分开。
- 让每次音源引擎改动都能在固定输入上做回归对比。
- 为将来的商业发布建立清晰的数据来源、使用权和结果证据链。
- 给本地下载代理提供可直接执行、可验收的下载委托书。

### 2.2 非目标

- 不将任意音乐数据集视为真实吉他音色金标准。
- 不将音频分类模型/CLAP/embedding 的相似度直接等同于听感真实性。
- 不在没有许可核验时将 NC/ND 数据用于商业产品训练、商业基准宣传、发布包或对外分发。
- 不把第三方数据集的标签、MIDI 或转录结果当成绝对无误的 ground truth。
- 不将下载得到的完整数据集、音频大文件或模型权重提交到 Git 仓库。
- 本轮不以深度学习模型替代受控盲听和真实设备验证。

### 2.3 硬性原则

1. **原始数据只读**：不覆盖、不重采样、不重新编码原始文件。
2. **许可优先**：先审许可证、数据卡、论文补充条款和下载页，再下载；许可不明即 HOLD。
3. **代码许可与数据许可分开**：GitHub 仓库的 LICENSE 不自动覆盖音频、MIDI、封面、演奏者表演或第三方素材。
4. **商业池与研究池隔离**：物理目录隔离优先；至少在权限、manifest 和流水线层面强制隔离。
5. **不上传受限数据**：不把 NC/ND 数据、未获再分发授权的录音或其可逆派生物提交到公共 Git。
6. **可复现**：记录下载 URL、版本/快照、下载日期、命令、文件数、字节数、SHA-256 和导入脚本版本。
7. **测试集防泄漏**：按演奏者、作品/录音 session、原始 take 分组切分，不按 WAV 切片随机分割。
8. **报告诚实**：合成自测、研究数据结果、自有授权录音结果和真机结果必须分别标识。

---

## 3. 数据集候选清单与优先级

> 下表是引入决策清单，不是许可法律意见。所有许可均须由执行者在实际下载时复核官方数据页、数据包内 LICENSE/README、论文及平台数据卡；若来源之间冲突，采用更严格限制并暂停商用用途。

| 数据集 | 主要内容与价值 | 建议用途 | 当前许可判断 / 风险 | 优先级 |
|---|---|---|---|---|
| **NSynth** | 约 305,979 个单音样本；音高、乐器类别及音色属性标签 | 单音包络、音色特征、音色 embedding、音高/音色辅助模型 | 官方项目标示 CC BY 4.0；仍需核对具体下载包及归属要求 | P0-数据导入 |
| **Slakh2100** | 2,100 首合成多轨音乐，含音频/MIDI/轨道标签，约 145 小时 | 混音背景、声部识别、音符/轨道对齐、音乐上下文压力测试 | 项目数据按 CC BY 4.0 发布的说明需在下载快照中再次核验；属于合成音乐，不是真实吉他参考 | P0-数据导入（先子集） |
| **EGFxSet** | 真实电吉他及效果器处理音频，覆盖多种效果类型 | 电吉他 DI/效果链行为、效果器前后对照 | 项目主页说明开放访问；实际数据许可、硬件/表演权范围须逐包确认，未确认前 HOLD | P1 |
| **GuitarSet** | 真实原声吉他演奏，多轨/六弦拾音信息及音符、和弦、节奏等标注 | 单弦、和弦、演奏技法、真实原声吉他研究 | CC BY-NC 4.0（非商业限制）；只进入隔离研究池，不能默认用于商业产品 | P1-研究隔离 |
| **IDMT-SMT-GUITAR** | 原声/电吉他单音和复音，含多种演奏技巧标注 | 技法分类、起音/衰减、音符识别与算法研究 | CC BY-NC-ND 4.0（非商业且禁止衍生）；隔离研究，禁止未经授权的改编/派生分发 | P1-研究隔离 |
| **GAPS** | 古典吉他演奏录音，约 14 小时，含 MIDI/乐谱对齐 | 真实演奏时序、音符、节奏、演奏者差异 | 官方项目说明非商业研究用途；部分镜像的 MIT 标签不能覆盖音频许可。仅隔离研究，许可冲突时 HOLD | P1-研究隔离 |
| **MedleyDB** | 真实多轨音乐与乐器 stems | 多乐器混音场景、吉他声部上下文 | CC BY-NC-SA 4.0；非商业限制，第二批研究用途 | P2 |
| **自有 DRGS** | 自行录制并取得商业研发/使用授权的吉他音频 | 商业验收主基准、版本回归、盲听 | 需签署演奏者/录音/表演授权；授权范围覆盖内部研发、商业软件测试、必要模型训练（如适用）及保存期限 | P0-战略关键 |

### 3.1 官方入口（下载前再次核验）

- NSynth：<https://magenta.withgoogle.com/datasets/nsynth>
- NSynth 论文/项目资料：<https://arxiv.org/abs/1704.01279>
- Slakh2100：<https://zenodo.org/records/4599666>
- EGFxSet：<https://egfxset.github.io/>
- GuitarSet：<https://zenodo.org/records/1302060>；<https://guitarset.weebly.com/>
- IDMT-SMT-GUITAR：<https://zenodo.org/records/7544110>；<https://www.idmt.fraunhofer.de/en/publications/datasets/guitar.html>
- GAPS：<https://huggingface.co/datasets/xavriley/GAPS>；论文 <https://arxiv.org/abs/2408.08653>
- MedleyDB：<https://medleydb.weebly.com/>

### 3.2 下载决策

**第一批允许进入商业清洁池的候选**：NSynth、Slakh2100，但前提是下载快照中的数据许可核验通过。Slakh 只用于音乐上下文，不得用于宣称真实吉他音色。

**第一批研究隔离池**：GuitarSet、IDMT-SMT-GUITAR、GAPS。它们对吉他研究价值高，但当前许可限制不适合作为默认商业数据。

**许可待确认**：EGFxSet。执行者必须保存官方许可文本/数据包 LICENSE；没有可验证许可就不下载完整数据或不进入任何正式 benchmark。

**第二批**：MedleyDB，仅在确有多轨真实音乐测试需求时引入。

---

## 4. 本地目录布局与 Git 边界

建议本地根目录由执行者按磁盘容量决定，例如：

- macOS/Linux：\`$HOME/datasets/guitatuna-gab/\`
- Windows：\`D:\\Datasets\\GuitaTuna-GAB\\\`

不得将数据目录硬编码进仓库；所有工具通过 \`GAB_DATA_ROOT\` 环境变量读取。

建议结构：

\`\`\`text
guitatuna-gab/
├── commercial_cleared/
│   ├── nsynth/
│   ├── slakh2100/
│   ├── egfxset/              # 许可通过后才允许放入
│   └── drgs/
├── research_only/
│   ├── guitarset/
│   ├── idmt-smt-guitar/
│   ├── gaps/
│   └── medleydb/
├── quarantine/
│   └── license_pending/
├── manifests/
│   ├── datasets.yaml
│   ├── files.jsonl
│   ├── provenance.jsonl
│   ├── license-review.yaml
│   └── checksums.sha256
├── normalized/               # 可重建，不修改原始文件
├── splits/
│   ├── dev.jsonl
│   ├── validation.jsonl
│   ├── frozen_test.jsonl
│   └── listening.jsonl
├── benchmark/
│   ├── pitch/
│   ├── onset/
│   ├── decay/
│   ├── timbre/
│   ├── articulation/
│   ├── chord_polyphony/
│   └── musical_context/
└── reports/
    ├── dataset_audit/
    ├── acoustic_regression/
    └── listening/
\`\`\`

### 4.1 仓库只提交什么

允许提交到 Git：

- 数据集目录/下载说明；
- 数据集元数据模板和不含个人敏感信息的 manifest schema；
- 下载、校验、标准化和评测脚本；
- 数据集许可审查记录（许可文本可链接官方页面；如许可证允许，可保存原文副本）；
- 不含受限音频内容的测试报告和聚合指标。

禁止提交到 Git（除非另有明确再分发授权）：

- WAV/FLAC/MP3、MIDI、谱面、stems、原始录音；
- 受限数据集的可逆变换、切片、特征缓存或 embedding；
- 第三方模型权重、数据库快照和大体积下载缓存；
- 含演奏者身份/个人信息且无公开授权的元数据。

必须添加本地数据目录到适当的 ignore 规则；不要把真实数据目录放在仓库内部。

---

## 5. Manifest 与来源链规范

### 5.1 Dataset manifest（每个数据集一条）

必填字段：

\`\`\`yaml
dataset_id: nsynth
dataset_name: NSynth
dataset_version: "official-release-or-snapshot-id"
source_url: "https://..."
downloaded_at_utc: "YYYY-MM-DDTHH:MM:SSZ"
source_owner: "..."
license_expression: "CC-BY-4.0"
license_url: "https://..."
license_scope: "audio|midi|labels|code|documentation"
commercial_use: "allowed|not_allowed|unclear"
derivatives: "allowed|not_allowed|unclear"
redistribution: "allowed|not_allowed|unclear"
pool: "commercial_cleared|research_only|quarantine"
license_review_status: "approved|hold|rejected"
reviewed_by: "..."
review_notes: "..."
archive_sha256: "..."
archive_bytes: 0
file_count: 0
\`\`\`

### 5.2 File manifest（每个文件一条 JSONL）

建议字段：

- \`dataset_id\`
- \`relative_path\`
- \`sha256\`
- \`bytes\`
- \`format\`
- \`sample_rate_hz\`
- \`channels\`
- \`bit_depth_or_encoding\`
- \`duration_seconds\`
- \`split\`
- \`instrument_family\`
- \`instrument\`
- \`string_number\`（若适用）
- \`fret\`（若适用）
- \`pitch_midi\` / \`f0_hz\`（若适用）
- \`velocity_or_intensity\`（若适用）
- \`articulation\`
- \`performer_group_id\`（可匿名化）
- \`recording_session_id\`
- \`source_annotation\`
- \`license_pool\`

### 5.3 校验要求

- 对下载压缩包和解压后文件分别计算 SHA-256。
- 记录总字节数、文件数量、解压失败数、重复 hash 数。
- 发现重复文件时不删除原件；在 manifest 标注 duplicate group。
- 对 WAV 解析失败、异常采样率、空文件、全静音文件进行报告，不静默跳过。
- 若官方发布提供校验和，必须对照官方校验和。
- 对标注数据保留原始标签文件；任何修正都写入独立 patch/derived annotation，不覆盖原标签。

---

## 6. 数据集下载委托书（交给其他 AI 的执行要求）

### 6.1 委托任务

请在本地建立 GAB 数据目录，并按第 3 节优先级下载/核验数据。**本任务是本地数据准备，不是修改 Git 仓库或上传数据。**

执行顺序：

1. 建立根目录、目录隔离和 manifest 模板。
2. 核验 NSynth 官方数据页及实际下载包许可，下载完整或官方推荐版本。
3. 核验 Slakh2100 官方快照许可，优先下载官方支持的子集/可控快照；若只能完整下载，先报告体积、磁盘空间和耗时，再由用户决定。
4. 核验 EGFxSet 许可；无明确授权文本时只记录 HOLD，不下载完整音频。
5. GuitarSet、IDMT-SMT-GUITAR、GAPS 只下载到 \`research_only/\`，且必须确认各自非商业研究限制和具体使用条款。
6. MedleyDB 暂缓，除非用户另行批准第二批。
7. 生成完整数据审计报告和 SHA-256 清单。

### 6.2 下载前必须报告

- 数据集名称、版本/快照、来源 URL；
- 官方许可证原文/数据卡链接；
- 商业使用、修改/派生、再分发三项分别判定；
- 压缩包预计大小、解压后预计大小、可用磁盘空间；
- 是否需要账号、申请或点击使用条款；
- 是否包含演奏者/录音个人信息；
- 计划存储到哪个本地路径。

如果下载页面的许可证与仓库镜像、论文或压缩包中的许可不一致，**停止该数据集下载并标记 HOLD**，不要自行选择较宽松的许可证。

### 6.3 下载后必须交付

- \`manifests/datasets.yaml\`
- \`manifests/files.jsonl\`
- \`manifests/provenance.jsonl\`
- \`manifests/license-review.yaml\`
- \`manifests/checksums.sha256\`
- \`reports/dataset_audit/DATASET-IMPORT-REPORT.md\`

报告至少包含：

1. 下载成功/失败/跳过的数据集及原因；
2. 版本、来源、许可证及许可审查状态；
3. 文件数量、总容量、音频时长、采样率分布；
4. SHA-256 完整性结果；
5. 重复文件、损坏文件、静音文件和解析失败数量；
6. 目录隔离检查结果；
7. 商业清洁池、研究隔离池和待确认池的实际内容；
8. 未解决风险与需要用户决策事项。

### 6.4 明确禁止

- 不得将数据下载进 \`guitatuna\` Git 工作区；
- 不得提交、推送或发布数据文件；
- 不得把 NC/ND 数据移动到 \`commercial_cleared/\`；
- 不得把 Hugging Face/GitHub 镜像的仓库 LICENSE 直接当成音频许可证；
- 不得未经授权上传到云盘、第三方 AI、标注平台或公共数据集；
- 不得擅自转码、裁剪、去噪、归一化并覆盖原始数据；
- 不得在许可不明时将模型训练、embedding 生成或特征提取视为必然允许。

---

## 7. 评测集分层与防泄漏

| Split | 用途 | 是否允许调参 | 是否进入发布验收 |
|---|---|---:|---:|
| DEV | 算法开发、可视化、调试 | 是 | 否 |
| VALIDATION | 参数选择、模型选择、阈值预研 | 是，需记录 | 否 |
| FROZEN-TEST | 版本候选最终回归 | 否；仅在版本评测时运行 | 是 |
| LISTENING | 受控听音与主观评价 | 评测协议冻结后不可用于反复调参 | 是 |

切分规则：

- 优先按 performer / recording session / composition / source take 分组。
- 同一原始录音的切片、左右声道、不同格式转码版本必须处于同一 split。
- 同一演奏者的重复 take 尽量按组分配，避免模型记住演奏者/琴体特征。
- FROZEN-TEST 的 manifest 和 hash 固定；变更必须提升数据集版本并说明原因。
- 任何基于 FROZEN-TEST 结果做过参数调整的版本，都必须标记该测试集已被用于开发，并建立新的冻结测试集。

---

## 8. GAB 评测矩阵

### 8.1 六个评测域

| 域 | 核心问题 | 主要数据 | 主要指标/观察 |
|---|---|---|---|
| Pitch & Intonation | 基频、音高稳定性是否正确 | NSynth、GuitarSet、DRGS | cents error、f0 track、漂移、音符间一致性 |
| Attack & Decay | 起音是否自然、衰减是否像琴弦 | EGFxSet、GuitarSet、DRGS | onset latency、attack envelope、衰减曲线、分频带衰减 |
| Timbre & Resonance | 泛音、共鸣、音色变化是否可信 | DRGS、GuitarSet、EGFxSet | harmonic envelope、log-spectral distance、谱质心/平坦度、embedding distance（辅助） |
| Articulation | 技法变化是否自然且可区分 | IDMT、GuitarSet、DRGS | 技法分类混淆矩阵、起音/尾音特征、技法条件下的音色距离 |
| Chord & Polyphony | 和弦、扫弦、琴弦叠加是否自然 | GuitarSet、GAPS、DRGS | 多基频/音符错误、音符时序、弦间串扰、和弦整体听感 |
| Musical Context | 混音中是否保持可辨识与动态 | Slakh2100、MedleyDB、DRGS stems | stem-level transcription、分离指标（适用时）、遮蔽与动态表现 |

### 8.2 深度学习模型的定位

可研究以下模型/方法，但一律作为辅助指标：

- PANNs：通用音频事件/乐器识别；
- OpenL3：音频 embedding 与相似性探索；
- CLAP：文本-音频语义对齐，适合粗粒度语义检查；
- CREPE / pYIN / librosa 等：基频估计与音高分析；
- Basic Pitch / 多音高转录模型：音符事件辅助检查。

使用前必须记录模型名称、版本、权重来源、许可证、输入采样率、预处理、推理参数和硬件环境。不同模型 embedding 不可直接跨版本比较；模型输出不能作为唯一 release gate。

### 8.3 统一分析约束

- 参考与候选必须使用相同采样率、声道策略、对齐方式和响度策略；任何重采样/对齐都记录参数。
- 不能只做峰值归一化后比较；同时报告原始电平和响度匹配结果。
- 先按乐器、弦、音区、力度、技法、录音链路分层，再汇总。
- 指标需报告样本数、均值、中位数、分位数、置信区间和失败样本。
- 对齐算法可能掩盖起音/时延问题；报告原始时延和对齐后音色差异两组结果。
- 音色 embedding 只能在同一模型、同一预处理、同一版本下做相对比较。

---

## 9. 自有 DRGS 参考录音计划

开源数据集不能完全控制琴体、琴弦、演奏者、录音链路和力度。商业验收最终必须有 DaishuTuner 自己的授权参考录音。

### 9.1 第一阶段：钢弦木吉他

建议最低覆盖：

- 至少 2 把不同琴体/品牌的钢弦木吉他；
- 至少 2 名演奏者；
- 单弦逐音：覆盖产品支持音域，低/中/高音区均有样本；
- 力度：轻、中、强，定义可复现的演奏说明；
- 技法：指弹、拨片、闷音、泛音、滑音、颤音；
- 和弦：开放和弦、封闭和弦、分解和弦、扫弦；
- 录音：尽可能同步记录近讲麦克风、房间麦克风和可用的独立拾音信号；每条链路独立标识，不混作同一 reference。

### 9.2 第二、三阶段

- 尼龙弦古典吉他：单独建立类别与阈值，不与钢弦共用阈值。
- 电吉他：先录干声 DI，再记录效果器链路；与木吉他分开评测。

### 9.3 授权最低要求

书面授权应明确：演奏者表演权、录音制作者/录音权利、商业软件研发和内部测试、必要的模型训练（如适用）、备份保存、内部评测人员访问、对外展示/宣传是否允许。未明确对外展示授权时，不发布可识别原始音频。

---

## 10. 盲听与主观评测

按研究问题选择方法：

- **ABX**：判断 A/B 是否可辨别，不回答哪一个更像真实吉他。
- **属性评分**：对“真实感、拨弦自然度、衰减自然度、音色偏好”等分别评分，避免把偏好与真实性混为一谈。
- **ITU-R BS.1116-3**：适用于小幅音质劣化的严格主观评估设计。
- **ITU-R BS.1534-3（MUSHRA）**：适用于中等质量差异和多候选比较；按标准要求准备隐藏参考、锚点和校准流程。
- **ISO 226:2023**：等响度级曲线标准，不是吉他音质或真实性标准。

正式测试前需要预注册：研究问题、刺激材料、响度匹配、播放设备/耳机、听音环境、受试者纳入标准、随机化、训练样本、统计方法和排除规则。样本量根据预实验效应量做功效分析，不把固定人数或固定票数写成行业标准。

---

## 11. 版本报告与发布门禁

每次评测至少生成：

\`\`\`text
GAB-REPORT/
├── report.json
├── report.md
├── dataset_snapshot.json
├── environment.json
├── metrics/
│   ├── pitch.csv
│   ├── onset_decay.csv
│   ├── timbre.csv
│   ├── articulation.csv
│   └── chord_polyphony.csv
├── plots/
└── listening/
    └── protocol-and-results.md
\`\`\`

报告状态必须区分：

- \`SYNTHETIC_SELF_TEST\`：只验证工具和算法自洽；
- \`PUBLIC_DATA_RESEARCH\`：使用公开数据集，注明商业/非商业许可池；
- \`COMMERCIAL_CLEARED_REFERENCE\`：使用已确认可用于商业研发的授权参考数据；
- \`REAL_DEVICE_VALIDATION\`：真实目标设备的音频路由、延迟和听感证据。

任何报告不得只输出一个“真实性总分”。必须展示分域结果、样本覆盖、置信区间、失败案例、数据许可池和引擎 commit。

发布门禁至少要求：

1. 数据 manifest、许可证和文件 hash 可追溯；
2. FROZEN-TEST 无训练/调参泄漏；
3. 自动指标没有超过冻结回归阈值；
4. 盲听结果支持对应产品声明；
5. 目标设备验证覆盖实际支持范围；
6. 研究池数据没有混入商业清洁池；
7. 未通过项明确限制发布范围，而不是用综合分掩盖。

---

## 12. 分阶段实施计划与验收

### GAB-00：数据治理与目录准备（P0）

- [ ] 确定本地根目录与磁盘预算。
- [ ] 建立 commercial_cleared / research_only / quarantine 三个隔离区。
- [ ] 建立 dataset/file/provenance/license manifest schema。
- [ ] 建立 SHA-256、文件扫描和音频元数据提取脚本。
- [ ] 明确仓库 ignore 规则，不将数据放入 Git 工作区。

**验收**：空目录初始化成功；manifest schema 校验通过；扫描工具对测试 WAV 生成稳定结果。

### GAB-01：首批数据导入（P0）

- [ ] NSynth 许可核验、下载、hash、导入报告。
- [ ] Slakh2100 许可核验，先导入小型/可控子集。
- [ ] 记录完整数据体积和剩余磁盘空间。
- [ ] 检查 WAV/FLAC、采样率、声道、时长和标注文件。
- [ ] 生成数据集级与文件级 manifest。

**验收**：下载文件 hash 完整；许可状态明确；音频解析无静默失败；可重复执行导入扫描。

### GAB-02：研究数据隔离导入（P1）

- [ ] GuitarSet 进入 research_only。
- [ ] IDMT-SMT-GUITAR 进入 research_only。
- [ ] GAPS 以官方数据许可为准；镜像许可冲突时 HOLD。
- [ ] EGFxSet 许可未确认前不进入正式池。
- [ ] MedleyDB 暂缓。

**验收**：任何研究数据都不能被商业 benchmark runner 默认读取；越权访问应失败并有日志。

### GAB-03：自动化评测扩展（P1）

- [ ] 为当前 \`studio-backend/audio_quality/guitar_quality.py\` 增加 manifest reader。
- [ ] 增加批量 WAV 评测与 JSON/CSV 汇总。
- [ ] 增加多力度、多音区和多技法分层报告。
- [ ] 增加音符/弦/和弦标签对齐检查。
- [ ] 建立多音高与和弦评测的独立模块，不破坏当前单音分析器。
- [ ] 所有算法显式报告输入/输出采样率和对齐参数。

**验收**：同一数据快照和同一 commit 重跑结果一致；坏样本可定位；报告可追溯到文件 hash。

### GAB-04：冻结测试集与自有录音（P1）

- [ ] 完成 DRGS 录音 protocol 和授权模板。
- [ ] 采集钢弦木吉他第一批录音。
- [ ] 按演奏者/session/take 分组切分。
- [ ] 冻结 FROZEN-TEST manifest 与 hash。
- [ ] 建立人工听音样本和随机化编号。

**验收**：参考录音的授权、录音链路、元数据和 hash 齐全；测试集冻结后调参流程不再读取其结果做优化。

### GAB-05：盲听与版本门禁（P1）

- [ ] 预注册 ABX/属性评分或 MUSHRA 测试方案。
- [ ] 完成响度匹配、随机化、隐藏参考与统计分析。
- [ ] 生成引擎版本对照报告。
- [ ] 将 GAB 报告作为 V1.6/W2-02/W2-03 的证据输入。

**验收**：结果可复现；报告明确区分可辨别性、真实性判断和主观偏好；未达到阈值时不宣称音质提升。

---

## 13. 给本地下载执行 AI 的直接提示词

> 你是 DaishuTuner 项目的本地数据集准备执行代理。请严格按照仓库文档 \`docs/评审记录/DaishuTuner-Guitar-Acoustic-Benchmark-GAB-数据与评测体系实施-TaskBook-20261210.md\` 执行。
>
> 你的任务只是在本地准备 GAB 数据，不得修改 Git 仓库源码，不得把任何音频/MIDI/stems/模型权重提交或推送到 Git。
>
> 首先核验数据集官方来源和实际音频许可，分别判断 commercial use、derivatives、redistribution。NSynth 和 Slakh2100 先核验后导入 commercial_cleared 候选区；GuitarSet、IDMT-SMT-GUITAR、GAPS 只能放入 research_only；EGFxSet 在拿到可验证许可文本前保持 HOLD；MedleyDB 暂缓。
>
> 建立隔离目录、manifest、provenance 和 SHA-256 清单。保留原始文件只读，不转码覆盖，不上传第三方云服务。对许可冲突、下载需登录/申请、容量不足或数据包与说明不一致的情况停止并报告，不得猜测。
>
> 最终交付 \`DATASET-IMPORT-REPORT.md\`，列出每个数据集的版本、来源、许可证据、下载结果、文件数、容量、采样率分布、hash 校验、失败样本、隔离路径和未决风险。不得只回复“下载完成”。

---

## 14. 参考标准与技术资料

- ITU-R BS.1116-3：<https://www.itu.int/rec/R-REC-BS.1116-3-201502-I>
- ITU-R BS.1534-3（MUSHRA）：<https://www.itu.int/rec/R-REC-BS.1534-3-201510-I/en>
- ISO 226:2023：<https://www.iso.org/standard/83117.html>
- NSynth：<https://magenta.withgoogle.com/datasets/nsynth>
- Slakh2100：<https://zenodo.org/records/4599666>
- EGFxSet：<https://egfxset.github.io/>
- GuitarSet：<https://zenodo.org/records/1302060>
- IDMT-SMT-GUITAR：<https://zenodo.org/records/7544110>
- GAPS：<https://huggingface.co/datasets/xavriley/GAPS>
- MedleyDB：<https://medleydb.weebly.com/>

---

## 15. 当前状态与裁决

- GAB 体系设计：**已形成文档规范**。
- 本地目录/manifest/下载工具：**待本地执行 AI 实施**。
- 开源数据下载：**未执行**。
- 数据集许可逐包复核：**待执行**。
- DRGS 自有录音：**待规划和授权**。
- 自动化声学评测：已有第一版单音 WAV 分析器；多音/和弦/技法/批量报告待扩展。
- 盲听：**未执行**。
- 商业真实性验收：**未通过/无结论**。

**最终裁决**：先完成 GAB-00 和 GAB-01，再决定是否扩大下载范围。研究数据和商业清洁数据严格隔离。只有在商业授权链、自有参考录音、冻结测试集、自动化指标和受控听音共同形成证据后，才允许对外作出“吉他声音真实性提升”的商业声明。
