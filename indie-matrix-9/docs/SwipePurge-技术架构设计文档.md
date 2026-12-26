# SwipePurge 滑滑清相册（原生 Android 版）技术架构设计文档

> **版本**：v3.2.0 remediation (`versionCode = 32` · SP-01～SP-09 全面收口)  
> **工程路径**：[`native-android/swipe-purge-apk/`](../native-android/swipe-purge-apk/)  
> **CI 门禁**：[`.github/workflows/swipe-purge-android-ci.yml`](../../.github/workflows/swipe-purge-android-ci.yml)  
> **技术栈**：Kotlin `1.9.24` · Jetpack Compose (`BOM 2024.06.00`) · **Room `2.6.1` (v8, `exportSchema = true`, 显式 `@Entity` 索引, 无破坏性兜底, 含 `purge_audit_log`)** · **LiteRT `1.0.1`** + `mobilenet_v3_small.tflite` (CPU XNNPACK) · Media3 Transformer `1.4.1` · ExifInterface `1.3.7` · ML Kit Face `16.1.7` · ML Kit Chinese OCR `16.0.1` · WorkManager `2.9.1`

---

## 一、四级端侧推理漏斗架构

```mermaid
flowchart TD
    UI["Compose UI 层 (MainActivity, OnboardingScreen, SwipeCardDeck, BurstCompareWorkspace, OfflineSearchDialog, TrashAndModals)"]
    VM["状态编排层 (SwipePurgeRootApp)"]
    REPO["持久化层 (MediaIndexRepository / Room v5 BLOB + 队列退避)"]
    T0["Tier 0 · 毫秒确定性层: ExactDuplicateDetector (SHA-256) / MediaStore / ExifInterface"]
    T1["Tier 1 · 轻量视觉特征层: ImageAnalyzer (dHash + 构图美学) / OnDeviceEmbeddingEngine (LiteRT 1024→JL128 Int8 v2)"]
    T2["Tier 2 · 按需精算层: OnDeviceVisionKit (ACCURATE 人脸 ROI+姿态) / ScreenshotShieldClassifier (护盾+过期雷达) / VideoIntelligenceEngine (SP-01/SP-02)"]
    PREF["在线偏好学习层: PreferenceLearner (版本隔离 + L2 质心 + 防过拟合 + 负反馈)"]
    WORK["后台调度层: MediaDeepIndexWorker (SP-04 公平配额/退避/温控) & OnThisDayReminderWorker (SP-05 内联权限)"]
    OS["Android OS (MediaStore, PowerManager, ActivityManager, NotificationManager)"]

    UI --> VM
    VM --> REPO
    VM --> T0
    VM --> T1
    VM --> T2
    VM --> PREF
    VM --> WORK
    T1 --> OS
    T2 --> OS
    WORK --> T1
    WORK --> T2
    WORK --> REPO
    REPO --> DB[(SQLite: swipepurge_media_index.db v5)]
```

---

## 二、SP-03：LiteRT 真实模型契约与确定性稀疏 JL 投影

经 FlatBuffer 二进制解析核实，打包资产 `app/src/main/assets/mobilenet_v3_small.tflite`（`4,117,670` 字节，`Stored` 未压缩）的实际契约为：

| 项目 | 锁定契约值 |
| :--- | :--- |
| 文件 SHA-256 | `bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40` |
| Input Tensor `[0]` | `FLOAT32`，形状 **`[1, 224, 224, 3]`**，NHWC RGB 归一化 `[0, 1]`，无仿射量化（`scale=0, zp=0`） |
| Output Tensor `[0]` | `FLOAT32`，形状 **`[1, 1024]`**，无仿射量化（`scale=0, zp=0`） |
| 降维与量化 | 确定性固定种子稀疏 **Johnson-Lindenstrauss (JL)** 投影 `1024 → 128`（`k=8`，`±1/√8`，种子 `0x535033324A4C3132L`，Double 累加）→ L2 归一化 → Int8 `[-127, 127]` |
| 模型版本标识 | `MODEL_VERSION_LITERT = 2`（彻底作废旧块均值 `v1`），`MODEL_VERSION_FALLBACK = -1` |

- **运行期与 CI 双重门禁**：
  - `OnDeviceEmbeddingEngine.validateModelContract` 严格校验 tensor 数量、类型、形状、字节数与量化参数，并拒绝任何非 1024 维输出、`NaN`/`Infinity`、零范数向量；失败记录 `lastModelFailure` 并安全降级至 Kotlin HSV + 梯度特征。
  - `.github/workflows/swipe-purge-android-ci.yml` 在干净 Runner 上用 Python FlatBuffer 解析器强校验 SHA-256、magic `TFL3`、输入/输出 shape 与类型以及 APK 内 `ZIP_STORED` 未压缩状态。
  - **版本隔离**：`ImageAnalyzer.areBurstSimilar`、`PreferenceLearner.recommendSimilarJunk` 与 `findVisuallySimilar` 严格要求 `embeddingVer ∈ {2, -1}` 且双方版本完全一致。

---

## 三、SP-01 & SP-02：视频逐帧有效性掩码与反链式聚类

- **SP-02 逐帧有效性 (`validFrameMask`)**：
  - 在时长 `10% / 50% / 90%` 处采样，解码失败帧保留 `NaN` / `0L` 且对应位保持 `0`（绝不伪造默认亮度或零哈希）。
  - 记录显式 `videoFrameError`（`ZERO_DURATION` / `DECODE_FAILED` / `INSUFFICIENT_FRAMES` / `PERMISSION_DENIED` / `MEDIA_ERROR`）。
  - 仅在双方对齐有效且非退化（`countOneBits() ∈ 1..63`）帧数 `≥ 2` 时参与健康评估与相似性计算；证据不足一律返回不确定。
- **SP-01 确定性反链式聚类 (`VideoIntelligenceEngine.groupVisualDuplicateVideos`)**：
  - 彻底移除 Union-Find 传递闭包，改为按 `id` 字典序规范化后的 **Complete-Linkage**（新成员必须与组内**所有**既有成员达标才允许入组），消除扫描顺序漂移与 `A~B~C` 链式串组。
  - 拆分两级置信度：
    - **确认重复 (`videoDupGroupId`)**：时长差 `≤ 4%` 且对齐有效均距 `≤ 6.0`，通过 `pickCanonicalVideo` 保护原件后仅将非主副本纳入建议清理；
    - **相似候选 (`videoDupCandidateGroupId`)**：时长差 `≤ 8%` 且均距 `≤ 10.0`，仅提示人工复核，**永不进入一键批量清理**。
  - 每条记录附可追溯 `videoDupConfidence` 证据文本（有效帧数、平均汉明距离、时长差百分比）。

---

## 四、SP-04：Room v5 (`MIGRATION_4_5`) 与公平可恢复深度索引

表名：`media_index`（`version = 5`），v4→v5 新增列：

| 字段 | 类型 | 说明 |
| :--- | :--- | :--- |
| `validFrameMask` | `INTEGER DEFAULT 0` | 3-bit 采样帧有效掩码（SP-02） |
| `videoFrameError` | `TEXT DEFAULT ''` | 显式视频抽帧异常码（SP-02） |
| `deepIndexStatus` | `TEXT DEFAULT 'PENDING'` | `PENDING` / `DONE` / `FAILED` / `SKIPPED` |
| `deepIndexFailCount` | `INTEGER DEFAULT 0` | 单项连续失败次数 |
| `deepIndexRetryAfterMs` | `INTEGER DEFAULT 0` | 指数退避截止时间戳 |
| `lastModelFailure` | `TEXT DEFAULT ''` | 模型/解码失败诊断摘要（截断 200 字） |

- `MIGRATION_4_5` 同时自动将历史 `embeddingVer = 1`（旧块均值向量）重置为待重算，并将历史全零视频哈希重置为待重抽帧；创建复合索引 `idx_media_deep_queue(isSandbox, mediaType, deepIndexStatus, deepIndexRetryAfterMs)`。
- **`DeepIndexSchedulerPolicy`**：指数退避 `15min × 2^(fail-1)`（上限 24h），达到 `MAX_RETRY_ATTEMPTS = 3` 转 `FAILED` 隔离不饿死队列；每批 24 项预留 `minVideoShare = 8` 公平配额，空闲预算自动让渡。
- **准确完成语义**：温控过热 / 内存 `< 300 MB` 或仍有到期未处理项时返回 `Result.retry()`，绝不把单批成功或温控中断误标为“全库已完成”。

---

## 五、SP-05：独立 Android CI 与权限审计

- `OnThisDayReminderWorker` 在 `notify()` 调用处内联 `POST_NOTIFICATIONS` 运行时检查与 `SecurityException` 捕获，零 `@SuppressLint` 通过 `:app:lintRelease`。
- 独立工作流 `.github/workflows/swipe-purge-android-ci.yml` 覆盖 `assembleDebug`、`testDebugUnitTest`（**28+ 项单测**）、`lintRelease`、合并 Manifest 零网络权限审计、TFLite FlatBuffer 契约/SHA-256 校验、APK 内未压缩校验及报告归档。

---

## 六、SP-06～SP-09：数据保护、OCR 三态、权限状态机与评测门禁

- **SP-06 Room v7 无损迁移与完整 schema 导出**：
  - KSP 配置 `room.schemaLocation = "$projectDir/schemas"`，保留历史 `6.json` 并导出纳入版本控制：`app/schemas/com.indiematrix.swipepurge.data.MediaIndexDatabase/7.json`。
  - 在 `MediaIndexEntity` 上显式声明 3 个索引（`idx_media_size_head` / `idx_media_emb_ver` / `idx_media_deep_queue`）以消除 Room `onValidateSchema` 漂移；彻底移除 `.fallbackToDestructiveMigration()`；全部迁移 SQL 收口至 `MediaIndexMigrations`。
  - CI 对 `v1→v7`、`v4→v7`（main 基线无索引版）、`v6→v7`（直接自 `6.json` 建表）三条路径执行真实 SQLite `TableInfo` 全量等价性校验（列名、affinity、`notNull`、主键顺序、`PRAGMA index_list/index_info` 及 `identity_hash`）。
- **SP-04 R-01/R-02 游标生命周期、高水位增量追赶与安全缓存合并**：
  - `MediaIndexRepository.mergeWithCache` 默认 `allowPruneImages = false, allowPruneVideos = false`；仅当 `MediaIndexMigrations.shouldPruneCollection(isFullPermission, hasMore, queryFailed)` 为 `true` 时允许清理对应类型过期缓存。
  - `deep_index_cursor`（Room v7）绑定 `permissionScope`（`FULL`/`PARTIAL`/`NONE`）、`scanGeneration`、高水位边界（`highWaterDateAddedSec`/`highWaterMediaId`）、增量追赶游标与 `lastFullPassCompletedAtMs`；授权变化或部分授权重选自动开新代次，`FULL` 完成态以高水位为下界多页增量追赶（替代固定 40/20 条 head scan），7 天周期兜底回扫历史补录文件。
  - `MediaIndexRepository.commitScannedPage` 在 Room `withTransaction` 内用 `INSERT OR IGNORE` 与 `upsertCursor` 原子提交，避免崩溃导致游标越过未持久化项；退避期满通过 `DeepIndexScheduler.scheduleBackoffWakeup` 按 15/30/60 分钟唤醒。
- **SP-07 OCR 三态保护性降级、手动加锁与集中批量防线**：
  - `OnDeviceVisionKit.recognizeScreenshotTextDetailed` 显式区分成功空文本与识别失败；`ScreenshotShieldClassifier.evaluateScreenshot` 输出 6 态（`PROTECTED` / `DISPOSABLE_EXPIRED` / `DISPOSABLE_ACTIVE` / `CLEAR_NORMAL` / `UNKNOWN_UNCERTAIN` / `OCR_FAILED`）。
  - `batchMoveCandidatesToTrash` 内部统一调用纯 Kotlin `filterSafeBatchTrashCandidates`，作为最后一道集中防线拦截受保护、手动锁定及不确定/失败截屏，并向用户反馈跳过数量；偏好学习同步排除上述项目。
- **SP-08 Android 7–14+ 七态媒体权限模型**：
  - `evaluateGalleryPermissionState` 精确建模 7 态（新增 `FULL_IMAGES_PARTIAL_VIDEOS` / `FULL_VIDEOS_PARTIAL_IMAGES`），显式分离 `imageScope` / `videoScope` 读取能力；`decideResumePermissionAction` 在 `ON_RESUME` 从后台返回时，即使授权布尔值未变，只要处于 `hasPartialVisual` 状态仍主动重置游标并刷新可见媒体集合（R-05 P2），撤销全部权限时安全切回沙盒演示。
- **SP-09 冻结评测契约与真机/数据集验收工具链**：
  - [`eval/eval_contract.json`](../native-android/swipe-purge-apk/eval/eval_contract.json) 与 [`eval/run_eval.py`](../native-android/swipe-purge-apk/eval/run_eval.py) 冻结模型契约、零 PII 治理规则、`content_deidentification` 独立审计门禁（R-07）、逐样本文件存在性/路径安全/符号链接拦截与 SHA-256 校验（R-08）、`manifest_sha256` 绑定、`expected_git_commit` 强校验（R-06）、`tune/test` 分割、分类样本量下限、`sample_id` 一一对应及溯源字段；CI 执行含 16 项自检（1 正例 + 15 负例）的 `--self-check`。
  - [`eval/build_manifest.py`](../native-android/swipe-purge-apk/eval/build_manifest.py) 明确区分 `--sanitize-filenames-from`（仅文件名匿名化，不脱敏媒体内容）与 `--content-audit-file`（独立内容脱敏验收证明），默认置 `PENDING_MANUAL_CONTENT_AUDIT`；[`eval/device_validation.sh`](../native-android/swipe-purge-apk/eval/device_validation.sh) 与 [`eval/DEVICE_VALIDATION_CHECKLIST.md`](../native-android/swipe-purge-apk/eval/DEVICE_VALIDATION_CHECKLIST.md) 提供真机预检、权限审计、Room v7 检查与性能/温控快照采集。

## 七、待完成验证项（诚实边界）

- **`PENDING_DEVICE_VALIDATION`**：真机上 MobileNetV3-Small 推理耗时/温升/内存峰值、`MediaMetadataRetriever` 异常视频实测、Android 13/14 权限撤销与回收站恢复流程。
- **`PENDING_DATASET_VALIDATION`**：向 `eval/run_eval.py --dataset-dir` 接入脱敏真实媒体样本包与真机导出结果后完成最终 SP-09 阈值验收。

## 八、v4.0 第一性原理架构增量（经 `/local-mumo` 三实验室评审确认，Session `47248716`）

- **状态解耦与单飞批处理 (`model/SwipePurgeStateReducer.kt`)**：
  - 抽离纯 Kotlin `SwipePurgeQueueSelector`（统一驱动 `WEEKLY_INBOX` / `SOURCE_TRIAGE` 与既有筛选队列）及 `PurgeBatchCoordinator`（`correlationId` 单飞防重，防止旋转/连点重复发起 `createTrashRequest`）。
- **App 来源目录分诊 (`engine/MediaSourceClassifier.kt`)**：
  - 纯 Kotlin 只读分类器（`CAMERA` 优先保护，微信/QQ/小红书/抖音/截屏/录屏/下载/其他，未知不猜文件名）；基于 API 29+ `VOLUME_NAME` 区分内置与可移除 SD 卡体积。
- **Room v8 诚实回收站账本 (`data/MediaIndexDatabase.kt`, `ui/components/PurgeAuditDialog.kt`)**：
  - 新增 `purge_audit_log` 表与两个显式索引（`idx_audit_created_at` / `idx_audit_correlation`），导出 `8.json`（保留 `6.json`/`7.json`），CI 执行 `v1→v8` / `v4→v8` / `v6→v8` / `v7→v8` 四路径完整 `TableInfo` 等价性校验。
  - 严格区分 `requestedBytes` 与 `confirmedTrashedBytes`（`SAFE_TRASH_30D` 明确标注清空系统回收站后释放，绝不虚标「已释放」）；导出仅含目录分类统计的无 PII 本地 JSON。
- **白名单 JPEG 动态照片静态化 (`engine/MotionPhotoStripper.kt`)**：
  - 严格 fail-closed：仅 JPEG `FF D8` + 结构化段遍历 + Google MotionPhoto v1 / MicroVideo v1 白名单 + EOI/`ftyp` 校验 + 零重编码保留 EXIF/ICC/MakerNotes + 清除动态 XMP 标记并自检幂等；`IS_PENDING` 两阶段副本写入与 `StatFs` 护栏；API `< 30` 严格仅导出副本、不动原片；UI 默认关闭实验开关。
- **明确硬砍（不纳入 v4.0）**：MobileCLIP/SigLIP 双塔（守住 `< 50 MB` APK 红线与 SP-09 基线）、HEVC 编码与自动精华裁剪、全分辨率前瞻预解码、多播放器卡片轮播、Glance 小组件与 Diff Loupe。
