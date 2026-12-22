# 袋鼠调音（DaishuTuner `4.3.0-rc1`）技术架构与验证文档

**更新日期：** 2026-12-22  
**代码基线：** `com.daishu.tuner` · `versionCode 19` · `versionName 4.3.0-rc1`  
**平台合规：** `compileSdk 36` / `targetSdk 36` / `minSdk 24` / `NDK 28.2.13676358`（16 KB ELF 页对齐）/ Release **零 `android.permission.INTERNET`**、**零 `com.android.vending.BILLING`**  
**承接文档：** [`DAISHU-TUNER-4.2-TECHNICAL-ARCHITECTURE.md`](./DAISHU-TUNER-4.2-TECHNICAL-ARCHITECTURE.md)

---

## 一、`4.3.0-rc1` 架构演进总览

```mermaid
flowchart TB
    subgraph UI["UI 交互与解耦层"]
        SD["SongDetailScreen (~2,368 行)\n视图编排与麦克风回调"]
        SDC["SongDetailComponents\nAuto-Capo 横幅 / RMS 波形复盘条 / 抽屉 / 校准弹窗"]
        PF["ProfileScreen\n.daishu 导出与 OpenDocument 恢复"]
    end

    subgraph CORE["纯 Kotlin / Java 核心引擎 (零 UI 依赖)"]
        IMP["OnDeviceTabFileImporter\nGP7/8 score.gpif · GP3-5 · MusicXML/MXL\n无损多声部合并 · 256 小节上限"]
        CAPO["AdaptiveArrangementEngine\nrecommendBeginnerCapoSimplification"]
        CTRL["SongPracticeController\n错拍 2 小节窗口 / 3-streak 渐快 / 流式 RMS 包络"]
        BAK["DaishuOfflineBackupManager\n.daishu ZIP + SHA-256 清单 + 私有态净化"]
        POST["ChordDetectorEngine + ChordConfidenceCalibrator\n候选集掩码 Softmax (0.72 DSP + 0.28 P_CNN)"]
        MASK["ScoreInformedSustainMasker\n指数衰减余振掩蔽 (τ_low=1400ms / τ_high=850ms)"]
    end

    SD --> SDC
    SD --> CTRL
    SD --> POST
    SD --> MASK
    SDC --> CAPO
    PF --> BAK
    IMP --> CAPO
```

---

## 二、GP7/GP8 解析、多声部无损合并与 256 小节解锁

- **统一安全解压管道（`OnDeviceTabFileImporter.kt`）**：
  - 复用 `extractSafeZipEntries`（硬上限 `8 MB` 输入、`≤ 32` ZIP 条目、`≤ 8 MB` 总解压字节，拒绝 `..` / `/` / `\` 防 ZipSlip）；
  - 显式拦截 `.gpx` 私有格式（`BCFZ` / `BCFS`魔数），抛出 `UNSUPPORTED_GPX_BCFZ`；
  - 检测归档含 `Content/score.gpif`（或任意 `.gpif`）时走 `parseGpifXml`（`parserVersion = "gpif-kt-v1"`，XXE 禁用 DTD/外部实体），否则走 MXL `META-INF/container.xml`。
- **多声部无损归并（`parseMusicXml` & `parseGpifXml`）**：
  - 删除旧版丢弃跨声部音符的 `overlaps` 分支，按拍点（`±0.02` 拍容差）合并不同弦音符；
  - 仅在同拍点同弦异品冲突或 `<backup>` 回退越界 `< 1.0` 拍时输出 `MUSICXML_MULTI_VOICE_CONFLICT` / `GPIF_MULTI_VOICE_CONFLICT`，触发 `ScoreTrustPolicy` fail-closed（`NEEDS_REVIEW`）；
  - 小节上限 `MAX_SCORE_BARS` 由 `64` 扩展至 `256`。

---

## 三、候选集条件后验融合与指弹余振掩蔽

### 1. GuitarSet 离线基准实测（`tools/evaluate_candidate_posterior.py`）

划分：`player_group_split_v1`（`val = player_04` 拟合 PAVA 等渗校准曲线，`holdout = player_05` 全盲评测；包含 `clean` 与 `RIR + 高通外放 EQ + -10 dB 串音` 分层，`n = 1,772`，平均候选三和弦数 `3.99`）：

| 方案 | Holdout `player_05` Top-1 准确率 | 备注 |
|---|---:|---|
| 无约束 26 类 `GCNN2` | **`34.03%`** | 无曲内候选先验 |
| 曲内候选集纯 DSP 模板 | **`51.30%`** | 相同候选约束下对比基线 |
| **曲内候选集 `0.72 * DSP + 0.28 * P_CNN(c\|x,M)`** | **`53.39%`** | **相对纯 DSP `+2.09%`，相对无约束 `+19.36%`** |

融合分数经 `player_04` 分层 PAVA 校准后，在未见过的 `holdout_player_05` 上：
- **ECE**：`0.0648 → 0.0424`（下降 **`34.6%`**）；
- **Brier**：`0.2093 → 0.2080`；
- **平均预测概率 vs 实测准确率**：`0.5642 → 0.5432` vs **`0.5339`**。

已向后兼容追加至 `android-app/app/src/main/assets/models/chord_calibration_v1.json`（新增 `"candidate_restricted_fusion"` 节，`2,320` 字节）。

> **诚实边界声明**：因当前环境未连接物理 Android 真机（无 `adb`），以上声学指标均为 GuitarSet 离线划分与 JVM 单元测试结果，**未伪造任何真机声学数据**。真机 `S1/S2/S3` 及 30 分钟零 XRun 签收报告仍需在实体手机通过 App 内 `AcousticFieldSignOffEngine` 导出。

### 2. 指弹余振掩蔽模型（`ScoreInformedSustainMasker.java`）

- 维护 `38` 个精确频点（MIDI `39..76`）的衰减包络状态 `ringingSalience[i]`：
  - 低音弦（`MIDI <= 50`）时间常数 $\tau = 1400\text{ ms}$，高音弦 $\tau = 850\text{ ms}$；
  - 对 `prevSustainingMidis` 及其八度泛音扣减 `0.80`（非目标音）或 `0.45`（同音持续）预测余振能量（保留至少 `15%` 残差防止过度抹平）；
  - 当新帧能量 $> 1.28 \times \text{predictedRing}$ 时识别为真实二次复拨并原样放行。

---

## 四、`SongDetailScreen` 解耦与 `.daishu` 离线换机备份安全模型

- **解耦结果**：
  - 纯逻辑移入 `SongPracticeController.kt`（错拍 2 小节窗口选优、3-streak 渐快状态机、4 KB 分块流式 WAV RMS 包络、`extractBarExpectedMidis`）；
  - UI 组件移入 `SongDetailComponents.kt`（`SongDetailAutoCapoBanner`、`PracticeTakeReplayBar`、`SongDetailAdvancedDrawer`、`SongDetailCalibDialog`、`SongDetailHeaderActionPills`、`SongDetailTrustCard`、`SongDetailHighwaySection`）；
  - `SongDetailScreen.kt` 由 `2,693` 行降至 `2,368` 行，彻底消除 JVM 64 KB 单方法字节码溢出风险。
- **`.daishu` 归档安全不变量（`DaishuOfflineBackupManager.kt`）**：
  - 魔数 `DAISHU_BACKUP_V1` + 格式版本 `1` + 硬限制（归档 `≤ 32 MB`、条目 `≤ 64`、总解压 `≤ 48 MB`、最多 `5` 条最新实琴 WAV / `20 MB` 预算）；
  - 白名单校验仅放行 4 个核心 JSON 与 `recordings/practice_mic/[A-Za-z0-9_.-]+\.(json|wav)`，拒绝 ZipSlip 与未列入 `manifest.json` 的任何条目；
  - 落盘前完成全量 SHA-256 + 长度 + schema 校验，篡改场景零部分写入；恢复 `user_imported_songs.json` 时强制覆写 `is_private_import = true`，防止伪造公开曲目。

---

## 五、验证矩阵与签名构建产物

| 检查项 | 实测结果 |
|---|---|
| `testDebugUnitTest` | **`161 / 161`** 通过（0 失败 / 0 错误 / 0 跳过） |
| `testReleaseUnitTest` | **`161 / 161`** 通过（0 失败 / 0 错误 / 0 跳过） |
| `lintRelease` | **`0 errors, 0 warnings`**（`No issues found.`） |
| 签名 APK（`app-release.apk`） | `10,872,680` 字节；SHA-256 `b32d4ebf1e5501559fd00fe3a6e3669c6672cb52bb2ad25153613e66a6fb897e`；`zipalign -c -P 16 4` OK；`apksigner` v2 通过（`versionCode=19`, `versionName=4.3.0-rc1`, `targetSdkVersion=36`） |
| 签名 AAB（`app-release.aab`） | `11,090,002` 字节；SHA-256 `65342fa3154fc3ffcd4ea801a6084a4b829f73ade86cda81a76e30f1d52604ec`；`jarsigner -verify` 通过 |
| Manifest & 资源合规 | **零 `android.permission.INTERNET`**、**零 `com.android.vending.BILLING`**；`chord_verifier_v1.gcnn`、`chord_verifier_v2.gcnn`、`chord_calibration_v1.json`（`2,320` B）、`privacy_policy.html` 齐全 |
| 64 位 ELF 16 KB 对齐 | 全部 8 个 64 位 `.so`（`arm64-v8a` / `x86_64`：`libc++_shared.so`、`libguitar_engine.so`、`libguitatuna_dsp.so`、`liboboe.so`）均满足 `PT_LOAD p_align=0x4000` **PASS** |
