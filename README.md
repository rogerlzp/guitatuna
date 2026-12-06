# GuitaTuna 多端全栈系统（微信小程序 MVP + Android 原生 App + AI 自动扒谱制谱工作台）

本项目包含一套完整跑通、同源曲库驱动的三端音乐科技系统：
1. **Android 原生版 (`android-app/` & `releases/`)**：Kotlin + Jetpack Compose Material 3 + 原生单流并发复音混音器与三级自适应低延迟拾音引擎，**全兼容 Android 7.0 (API 24) ~ Android 15 (API 35)** 及鸿蒙兼容层/澎湃OS/ColorOS/OriginOS/OneUI，**全尺寸自适应小屏手机、全面屏、折叠屏展开双栏与安卓平板横竖屏**。
2. **微信小程序 MVP (`miniprogram/`)**：总包体积仅 **240 KB**，内置 211 字节 WebAssembly 调音核心算子与 WebAudio 物理建模合成器，开箱即运行。
3. **后台「AI 自动扒和弦/打轴 + Web 可视化制谱工作台」(`studio-backend/`)**：一键从音频提取 BPM、小节拍点、HMM 和弦序列与指板六线谱，保存后**同时自动同步更新微信小程序与 Android 原生双端数据包**！

---

## 一、 目录架构总览

```text
/Users/zhengpingli/work/guitatuna/
├── README.md                                        # 全栈架构、多端启动与真机安装手册
├── releases/                                        # 本机编译打包并完成 v1+v2+v3 签名的可直接安装 APK
│   ├── GuitaTuna-v1.0.0-universal-release.apk       # 正式签名通用版 APK（推荐直接发到手机安装）
│   └── GuitaTuna-v1.0.0-debug.apk                   # 调试版 APK
├── android-app/                                     # Android 原生工程 (Kotlin + Jetpack Compose + Java 17 DSP)
│   └── app/src/main/java/com/guitatuna/app/
│       ├── core/                                    # PitchDspEngine / ChordDetectorEngine / 单流低延迟混音器
│       ├── data/                                    # 离线 assets/catalog.json 加载与局域网一键热同步仓库
│       └── ui/                                      # ResponsiveSpec 四档屏幕自适应引擎与四大功能页
├── miniprogram/                                     # 微信小程序 MVP 工程（微信开发者工具直接导入即可）
├── studio-backend/                                  # FastAPI + NumPy/SciPy AI 听歌扒谱与可视化制谱工作台 (8765端口)
├── data/                                            # 合法公版曲库采集脚本、原始谱件 (.gp5/.xml/.cho/.ly) 与 JSON 主库
└── docs/
    └── 合法曲库数据源与下载指南.md                     # 公版商用曲谱库、MIR 学术开源数据集与版权合规指南
```

---

## 二、 Android 原生版：手机直接安装与多版本/多屏特性说明

### 1. 直接安装到手机测试
本机已编译生成通用全架构安装包：
* **正式签名安装包路径**：`releases/GuitaTuna-v1.0.0-universal-release.apk`
* **传到手机安装方式**：
  * **方式 A（最简单）**：通过微信「文件传输助手」、QQ 或 AirDrop/局域网快传将该 `.apk` 发到安卓手机，在手机上点击即可安装（已完成 `v1 + v2 + v3` 全签名及 4 字节 `zipalign` 对齐）。
  * **方式 B（USB 数据线命令行直装）**：手机开启 USB 调试连接 Mac 后执行：
    ```bash
    ~/Library/Android/sdk/platform-tools/adb install -r /Users/zhengpingli/work/guitatuna/releases/GuitaTuna-v1.0.0-universal-release.apk
    ```

### 2. 多主流系统版本与多尺寸屏幕适配特性
* **跨版本兼容（Android 7.0 Nougat ~ Android 15，覆盖 99%+ 存量安卓设备）**：
  * 音频拾音采用 `UNPROCESSED -> VOICE_RECOGNITION -> MIC` 三级硬件探测回退，绕过通话自动增益（AGC）与系统降噪对木吉他延音的削波；
  * 音频合成采用单一常驻流式 `AudioTrack (MODE_STREAM)` + 无锁并发软限幅复音混音器，彻底避免多弦扫弦触发部分国产 ROM 32 音轨句柄上限；
  * 震动反馈兼容 Android 12+ `VibratorManager`、Android 8~11 `VibrationEffect` 与 Android 7 传统接口；
  * 沉浸式挖孔屏与手势导航条安全边距自适应（`enableEdgeToEdge` + `statusBarsPadding` + `navigationBarsPadding`）。
* **全尺寸屏幕自适应（`ResponsiveSpec` 动态响应竖屏、横屏、折叠屏开合与分屏）**：
  * **小屏紧凑手机（`< 360dp`）**：动态收敛表盘高度与弦钮尺寸，工具条采用 `FlowRow` 弹性折行永不裁切溢出；
  * **主流全面屏手机（`360dp ~ 599dp`）**：底部 `NavigationBar` 单手操作布局；
  * **折叠屏展开内屏 / 手机横屏（`600dp ~ 839dp`）**：自动切换为左侧 `NavigationRail` 侧边导航栏，调音台切换为**左表盘 + 右弦位推荐双栏分屏**，曲库切换为 2 列网格，和弦字典切换为 3 列网格；
  * **大尺寸安卓平板（`>= 840dp`）**：双栏曲库、4 列和弦指板字典、六线谱双小节并排渲染及最佳视宽居中阅谱台。

### 3. 本地修改代码后重新打包 APK 命令
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home
export ANDROID_HOME="$HOME/Library/Android/sdk"
cd /Users/zhengpingli/work/guitatuna/android-app
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

---

## 三、 微信小程序 MVP 与后台 AI 制谱工作台启动方式

1. **后台 AI 自动扒谱与制谱工作台**：
   ```bash
   cd /Users/zhengpingli/work/guitatuna/studio-backend
   /Users/zhengpingli/miniconda3/bin/uvicorn app:app --host 0.0.0.0 --port 8765
   ```
   浏览器打开 `http://127.0.0.1:8765`。点击右上角保存曲谱时，将**同时更新微信小程序离线包与 Android `assets/catalog.json`**；手机端（小程序或 Android App）在同一 Wi-Fi 下输入电脑局域网 IP（如 `http://192.168.1.x:8765`）点击「🔄 同步新谱」即可秒级热拉取新谱！
2. **微信小程序版**：使用微信开发者工具导入 `/Users/zhengpingli/work/guitatuna/miniprogram`，AppID 选择「测试号」即可在模拟器运行或生成二维码手机扫码真机体验。
