# SwipePurge 滑滑清相册（原生 Android 版）技术架构设计文档

> **版本**：v3.2.0 (`versionCode = 32`) · Wave A + Wave B 端侧 AI 完全体  
> **工程路径**：[`native-android/swipe-purge-apk/`](../native-android/swipe-purge-apk/)  
> **技术栈**：Kotlin `1.9.24` · Jetpack Compose (`BOM 2024.06.00`) · Room `2.6.1` (KSP) · **LiteRT `1.0.1`** + `mobilenet_v3_small.tflite` (CPU XNNPACK) · Media3 Transformer `1.4.1` · ExifInterface `1.3.7` · ML Kit Face `16.1.7` · ML Kit Chinese OCR `16.0.1` · WorkManager `2.9.1`

---

## 一、四级端侧推理漏斗架构

```mermaid
flowchart TD
    UI["Compose UI 层 (MainActivity, OnboardingScreen, SwipeCardDeck, BurstCompareWorkspace, OfflineSearchDialog, TrashAndModals)"]
    VM["状态编排层 (SwipePurgeRootApp)"]
    REPO["持久化层 (MediaIndexRepository / Room v4 BLOB)"]
    T0["Tier 0 · 毫秒确定性层: ExactDuplicateDetector (SHA-256) / MediaStore / ExifInterface"]
    T1["Tier 1 · 轻量视觉特征层: ImageAnalyzer (dHash + 构图美学) / OnDeviceEmbeddingEngine (LiteRT 128d Int8)"]
    T2["Tier 2 · 按需精算层: OnDeviceVisionKit (ACCURATE 人脸 ROI+姿态) / ScreenshotShieldClassifier (护盾+过期雷达) / VideoIntelligenceEngine (3帧)"]
    PREF["在线偏好学习层: PreferenceLearner (L2 质心 + 防过拟合 + 负反馈)"]
    WORK["后台调度层: MediaDeepIndexWorker (充电/温控/内存护栏) & OnThisDayReminderWorker"]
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
    REPO --> DB[(SQLite: swipepurge_media_index.db v4)]
```

---

## 二、核心包结构（v3.2.0）

```text
com.indiematrix.swipepurge/
├── MainActivity.kt                         # Compose 根宿主、API 34 三态权限、偏好建议栏、离线搜索入口
├── model/PhotoModels.kt                    # PhotoItem, Int8Embedding(值相等封装), FilterMode(7), PurgeMode
├── data/MediaIndexDatabase.kt              # Room v4 Entity/Dao/MIGRATION_1_2/2_3/3_4 & BLOB embedding
├── engine/
│   ├── MediaStoreScanner.kt                # 双表扫描、EXIF 旋转矫正、3张预加载、33项高仿真沙盒
│   ├── ExactDuplicateDetector.kt           # 三段式 SHA-256 精确去重
│   ├── OnDeviceEmbeddingEngine.kt          # LiteRT 1.0.1 MobileNetV3-Small 零拷贝推理 + 128d Int8 量化 + HSV 降级
│   ├── VideoCompressor.kt                  # Media3 Transformer 1.4.1 离线视频瘦身（H.264 + IS_PENDING）
│   ├── VideoIntelligenceEngine.kt          # 视频 10%/50%/90% 三帧健康诊断 + 跨重编码视觉重复聚类
│   ├── ImageAnalyzer.kt                    # 反链式星形/Medoid 聚类、ROI 锐度、三分法美学分、四阶段增量管线
│   ├── OnDeviceVisionKit.kt                # ML Kit ACCURATE 人脸(全员最低睁眼+脸域锐度+姿态) & 中文 OCR
│   ├── ScreenshotShieldClassifier.kt       # 护盾优先分类器 + 过期短命截屏雷达 (classifyDisposable)
│   └── PreferenceLearner.kt                # 「删≥3张找同类」质心偏好学习 + 离线以图搜相似 (findVisuallySimilar)
├── reminder/
│   ├── OnThisDayReminderWorker.kt          # 每日「历史上的今天」纯离线本地通知
│   └── MediaDeepIndexWorker.kt             # 充电空闲 LiteRT 向量与视频抽帧后台深度索引器
└── ui/components/
    ├── OnboardingScreen.kt                 # 极简单屏欢迎页
    ├── SwipeCardDeck.kt                    # 克制徽章、前瞻预加载、视频瘦身按钮
    ├── BurstCompareWorkspace.kt            # ExactDuplicateWorkspace + BurstCompareWorkspace
    └── TrashAndModals.kt                   # 安全回收站、缩放灯箱、VideoCompressDialog、AboutAndSupportDialog、OfflineSearchDialog
```

---

## 三、Room v4 Schema 与无损迁移 (`MIGRATION_3_4`)

新增列（表名 `media_index`，`version = 4`）：

| 字段 | 类型 | 说明 |
| :--- | :--- | :--- |
| `aestheticScore` | `REAL DEFAULT -1.0` | 非人像构图美学分 |
| `ocrText` | `TEXT DEFAULT ''` | 截屏 OCR 文本缓存（截断至 4KB，供本地检索） |
| `isDisposableExpired` / `disposableReason` | `INT` / `TEXT` | 过期短命截屏标记与人话依据 |
| `videoHash0` / `videoHash1` / `videoHash2` | `INTEGER DEFAULT 0` | 视频 10%/50%/90% 三帧 `dHash64` |
| `isAccidentalClip` / `accidentalReason` / `videoAnalyzed` | `INT` / `TEXT` / `INT` | 误录检测标记、原因与抽帧完成标记 |
| `embeddingBlob` | `BLOB DEFAULT NULL` | 128 字节 L2 归一化 Int8 视觉向量 |
| `embeddingVer` | `INTEGER DEFAULT 0` | `1` = LiteRT MobileNetV3，`-1` = HSV 降级/沙盒，`0` = 待计算 |

- 索引：`idx_media_size_head(sizeBytes, headHashHex)`（v3）与 **`idx_media_emb_ver(analyzed, embeddingVer)`**（v4）。
- 128 字节 × 10,000 张 ≈ **1.28 MB** 磁盘/内存开销，全库 Int32 点积扫描 `< 10 ms`，无需引入 sqlite-vec 等重型原生扩展。

---

## 四、核心算法细节与阈值

1. **LiteRT MobileNetV3-Small 零拷贝与量化 (`OnDeviceEmbeddingEngine`)**
   - Gradle 配置 `androidResources { noCompress += "tflite" }`，通过 `FileChannel.map(READ_ONLY)` 零拷贝加载 `assets/mobilenet_v3_small.tflite`（`3.9 MB`，`TFL3`）。
   - CPU XNNPACK 双线程推理（禁用 GPU Delegate 避免中低端机发热/崩溃）；RGB 归一化至 `[0.0, 1.0]`。
   - 输出向量经确定性块均值压至 128 维，L2 归一化后量化为 `Int8 [-127, 127]`；余弦相似度使用纯整数 `Int32` 点积。
2. **反链式星形 / Medoid 连拍聚类 (`ImageAnalyzer.clusterSimilarBursts`)**
   - 移除旧版「同月相邻 8 张」松散传递条件，严格要求 `|Δt| ≤ 15 min`、单组上限 `12`。
   - 混合相似判定 `areBurstSimilar`：双向量均就绪时 `(H ≤ 10 ∧ cos ≥ 0.80) ∨ (cos ≥ 0.90 ∧ H ≤ 18)`；无向量时退化为 `H ≤ 10`。
   - 贪心入组要求同时匹配锚点与 `≥ 75%` 现有成员（簇规模 `≤ 4` 要求 `100%` complete-linkage），收尾重算 Medoid 并踢除离群点。
3. **人像连拍评分（`OnDeviceVisionKit` + `ImageAnalyzer.computeFaceScore`）**
   - 仅连拍组启用 `PERFORMANCE_MODE_ACCURATE` + `LANDMARK_MODE_ALL`。
   - 全员最低睁眼 $e^* = \min_i \min(p_L^i, p_R^i)$；人脸框外扩 10% ROI 计算局部拉普拉斯锐度 `faceSharp`。
   - 公式：$\text{score} = \text{clip}(100(0.42 e^* + 0.18 s + 0.25 \frac{\text{faceSharp}}{100} + 0.15 \frac{q}{100}) - 32\cdot[e^* < 0.50] - \text{posePen}, 0, 100)$。
4. **非人像构图美学分 (`computeAestheticFromLumaAndSat`)**
   - 三分法梯度质心距离（`0.40`）+ 饱和度层次与均值均衡（`0.35`）+ 中心/边缘能量分离度（`0.25`）。
5. **过期短命截屏雷达 (`ScreenshotShieldClassifier.classifyDisposable`)**
   - 严格先执行 `classify()` 护盾，命中敏感文档立即返回空。
   - 匹配 6 大短命类别，综合过期词、文本日期（`+48h`）及拍摄天数（超短命码 `≥ 7 天`）判定并输出人话原因。
6. **视频三帧健康与视觉重复 (`VideoIntelligenceEngine`)**
   - 抽 `10%/50%/90%` 关键帧：≥2 帧平均亮度 `< 16` 判口袋误录；全帧锐度 `< 12` 且时长 `≤ 35s` 判全程模糊；暗场几乎静止且 `≥ 6s` 判误触。
   - 跨重编码视觉重复：时长误差 `≤ 6%` 且三帧平均汉明距离 `≤ 8`。
7. **端侧在线偏好学习 (`PreferenceLearner`)**
   - 需 `≥ 3` 张非受保护 `TRASHED` 向量且具备跨组或跨 1 小时多样性；
   - 候选满足 `cosJunk ≥ 0.84`、`maxCosKeep < 0.86` 且 `cosJunk - maxCosKeep ≥ 0.06`。
8. **充电空闲索引器 (`MediaDeepIndexWorker`)**
   - `NetworkType.NOT_REQUIRED` + `requiresCharging = true` + `requiresBatteryNotLow = true`。
   - 每批前检查 `availMem ≥ 300 MB` 与 API 29+ `currentThermalStatus < THERMAL_STATUS_MODERATE`；结束时 `finally` 释放 LiteRT `Interpreter`。

---

## 五、包体预算、权限与构建校验

- **零网络红线**：`AndroidManifest.xml` 保持 `tools:node="remove"` 剔除 `INTERNET` 与 `ACCESS_NETWORK_STATE`。
- **ABI 瘦身**：仅打包 `arm64-v8a`，结合单一 `LiteRT 1.0.1` + `3.9 MB` 模型，目标体积 `< 50 MB`。
- **单元测试（`ImageAnalyzerTest`）**：共 **19 项**纯 Kotlin 单测，覆盖反链式漂移防护、跨角度向量救援、脸域锐度与姿态/单人闭眼惩罚、三分法构图评分、过期短命雷达与护盾优先级、视频误录与跨重编码重复、Int8 量化余弦保真度及偏好学习防过拟合护栏。
