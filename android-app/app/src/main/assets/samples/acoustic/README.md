# v3.3 CC0 真实木吉他多采样包目录

本目录用于挂载干声原声吉他实录锚点样本（16-bit PCM WAV，48kHz 单声道）。`AndroidGuitarAudioEngine.loadBundledSamplesAsync(context)` 会在应用启动时自动扫描并注册到 `AcousticGuitarSynthesizer.SampleZoneBank`。

## 1. 推荐 12 锚点文件命名（每 3 半音 1 个锚点）

- `midi_40.wav` (E2)
- `midi_43.wav` (G2)
- `midi_46.wav` (A#2)
- `midi_49.wav` (C#3)
- `midi_52.wav` (E3)
- `midi_55.wav` (G3)
- `midi_58.wav` (A#3)
- `midi_61.wav` (C#4)
- `midi_64.wav` (E4)
- `midi_67.wav` (G4)
- `midi_70.wav` (A#4)
- `midi_73.wav` (C#5)（可选扩展 `midi_76.wav` E5）

> 若仅需极轻量调音台参考音，也可只放入 6 根空弦精准录音：`midi_40.wav` (E2)、`midi_45.wav` (A2)、`midi_50.wav` (D3)、`midi_55.wav` (G3)、`midi_59.wav` (B3)、`midi_64.wav` (E4)。

## 2. 录音与预处理标准

1. 版权要求：**100% CC0 / 自录无版权争议**（记录样本来源与授权链接）。
2. 格式要求：48000 Hz、16-bit PCM、单声道 `.wav`、长度裁剪在 1.6s–2.0s、起音前沿裁剪干净（< 3ms 静音）、尾部自然渐出。
3. 音准校验：放入前需经过 `PitchDspEngine` 校验各文件音分偏移 `|cents| <= 2`。
4. 听感验收：放入采样包后，组织 **≥ 10 人盲听对比**（本版参考音 vs GuitarTuna）记录偏好率。
