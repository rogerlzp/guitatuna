# SwipePurge 滑滑清相册（原生 Android 版）技术架构设计文档

> **版本**：v3.2.0 remediation (`versionCode = 32` · SP-01～SP-09 全面收口)  
> **工程路径**：[`native-android/swipe-purge-apk/`](../native-android/swipe-purge-apk/)  
> **CI 门禁**：[`.github/workflows/swipe-purge-android-ci.yml`](../../.github/workflows/swipe-purge-android-ci.yml)  
> **技术栈**：Kotlin `1.9.24` · Jetpack Compose (`BOM 2024.06.00`) · **Room `2.6.1` (v6, `exportSchema = true`, 无破坏性兜底)** · **LiteRT `1.0.1`** + `mobilenet_v3_small.tflite` (CPU XNNPACK) · Media3 Transformer `1.4.1` · ExifInterface `1.3.7` · ML Kit Face `16.1.7` · ML Kit Chinese OCR `16.0.1` · WorkManager `2.9.1`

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

- **SP-06 Room v6 无损迁移与 schema 导出**：
  - KSP 配置 `room.schemaLocation = "$projectDir/schemas"`，导出并纳入版本控制：`app/schemas/com.indiematrix.swipepurge.data.MediaIndexDatabase/6.json`。
  - 彻底移除 `.fallbackToDestructiveMigration()`；全部迁移 SQL 收口至 `MediaIndexMigrations`，CI 用真实 `sqlite3` 从 `v1` 依次执行 `MIGRATION_1_2 → MIGRATION_5_6` 并核验列集与 `6.json` 完全一致且用户 `KEPT`/`FAVORITE`/`TRASHED` 决策完好。
- **SP-04 P1/P2 安全缓存合并与精准退避唤醒**：
  - `MediaIndexRepository.mergeWithCache` 默认 `allowPruneImages = false, allowPruneVideos = false`；仅当 `MediaIndexMigrations.shouldPruneCollection(isFullPermission, hasMore, queryFailed)` 为 `true` 时允许清理对应类型过期缓存。
  - 新增 `deep_index_cursor` 表保存图片/视频独立 `DATE_ADDED DESC, _ID DESC` keyset 游标；`MediaDeepIndexWorker` 永不触发 stale 删除，退避期满通过 `DeepIndexScheduler.scheduleBackoffWakeup` 按 15/30/60 分钟唤醒，不再受 24 小时周期任务拖延。
- **SP-07 OCR 三态保护性降级与用户手动加锁**：
  - `OnDeviceVisionKit.recognizeScreenshotTextDetailed` 显式区分成功空文本与识别失败；`ScreenshotShieldClassifier.evaluateScreenshot` 输出 6 态（`PROTECTED` / `DISPOSABLE_EXPIRED` / `DISPOSABLE_ACTIVE` / `CLEAR_NORMAL` / `UNKNOWN_UNCERTAIN` / `OCR_FAILED`）。
  - 不确定/失败/未分析截屏与手动加锁（`userProtectionOverride = 1`）一律从批量清理与偏好学习推荐中剔除；手动覆盖在重扫与元数据变化后依然保留。
- **SP-08 Android 7–14+ 五态媒体权限模型**：
  - `evaluateGalleryPermissionState` 精确建模 `FULL_ALL` / `IMAGES_ONLY` / `VIDEOS_ONLY` / `PARTIAL_USER_SELECTED` / `NONE`，并在 `ON_RESUME` 生命周期自动重检刷新。
- **SP-09 冻结评测契约与离线脚本**：
  - [`eval/eval_contract.json`](../native-android/swipe-purge-apk/eval/eval_contract.json) 与 [`eval/run_eval.py`](../native-android/swipe-purge-apk/eval/run_eval.py) 冻结模型契约、零 PII 治理规则、分集规范与阈值门禁；CI 执行 `--self-check`。

## 七、待完成验证项（诚实边界）

- **`PENDING_DEVICE_VALIDATION`**：真机上 MobileNetV3-Small 推理耗时/温升/内存峰值、`MediaMetadataRetriever` 异常视频实测、Android 13/14 权限撤销与回收站恢复流程。
- **`PENDING_DATASET_VALIDATION`**：向 `eval/run_eval.py --dataset-dir` 接入脱敏真实媒体样本包与真机导出结果后完成最终 SP-09 阈值验收。
