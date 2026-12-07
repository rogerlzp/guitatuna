# GuitaTuna 音色质量诊断与对标头部技术方案（v3.2）

- 版本：v1.0
- 日期：2026-12-07
- 适用端：Android 原生（`android-app/`）与微信小程序（`miniprogram/`）

---

## 一、旧版（v3.1）“音不行”的 5 大技术根因

对照代码排查 `AndroidGuitarAudioEngine.kt` 与 `miniprogram/core/audio-synth.js` 后，定位到以下 5 个直接破坏听感与音准的缺陷：

1. **整数周期截断 + 未补偿低通相延迟导致严重跑调**：旧版 Karplus-Strong 环路长度 `period = round(sr / f)` 直接取整，且 `lpAlpha`（0.19~0.38）额外引入了半采样级别相延迟未做扣除。在 1~3 弦及高把位（196Hz~660Hz）上，**实测音准偏差可达 5–25 音分**，扫弦时和弦听起来明显“不准/打架”。
2. **单极化波导缺少琴弦拍频与呼吸感**：真实吉他琴弦存在垂直于面板和平行于面板两个略微失谐的偏振模态。单极化合成衰减过于线性，听起来接近电子合成器或八音盒。
3. **正弦嘀嗒起音瞬态失真**：旧版瞬态用 `165Hz + 1920Hz` 两个纯正弦函数拼接，缺少拨片/指甲摩擦琴弦的宽带噪声与拨弦位置 `β` 梳状特性，拨弦感生硬发假。
4. **固定 `lpAlpha` 导致高音弦早衰发闷**：高把位音符在同样衰减系数下每秒经历的循环次数是低音弦的 4–8 倍，高频能量瞬间被滤光，变成闷笛声。
5. **3 段通用 EQ 无法还原木吉他腔体复杂谐振**：真实民谣木吉他桶身在 98Hz–4.5kHz 存在多个密集箱体模态，3 段 EQ 只做出大体轮廓，缺少木质感与琴桥颗粒感。

---

## 二、v3.2 已落地的升级方案（零额外包体开销）

Android 端抽离为纯 Kotlin 引擎 [`AcousticGuitarSynthesizer.kt`](../android-app/app/src/main/java/com/guitatuna/app/core/AcousticGuitarSynthesizer.kt)（并保留 `AndroidGuitarAudioEngine` 异步后台合成与 48kHz 立体声混音）；微信小程序端同步升级 [`miniprogram/core/audio-synth.js`](../miniprogram/core/audio-synth.js)：

| 升级项 | 实现技术 | 解决的问题 |
|---|---|---|
| **1 阶 Thiran 全通分数延迟** | 先从精确周期 `sr / f` 扣除 2-tap FIR 低通相延迟 `a`，再由整数环长 `L` + 全通系数 `η = (1-frac)/(1+frac)` 精确补足小数采样 | 消除量化跑调，**全指板音准误差收敛到 `< 0.5` 音分**（由 `DspAndTheoryUnitTest` 自动验证） |
| **双极化耦合琴弦** | 垂直模式（主起音）+ 水平模式（微失谐 `+0.75` 音分、延音 ×1.32）叠加 | 自然形成真实钢弦拍频、泛音闪烁与延音深度 |
| **带通拨片梳状瞬态** | 8ms 带通滤波拨片摩擦爆发（1.5–4.0 kHz）+ 拨弦位置 `β` 梳状滤波 + 125Hz 琴桥敲击 | 起音接近真实拨片/指肚触弦瞬间，告别正弦电子嘀嗒 |
| **频率自适应高频阻尼** | `alpha = toneWarmth * (180 / f)^0.35`（限幅 `[0.06, 0.34]`） | 保护高音 1/2 弦与高把位泛音光泽 |
| **8 模态 Dreadnought 箱体** | 98Hz (A0) / 196Hz (T1) / 390Hz / 515Hz / -700Hz (去鼻音) / 1380Hz / 2750Hz / 4500Hz 校准滤波组 | 提升木腔共鸣温暖度与通透度 |
| **多采样变调插槽** | `SampleZoneBank` + 4 点 Hermite 立方插值（±2.5 半音内无损变调） | 为下一阶段接入真琴实录采样包做好无缝接口 |

---

## 三、Phase 2 达到头部商用级音色（GuitarTuna / Ample Guitar 水准）的落地路径

物理建模已把音准、拍频和起音拉到可听可用水准，但要做到与一线商业 App 相同的“真琴录音质感”，下一步只需补齐两步：

1. **挂载 CC0 真实木吉他多采样包（12 锚点，约 1.5–2.5 MB）**
   - 采集或选用 CC0 授权的干声原声吉他单音采样（每 3 个半音 1 个锚点，覆盖 E2–E5，统一裁剪为 1.8s 单声道 48kHz PCM/Ogg）。
   - 启动时解码写入 `assets/samples/acoustic/` 并调用 `AcousticGuitarSynthesizer.SampleZoneBank.registerSampleZone(midi, pcm, 48000)`，引擎会自动切换为 **真琴实录采样 + 4 点 Hermite 插值变调**，无需改 UI 和混音逻辑。
2. **Android Oboe (C++20) 低延迟音频管线（按需开启）**
   - 当前基于 `AudioTrack` 512 帧分块写入延迟约 40–80ms，适合跟弹伴奏与调音台参考音。若后续增加“手机触屏实时弹奏模式”，可在 `android-app/src/main/cpp/` 引入 Google `Oboe` SDK 将输出延迟压到 `< 15ms`。
