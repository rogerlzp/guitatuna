# 袋鼠调音（Daishu Tuner）v1.0 冻结版技术与产品方案

- 版本：v1.0（冻结基线）
- 日期：2026-12-07
- 包名（`applicationId`）：`com.daishu.tuner`（内部代码命名空间暂保留 `com.guitatuna.app` 以兼容既有 JNI 符号，外部商店身份唯一使用 `com.daishu.tuner`）
- 首发路径：**Google Play 内测版（Android 优先，12 人 × 14 天封闭测试）**
- 商业化策略：**首版零变现**（零付费墙、零广告，专注口碑与自然搜索验证）
- 埋点环境：内测 Debug 包上报至 `http://192.168.124.2:8000`；正式 Release 包关闭明文 HTTP，仅在配置备案/公网 HTTPS 域名后开启上报

---

## 1. 产品定位与分段验收门槛

- **核心定位**：干净、免费、低误锁的高精度吉他调音器 + 采样级精准节拍器 + 公版练习辅助。
- **首版聚焦**：开机直达调音台；只保留「调音台 / 公版曲库 / 7天闯关 / 节拍与和弦」四个清晰入口；在构建层面剥离开发态局域网同步与实验性效果器面板。
- **分段激活与质量门槛**：
  - 麦克风授权率 `≥ 70%`；
  - 授权后 60 秒内成功锁定至少一根弦的比例 `≥ 70%`；
  - 崩溃率 `< 0.5%`；
  - D7 / 周回访率结合练琴周频次联合评估。

---

## 2. 修订后的 P0 工程清单

1. **品牌、包名与二次版权清扫**：
   - 正式应用名「袋鼠调音 Daishu Tuner」，包名 `com.daishu.tuner`（提审前完成中国第 9/41 类及 USPTO 商标检索）。
   - 移除《青春舞曲》（王洛宾整理作品版权保护至 2046 年），将《Bella Ciao》《红河谷》《友谊地久天长》的现代中文译词替换为公版原词或纯器乐伴奏指引，曲库收敛为 **18 首无争议公版曲目**。
2. **调音状态机重构与离线回归测试**：
   - 自发声屏蔽：播放参考音（1700ms）或锁定提示音（650ms）时屏蔽拾音检测，防止扬声器回麦误锁；
   - 自适应噪声门限：静音期慢速 EMA 跟踪环境底噪 `noiseFloorRms`，动态门限 `max(0.004, min(0.025, noiseFloorRms * 3.0))`；
   - 起音瞬态跳过：从静音转有声前 ~90ms（4 帧）冻结锁定与中值写入；
   - 八度跳变抑制 + 5 帧中值滤波：八度跳变需连续 3 帧确认，否则丢弃并计数；
   - 自动切弦滞回：连续约 150ms（6 帧）显著更近才切换目标弦；
   - `≥ 0.5s` 稳定锁定：连续 22 帧（~510ms @ hop=512/22050Hz）处于 `±3.5` 音分内才置 `locked = true`，提示音与震动严格只看 `locked`；
   - 修复拾音中切换调弦预设（如 Drop D）目标弦不更新的问题；指针采用弹簧阻尼动画。
3. **采样级精准节拍器 + 混音器空闲休眠**：
   - 移除 Compose `delay()` 协程定时，改为在 48kHz `AudioTrack` 混音循环内按精确双精度采样间隔 `48000.0 * 60.0 / bpm` 触发重音/弱拍点击声，实现 60 秒零累积漂移；
   - 混音器空闲超过 400ms 且无节拍器运行时自动 `pause()` 并进入条件等待休眠，新音入队立即唤醒。
4. **v3.3 CC0 12 锚点真实多采样管线**：
   - `AcousticGuitarSynthesizer.SampleZoneBank` + `WavSampleParser` 支持从 `assets/samples/acoustic/midi_<N>.wav` 异步加载 12 个干声真琴锚点采样并做 4 点 Hermite 立方插值变调；在资产未放入前无缝回退到 Thiran 分数延迟双极化建模，后续以 ≥10 人盲听测试验收音色。
5. **发布配置与安全隔离**：
   - `release` 开启 `isMinifyEnabled = true` 与 `isShrinkResources = true`，配置 ProGuard 规则；
   - 主 `AndroidManifest.xml` 强制 `usesCleartextTraffic="false"`，仅 `debug` 变体允许内网 `http://192.168.124.2:8000` 上报；
   - 提审正式 Google Play 前，在装有 SDK 35/36 的构建环境通过 `-PcompileSdk=35 -PtargetSdk=35` 编包验证并配置正式签名 keystore。
6. **埋点上报**：
   - 通过 `OpsTelemetryClient` 上报 `app_launch`、`mic_permission_result`、`tuner_string_locked`（含 `time_to_lock_ms` 与 `octave_jump_count`）、`reference_pluck`、`metronome_start`、`song_open` 及机型字段（不上传任何音频）。

---

## 3. 离线回归量化门槛（`TunerRegressionSuiteTest`）

| 指标 | 门槛 |
|---|---|
| 10dB SNR 下首次稳定读数时间（p90） | `≤ 400 ms` |
| 延音段八度错误率 | `< 1%` |
| 延音段平均音分误差 | `≤ 1.0` 音分 |
| 纯白噪 / 低频风扇噪 / 模拟人声下误锁次数 | `0` 次 |
| 快速扫频经过 0 音分 | 不得误锁（`locked == false`） |
| 自发声屏蔽窗内 | 不得产生有效锁定 |
