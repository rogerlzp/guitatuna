# Round 04 真机 Oboe 回调与 XRun 验证清单

> **状态声明**：**未验证（当前无连接 Android 真机，禁止估算或编造任何实测数字）**。

本清单用于交付测试人员或开发者在目标 Android 真机上完成 Round 4（`3.4.0-beta3`）的 Oboe 实时音频稳定性与双终端回放抽查。

---

## 一、待测安装包信息

- **版本号**：`3.4.0-beta3`（`versionCode = 9`）
- **构建产物**：[DaishuTuner-v3.4.0-beta3-round4-debug.apk](file:///Users/zhengpingli/work/guitatuna/releases/DaishuTuner-v3.4.0-beta3-round4-debug.apk)
- **文件大小**：`12,415,654` 字节（涵盖 `arm64-v8a` / `armeabi-v7a` / `x86_64` 三 ABI）
- **SHA-256**：`964a797100d14ae60f8164251d0568cfe39b248dae4d01ab7d4cc18f0495b2e7`
- **新增原生诊断遥测**：`NativeGuitarEngineBridge.nativeGetStreamStats()`（来自 [OboeAudioDriver.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp) 与 [GuitarEngineJni.cpp](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/cpp/engine/platform/android/GuitarEngineJni.cpp)），返回 Oboe `getXRunCount()`、`framesPerBurst`、RT 回调平均耗时 `avgCallbackUs`（µs）与峰值耗时 `maxCallbackUs`（µs）。

---

## 二、真机测试步骤

1. 安装 `adb install -r releases/DaishuTuner-v3.4.0-beta3-round4-debug.apk`。
2. 打开 App，进入 **Toolkit（工具箱）** 页面（[ToolkitScreen.kt](file:///Users/zhengpingli/work/guitatuna/android-app/app/src/main/java/com/guitatuna/app/ui/screens/ToolkitScreen.kt)），找到底部的实时音频诊断面板，确认显示：`RT Callback (Avg/Max)`、`XRun Count`、`Frames/Burst`、`Sample Rate`。
3. 按下表在两台设备及蓝牙耳机下各完整播放 **3 首代表性曲目**（建议：`pd_songbie`、`pd_house_rising_sun`、`pd_tarrega_adelita`），每台设备分别测试**有线耳机（关闭外放优化）**与**机身外放（开启外放优化）**，外加一次**蓝牙耳机（A2DP）**抽查。
4. 记录每首播放结束后诊断面板中的真实数值并填写下表：

| 设备档位（型号 / SoC / 内存 / Android 版本） | 音频输出路由 | 测试曲目（3 首完整播放） | `Sample Rate` / `Frames/Burst` | `RT Callback (Avg / Max)` (µs) | `XRun Count`（增量） | 主观听感 / 爆音 / 响度跳变备注 | 验收结论 |
| :--- | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| **旗舰机（待测）** | 有线耳机 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` | 未验证 | 未验证 | 未验证（要求 `= 0`） | 未验证 | **未验证** |
| **旗舰机（待测）** | 机身外放 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` | 未验证 | 未验证 | 未验证（要求 `= 0`） | 未验证 | **未验证** |
| **低端机 `<= 4 GB` / Cortex-A53/A55 级（待测）** | 有线耳机 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` | 未验证 | 未验证 | 未验证（要求每首 `<= 1`） | 未验证 | **未验证** |
| **低端机 `<= 4 GB` / Cortex-A53/A55 级（待测）** | 机身外放 | `pd_songbie` / `pd_house_rising_sun` / `pd_tarrega_adelita` | 未验证 | 未验证 | 未验证（要求每首 `<= 1`） | 未验证 | **未验证** |
| **蓝牙耳机抽查（任意已配对设备）** | Bluetooth A2DP | `pd_house_rising_sun`（完整播放 1 遍） | 未验证 | 未验证 | 未验证 | 未验证 | **未验证** |

---

## 三、Round 4 真机验收阈值

- 旗舰设备：`XRun Count == 0`，耳机/外放均无咔哒声、破音或明显响度跳变。
- 低端设备（`<= 4 GB` 内存 A53/A55 级）：每首完整曲目 `XRun Count <= 1`，`maxCallbackUs` 显著低于单个 burst 预算。
- 蓝牙耳机抽查：重采样或较大 `framesPerBurst` 下节拍同步稳定、无明显延迟漂移或破音。
