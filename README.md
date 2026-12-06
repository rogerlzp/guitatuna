# GuitaTuna v3.0 Pro 全栈音乐科技系统（Android 原生 C++ NDK 版 + 微信小程序版 + AI 分轨与 GP5 制谱工作台）

本项目是一套对标国内外一线吉他应用（GuitarTuna / Songsterr / Moises.ai / Simply Guitar / 有谱么 / iReal Pro）完整落地的三端同源系统：

1. **Android 原生版 (`v3.0.0 Pro`)**：Kotlin + Jetpack Compose Material 3 + **C++17 NDK 原生电箱琴效果器与箱体共鸣引擎 (`libguitatuna_dsp.so`)**，内置 **154 首中外知名必练曲库**、调音音高滚动轨迹与失踪基频重建、专业六线谱技法符号、抢拖拍与闷弦诊断、**7 天零基础闯关课程树**、**琴行老师微信群作业口令码**与 **1080P 练琴战报海报生成**。兼容 **Android 7.0 ~ Android 15** 全尺寸手机、折叠屏与平板。
2. **微信小程序版 (`v3.0`)**：内置全部 **154 首知名曲库**、211 字节 WebAssembly 调音算子、木吉他双共振峰箱体共鸣合成、7 天闯关与微信群分享战报，**全包总体积仅 ~1.05 MB**（远低于微信 2 MB 主包上限）。
3. **后台「AI 四轨分轨 + GP5/MusicXML/网谱解析 + 可视化制谱台」(`studio-backend/`)**：支持**真歌 AI 四轨分离（剥离原曲吉他生成纯伴奏轨，对标 Moises.ai）**、原生导入 **Guitar Pro (`.gp3/.gp4/.gp5`)** 二进制乐谱、导入 `MusicXML`、一键粘贴双行网谱及音频自动扒和弦打轴。

---

## 一、 v3.0 Pro 全景核心能力矩阵

| 模块领域 | 已落地的核心技术与产品能力 |
| :--- | :--- |
| **1. 工业级调音台** | `MPM (NSDF)` 抛物线亚采样插值 + **失踪基频重建（HPS 子谐波补偿，即使手机麦克风完全录不到 40~85Hz 基频也能靠 2f0/3f0 精准反推）** + **实时音分滚动轨迹波形带** + 延音稳定度 `%` + 防断弦松弦警报 |
| **2. 真实感音色与 C++ 效果器** | **Dreadnought 木吉他 110Hz/235Hz 双共振峰箱体滤波 + 拨片擦弦瞬态 + 多层原声架子鼓**；Android 内置 **C++17 NDK 实时效果器与 25s 内录回放台**（电子管非对称过载失真、LFO 合唱、回声延迟、Schroeder 大厅混响） |
| **3. 154首曲库与全格式导谱** | 内置 9 大分类 **154 首中外知名金曲**（含从 `canon.gp5` 原生直解的《Canon Rock》）；支持**手机端一键粘贴双行网谱（中英文双宽自动对齐）**、后台导入 **`.gp3/.gp4/.gp5`** 及 **`.xml/.mxl` MusicXML** |
| **4. 专业六线谱与分轨跟弹** | 渲染 **击勾弦(`⌒h/⌒p`)、滑音(`/s`)、推弦(`⤴b`)、揉弦(`~`)、泛音(`◇`)与扫弦方向箭头(`↓↑`)**；支持 A-B 小节慢练循环、四轨独立静音混音、**毫秒级抢拖拍(`EARLY/PERFECT/LATE`)判定与逐弦闷音手型诊断** |
| **5. AI 真歌去吉他四轨分离** | 后台 `stem_separator.py` 基于 **HPSS 谐波打击乐中值滤波 + Mid/Side 声像共振峰掩码**，秒级将上传歌曲拆分为 `Vocals / Guitar / Bass / Drums` 及 **`去吉他纯伴奏轨`** |
| **6. 7天闯关与琴行增长飞轮** | **零基础 7 天弹出《平凡之路》闯关地图**；**琴行老师微信群作业口令码 (`GT3:...`)** 一键布置慢速免横按作业；一键生成 **1080×1440 高清练琴通关战报海报** 存入系统相册并唤起微信分享 |

---

## 二、 快速安装与启动指南

### 1. Android 手机直接安装 (`v3.0.0 Pro`)
* **正式签名全架构通用安装包**（内置 `arm64-v8a` / `armeabi-v7a` / `x86_64` 原生 C++ 动态库）：
  `releases/GuitaTuna-v3.0.0-pro-universal.apk`（可直接覆盖升级旧版本）
* **USB 命令行直装**：
  ```bash
  ~/Library/Android/sdk/platform-tools/adb install -r /Users/zhengpingli/work/guitatuna/releases/GuitaTuna-v3.0.0-pro-universal.apk
  ```

### 2. 微信小程序运行
使用**微信开发者工具**直接导入 `/Users/zhengpingli/work/guitatuna/miniprogram`，AppID 选择「测试号」即可编译预览或手机扫码真机体验。

### 3. 后台 AI 四轨分离与 GP5/MusicXML 制谱工作台
```bash
cd /Users/zhengpingli/work/guitatuna/studio-backend
/Users/zhengpingli/miniconda3/bin/uvicorn app:app --host 0.0.0.0 --port 8788
```
浏览器访问 **`http://127.0.0.1:8788`** 即可体验：
* **「🎛️ AI 去吉他四轨分离」**、**「🎸 导入 GP5」**、**「📄 导入 MusicXML」**、**「📋 粘贴网谱一键导入」** 与 **「✨ AI 听歌自动扒和弦打轴」**。
