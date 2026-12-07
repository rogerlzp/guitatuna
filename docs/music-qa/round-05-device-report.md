# Round 05 真机 Oboe 回调与 XRun 验证清单

> **状态声明**：**未验证（当前无连接 Android 真机，禁止估算或编造任何实测数字）**。

本清单用于交付测试人员或开发者在目标 Android 真机上完成 Round 5（`3.4.0-beta4`）的 Oboe 实时音频稳定性、声场切换与双终端回放抽查。

---

## 一、待测安装包信息

- **版本号**：`3.4.0-beta4`（`versionCode = 10`）
- **构建产物**：[DaishuTuner-v3.4.0-beta4-round5-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk)
- **文件大小**：`12,339,387` 字节（涵盖 `arm64-v8a` / `armeabi-v7a` / `x86_64` 三 ABI）
- **SHA-256**：`cd7bf8406c38ff94f821ceb0d3311941dc4ce20398e067dc9cfa203ba7e24626`
- **内嵌音色库**：`.gbank V1.3`（123 个 CC0 音区，`2,803,324` 字节，含双力度层尼龙吉他）
- **原生诊断遥测**：`NativeGuitarEngineBridge.nativeGetStreamStats()`（来自 [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) 与 [GuitarEngineJni.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp)），实时展示 Oboe `getXRunCount()`、`framesPerBurst`、RT 回调平均耗时 `avgCallbackUs`（µs）与峰值耗时 `maxCallbackUs`（µs）。

---

## 二、Round 5 真机重点核查项

1. **低端机 CPU 余量验证**：主机 `ctest` 已由 Round 4 的 `110.3x RT` 恢复至 **`154.1x – 156.3x RT`**（稀疏 `O(1)` 循环单调队列限幅 + 无分支连续 FIR 缓冲 + `template <bool SpkMode>` 静态分发）；需在 `<= 4 GB` Cortex-A53/A55 低端机上实测确认 `maxCallbackUs` 显著低于单个 `framesPerBurst` 预算、全曲 `XRun Count <= 1`。
2. **耳机立体声 → 外放单声道一致性验证**：
   - 在有线耳机下试听 `pd_songbie` 与 `pd_tarrega_adelita`，确认 Schroeder 级联全通扩展带来自然立体声声场且主旋律清晰居中浮出；
   - 运行时切换至机身外放（开启外放优化），确认折叠单声道后无空洞相消或音色发薄，且响度平稳过渡（无爆音或跳变）。
3. **尼龙双力度层与古典去 Crash 验证**：播放 `pd_tarrega_adelita` 与 `pd_romance_amor`，确认 0:08 处无突兀摇滚碎音镲片，指肉内声部温暖柔和、指甲主旋律清亮独立。

---

## 三、真机实测记录表

1. 安装：`adb install -r releases/DaishuTuner-v3.4.0-beta4-round5-debug.apk`。
2. 打开 App，进入 **Toolkit（工具箱）** 页面（[ToolkitScreen.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/ui/screens/ToolkitScreen.kt)），确认底部实时音频诊断面板显示 `RT Callback (Avg/Max)`、`XRun Count`、`Frames/Burst`、`Sample Rate`。
3. 在两台不同档位真机及一副蓝牙耳机下完整播放 **4 首代表性曲目**（`pd_songbie`、`pd_house_rising_sun`、`pd_tarrega_adelita`、`pd_molihua`），记录真实遥测数据：

| 设备档位（型号 / SoC / 内存 / Android 版本） | 音频输出路由 | 测试曲目（完整播放） | `Sample Rate` / `Frames/Burst` | `RT Callback (Avg / Max)` (µs) | `XRun Count`（增量） | 主观听感 / 相位 / 爆音备注 | 验收结论 |
| :--- | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| **旗舰机（待测）** | 有线耳机 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` / `pd_molihua` | 未验证 | 未验证 | 未验证（要求 `= 0`） | 未验证 | **未验证** |
| **旗舰机（待测）** | 机身外放 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` / `pd_molihua` | 未验证 | 未验证 | 未验证（要求 `= 0`） | 未验证 | **未验证** |
| **低端机 `<= 4 GB` / Cortex-A53/A55 级（待测）** | 有线耳机 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` / `pd_molihua` | 未验证 | 未验证 | 未验证（要求每首 `<= 1`） | 未验证 | **未验证** |
| **低端机 `<= 4 GB` / Cortex-A53/A55 级（待测）** | 机身外放 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` / `pd_molihua` | 未验证 | 未验证 | 未验证（要求每首 `<= 1`） | 未验证 | **未验证** |
| **蓝牙耳机抽查（任意已配对设备）** | Bluetooth A2DP | `pd_house_rising_sun`（完整播放 1 遍） | 未验证 | 未验证 | 未验证 | 未验证 | **未验证** |
