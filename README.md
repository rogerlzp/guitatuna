# GuitaTuna 微信小程序 MVP + AI 自动扒谱与可视化制谱工作台

本项目包含一套完整跑通的 **“专业级微信小程序调音器 + 四层深度数字曲库 + AI 自动扒和弦打轴与 Web 可视化制谱生产后台”** 全栈原型。

---

## 一、 目录架构总览

```text
/Users/zhengpingli/work/guitatuna/
├── README.md                                        # 项目架构与快速启动手册
├── 调音器与曲库类产品_功能技术数据梳理报告.md         # 竞品矩阵、PRD 功能说明书、底层算法与数据规范全报告
├── docs/
│   └── 合法曲库数据源与下载指南.md                     # 公版商用曲谱库、MIR 开源数据集与版权合规实操指南
├── data/                                            # 标准曲库与乐理知识库数据底座
│   ├── scripts/
│   │   ├── fetch_legal_open_scores.py               # 自动拉取官方开源/公版原始曲谱 (.gp5 / .xml / .cho / .ly)
│   │   ├── build_seed_catalog.py                    # 构建调弦库、和弦字典、全形态种子曲库及小程序离线包
│   │   └── build_pitch_wasm.py                      # 生成 211 字节 W3C 标准 WebAssembly 调音核心算子
│   ├── raw/                                         # 已下载的开源原始谱件与 manifest.json (含 SHA-256 校验)
│   └── catalog/                                     # 结构化 JSON 数据库 (tunings.json, chords.json, songs.json)
├── studio-backend/                                  # 后台生产原型：AI 自动扒和弦/打轴 + Web 可视化制谱编辑器
│   ├── ai_transcriber.py                            # NumPy/SciPy MIR 引擎 (STFT 节拍追踪 + HMM 和弦解码 + 指板把位规划)
│   ├── app.py                                       # FastAPI 服务 (端口 8765，支持曲库保存并一键热同步至小程序)
│   └── static/index.html                            # 暗黑专业级三栏可视化制谱工作台 (波形打轴 + 六线谱网格 + 竖屏模拟器)
└── miniprogram/                                     # 微信小程序 MVP 完整工程（总包体积仅 240 KB，开箱即运行！）
    ├── project.config.json                          # 微信开发者工具标准项目配置
    ├── core/
    │   ├── pitch.wasm                               # WebAssembly NSDF 归一化平方差核心算子
    │   ├── pitch-mpm.js                             # RingBuffer 环形缓冲 + MPM 抛物线插值 + 防断弦预警 + 准音锁定引擎
    │   ├── chord-detector.js                        # 实时 12 维色度向量 (Chromagram) 扫弦和弦识别判分器
    │   ├── score-engine.js                          # ChordPro 解析、半音移调、大横按一键简化、级数谱转换、和弦筛歌引擎
    │   └── audio-synth.js                           # WebAudio Karplus-Strong 物理建模吉他拨弦与四轨分轨变速合成器
    ├── data/seed-catalog.js                         # 自动同步生成的离线种子曲库模块
    └── pages/
        ├── tuner/                                   # 智能调音台（支持真机拾音 + 开发者工具谐波信号注入自测 + 曲谱推荐）
        ├── library/                                 # 全能曲库（支持「按我已学会的和弦筛歌」、免横按过滤、后台一键热同步）
        ├── song/                                    # 四层深度阅谱室（弹唱词谱 / 交互六线谱 / 四轨静音吉他伴奏 / 听音跟弹打分）
        └── toolkit/                                 # 练琴工具箱（高精度节拍器 + Tap Tempo + 指法字典 + 30秒和弦闪电挑战）
```

---

## 二、 快速启动与体验指南

### 1. 打开后台「AI 自动扒和弦/打轴 + Web 可视化制谱编辑器」

后台服务基于 `FastAPI + Uvicorn + NumPy + SciPy` 构建，默认监听 `http://127.0.0.1:8765`：

```bash
cd /Users/zhengpingli/work/guitatuna/studio-backend
/Users/zhengpingli/miniconda3/bin/uvicorn app:app --host 127.0.0.1 --port 8765
```

在浏览器访问 **`http://127.0.0.1:8765`** 即可体验：
* **一键 AI 听歌扒谱测试**：在顶部选择预设（如 `卡农走向木吉他` 或 `华语流行四大件`），点击 **「✨ 一键合成吉他音频并运行 AI 自动扒谱打轴」**，后端将合成真实木吉他音频并盲测识别出 **BPM、主调性、小节时间轴和弦块、ChordPro 词谱与指板六线谱**；你也可以直接上传本地任意 `.wav / .mp3 / .m4a` 歌曲自动扒谱！
* **可视化双模编辑与竖屏实时预览**：左侧点击和弦按钮快速插入标记，切换「交互式六线谱 TAB 弦品网格」点击任意弦品即时拨弦发声修改；右侧实时预览小程序竖屏升降调、免横按简化与级数谱效果。
* **一键发布至小程序**：点击右上角 **「🚀 保存并热同步至微信小程序」**，曲谱将自动生成四轨伴奏与跟弹时间窗，写入 `data/catalog/songs.json` 并更新 `miniprogram/data/seed-catalog.js`。

### 2. 在微信开发者工具中运行「微信小程序 MVP」

1. 打开 **微信开发者工具** $\rightarrow$ 选择 **导入项目**。
2. 项目目录选择：`/Users/zhengpingli/work/guitatuna/miniprogram`（AppID 可直接选用**测试号**，无需任何额外 `npm` 构建步骤）。
3. 核心功能体验路径：
   * **Tab 1「智能调音」**：支持切换吉他标准、`Drop D`、降半音、尤克里里、四弦贝斯等 8 种定弦；点击各弦可聆听物理建模合成的木吉他标准音；在电脑模拟器无吉他时，可点击页面下方 **「拨弦信号模拟自测（偏低 -24c / 标准准音 0c）」** 直接向 `RingBuffer + WASM MPM` 注入真实含泛音 PCM 流观察表盘丝滑锁定！
   * **Tab 2「全能曲库」**：点选 **「按我已学会的和弦反向筛歌」**（例如勾选 `C, G, Am`），立即筛出《欢乐颂》等零门槛可弹曲目；点击右上角 **「🔄 同步后台新谱」** 可直接通过本地接口热拉取刚在 Web 制谱台发布的 AI 新谱。
   * **详情页「四层深度阅谱室」**：进入任意曲目（如《卡农》《送别》《友谊地久天长 Drop D版》），顶部可自由切换 **弹唱词谱 / 交互六线谱（带 A-B 小节循环） / 四轨伴奏台（可静音吉他轨自己合奏，支持 0.5x~1.25x 无损变速） / 听音跟弹打分** 四大深度模式，并支持一键升降调、免大横按简化（`F` 自动变 `Fmaj7`）与级数谱切换；打开《友谊地久天长 Drop D版》还会出现特殊调弦提醒横幅，一键跳回调音台并自动切好 `Drop D`！
   * **Tab 3「节拍与和弦」**：内置零漂移 WebAudio 节拍器（含 Tap Tempo 连续点按测速）、30 秒和弦闪电切换游戏及可视化和弦指板字典（点击卡片即刻真实琶音扫弦试听）。

### 3. 重新拉取合法开源曲谱或重建种子数据包

```bash
# 1. 从官方开源/公版仓库拉取原始 ChordPro / GP5 / MusicXML / LilyPond 谱件
python3 /Users/zhengpingli/work/guitatuna/data/scripts/fetch_legal_open_scores.py

# 2. 重新构建标准化 JSON 曲库与小程序离线数据包
python3 /Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py
```
