# DaishuTuner Audio V1.6 实时引擎与声学真实性整改 Task Book

- **版本**：v1.0
- **日期**：2026-12-10
- **仓库**：`rogerlzp/guitatuna`
- **目标分支**：`main`
- **性质**：基于独立源码红队复审的实施任务书；不是音质认证报告
- **评审输入**：`docs/评审记录/DaishuTuner-声学音色与底层音频架构深度复盘-OpenAI审核版-20261210.md`
- **评审输入提交**：`5f0d65c9f619d9d6f6c45390f80d436c486b946e`
- **源码审计基线**：`c904d45198c5ad9ebd972cb170b9134ca7fed85e`
- **已知 CI 证据**：Audio Engine V1.1 Stabilization & Asset CI run `48450475272`（基线 `c904d451`，Python / Android NDK+Kotlin / C++17 三个 job 通过；C++ 离线套件实际加载 5,832,677 bytes、123 zones 的 `.gbank`，30 秒复音渲染通过）
- **状态**：待实施；不得将本任务书或上述 CI 结果标记为 V1.6 完成

---

## 1. 执行摘要与裁决

### 1.1 总体裁决

**保留“真实多采样 + 物理建模 + 分轨混音 + Oboe”的技术路线，但不批准当前音频架构冻结，也不批准商业级音质认证。**

当前已有的工程基础值得保留：C++17 实时引擎、Oboe、`.gbank` 资产、Period-Capture 波导交接、分模式混音、离线宿主测试。近期 CI 通过说明当前代码基线具备可构建、可执行和部分离线验证能力；它不证明真实设备上的回调最坏时延、声学逼真度、路由正确性或用户盲听偏好。

V1.6 的目标不是增加更多 DSP 名词或一次性替换音频栈，而是先消除实时线程和状态语义风险，再建立可复现的真实录音对照与真机验证闭环。

### 1.2 必须纠正的四项 P0/P1 认知偏差

1. **零堆分配不等于实时安全**：音频 callback 内仍可能执行波导初始化、谐波参数计算、`sin()` 循环和噪声瞬态生成；必须把 callback 的最坏计算成本纳入验收。
2. **`exactPitch` 不自动等于纯波导**：当前 `AudioEngineCore::triggerNote()` 仍可能为 exact-pitch 事件查找并传入真实 sample zone；真实 gbank 加载后的行为必须单独证明。
3. **Speaker Exciter 当前存在总线范围风险**：若输入取自 Master Bus 的 dry mix，则 Bass/Kick 等非吉他信号可能进入低频非线性激励器，造成互调。
4. **可用输出设备不等于当前活动路由**：Android 输出设备枚举只能说明设备存在，不能代替 Oboe stream 实际路由确认。

另需修正 SampleBank 回收触发语义：不能把“至少等待 10 秒”写成充分的安全回收证明，也不能把仅在后续发布时触发的 reclaim 描述成自动定时回收。

---

## 2. 范围、非目标与工程原则

### 2.1 V1.6 范围

- C++17 音频 callback 实时安全与 worst-case 性能。
- ExactPitch / tuner reference 的确定性行为。
- SampleBank 热切换、旧 Voice 生命周期和安全回收。
- Guitar/Bass/Kick/Drum/Lead 的总线隔离及 Speaker Exciter 路由。
- Android Oboe 实际设备路由识别、路由变化和能力降级。
- Period-Capture RMS 窗口一致性、相位/音色交接验证。
- 真实录音参考集、离线声学指标、ABX/盲听与真机性能证据。
- 对 Body IR、压缩格式、Fret-Aware 共鸣等后续路线做有证据的技术预研，不抢占 P0 修复资源。

### 2.2 明确非目标

- V1.6 不自研 Android 内核、ALSA、厂商 HAL 或 SmartPA 驱动。
- V1.6 不实现自研 USB Audio Class 等时传输驱动；先验证 Oboe 与主流 USB DAC/声卡兼容性。
- 不以 Opus 替换 IMA-ADPCM 作为默认方案，除非有移动端 CPU、延迟、功耗和音质实测数据。
- 不为了追求“零延迟”使用不准确的声学术语；离散 tap 有真实时间延迟。
- 不把六个固定开放弦共振器宣称为完整的琴桥—弦—琴体耦合物理模型。
- 不以合成测试、频谱单指标或 CI 绿灯替代真实吉他手盲听和专家签核。
- 不改变产品主路线，不在本轮引入无必要的新音频服务或复杂分布式机制。

### 2.3 实施原则

- 先修确定性、线程安全和生命周期，再调音色。
- 音频线程只执行有明确上界的工作；禁止锁、堆分配、文件/解码 I/O、不可控初始化和大规模参数求解。
- 所有性能结论必须注明设备、Android 版本、采样率、buffer/burst、声部数、构建类型和测量方法。
- 每项声学改善必须有固定输入、固定输出、对照基线和回归阈值。
- 所有“真实采样 / CC0”声明必须可追溯到单个资产的来源、许可证和 SHA-256。
- 发生 UNKNOWN / 无法确认的路由或状态时，采用保守路径并暴露诊断，不伪报成功。

---

## 3. 优先级、阶段与依赖关系

| 阶段 | 优先级 | 目标 | 依赖 | 退出条件 |
|---|---|---|---|---|
| Wave 0：确定性与 RT 风险清零 | **P0** | callback 重计算、ExactPitch、SampleBank 生命周期、Speaker Bus 语义 | 无 | 四项均有针对性测试和可审计实现 |
| Wave 1：设备路由与实时性能门禁 | **P1** | worst-case callback、XRun、实际路由、设备降级 | Wave 0 | 代表设备矩阵通过，性能报告可复现 |
| Wave 2：声学交接与参考数据集 | **P1** | RMS/相位交接、声学指标、盲听协议 | Wave 0；部分可与 Wave 1 并行 | 参考数据集冻结，指标和盲听报告可复现 |
| Wave 3：音色增强研究 | **P2** | Body IR、编码格式、Fret-Aware、双极化 | Wave 2 | 以实验报告决定是否进入后续版本 |
| Wave 4：商业发布门禁 | **P1 发布阻断** | 端到端设备与听感验收、声明审查 | Wave 1 + Wave 2 | 所有发布门禁满足；否则明确限制发布范围 |

建议执行顺序：Wave 0 → Wave 1/2 并行 → Wave 3 研究 → Wave 4 发布裁决。Wave 3 不得阻塞 P0 修复，也不得绕过 Wave 0 直接合入音频主干。

---

## 4. Wave 0 — 确定性与实时风险清零（P0）

### W0-01：将昂贵的 Voice 初始化移出 Audio Callback

**风险等级：P0**

**审计链路**：
`renderSubBlock()` → `processPendingCommands()` → `handleCommand()` → `triggerNote()` → `voice->noteOn()` → `setupModeParameters()` / `buildTransient()`。

**问题**：
- `setupModeParameters()` 可能根据频率初始化延迟环、计算谐波参数并执行多次 `sin()`。
- `buildTransient()` 在实时路径中生成噪声瞬态并执行滤波/衰减构造。
- 六弦扫弦或高复音事件可能在单个 callback 中集中触发多次初始化。
- 仅验证 callback 无 heap allocation 无法证明其最坏执行时间有界。

**涉及文件（以当前源码为准，允许实现者补充调用链文件）**：
- `android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp`
- `android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp`
- 对应头文件、命令结构和 host tests。

**实施要求**：
1. 将与音高/模式有关的谐波系数、延迟长度、滤波系数和瞬态模板预计算到非 RT 侧。
2. 采用固定容量、可验证上界的参数快照或预计算状态槽；音频线程只消费已准备好的状态。
3. 若必须在 RT 线程完成少量初始化，必须给出操作上界、最大循环次数和最坏耗时测量，不允许动态容器或隐式分配。
4. 明确 voice slot 的准备、发布、消费和回收状态机，禁止 UI/控制线程与 callback 并发写同一 Voice 状态。
5. 保留事件样本精度；不得通过延迟整批命令来掩盖实时计算问题。

**测试与验收**：
- 增加六弦同时触发、最大复音、快速连音、扫弦、音区边界、持续控制命令压力测试。
- 记录 callback duration 的 P50/P95/P99/P99.9/max，以及 callback deadline、XRun、超时/丢弃事件数量。
- 对目标 Android 设备至少连续运行 30 分钟压力场景；不得出现 callback 超时、崩溃或音频卡顿。
- host test 必须验证准备/发布/消费的并发协议；建议启用 ThreadSanitizer 的可行宿主配置。
- 性能门槛按设备 callback 周期定义：P99.9 callback 时间不高于周期的 50%，最大值不高于周期的 80%；超出则该设备/配置不通过。需报告测量误差和样本数。

**禁止事项**：
- 不得只以“0 allocations”作为验收。
- 不得在 callback 中调用文件解码、锁等待、日志格式化或动态内存分配。
- 不得通过减少测试复音数来制造性能通过。


#### W0-01 实施进度（PR #3 / 2026-12-10）

当前实现分支：`feat/audio-v16-w0-01-prepared-voice`。本轮代码推进包含：

- **A/B**：固定 PreparedVoiceState / pool、非 RT prepare 与 RT pointer install、Release-safe host checks、逐样本输出 parity。
- **C（部分）**：外部 `PLUCK_NOTE + EXACT_PITCH` 在 `enqueueCommand()` 非 RT prepare；`EngineCommand.reserved` 与 prepared slot index 同一条命令传递；RT 通过 `acquireReadyAt()` 精准认领。
- **C 回收**：command queue 满取消 Ready 槽；Voice stealing 覆盖旧 Voice 前回收；正常 render 完成、choke 完成和 `prepare()` reset 前回收；pool 耗尽或 sample-rate 不匹配时确定性拒绝，不执行昂贵 RT fallback。
- **D（部分）**：长于 `230ms + (kMaxDelayLine-4)/outputSampleRate` 完整 period-capture 窗口的 sample-backed Voice 跳过初始谐波 ring 填充与 transient 构造；sample capture 从 index 0 开始写 ring。短 sample 保留原初始化，避免 handoff 读取未捕获 ring。
- **新增验证**：`PreparedVoicePoolOwnership` 增加精准索引/取消测试；新增 `PreparedVoiceCommandLifecycle`，覆盖 32 槽填满、超额拒绝、render 后再次填满。

**明确未完成项**：

1. 外部 `STRUM_CHORD` 尚未展开为非 RT 批量 prepare 请求；普通 PLUCK 无采样 fallback 仍有 RT 初始化。
2. EventScheduler 的无采样 fallback 仍有 RT 初始化；没有 per-event 完整状态模板，也没有 look-ahead worker。当前 D 仅优化 sample-backed 命中，不能标记 scheduler 路径完全实时安全。
3. 需要补 sample fast-path 对照测试（长短采样、FRET_NOISE、PALM_MUTE、HARMONIC、tail handoff），以及 callback P99.9/max 测量。
4. W0-03 SampleBank storage lifetime 协议未完成，不能宣称 prepared voice 与 sample bank 热切换已安全。
5. 当前代码已推送并触发 PR #3 CI；只有最新 head 的 Python、C++ Host、Android NDK/Kotlin 三个 job 全部 success 后，才可确认本切片构建通过。

因此 W0-01 仍为 P0 未完成，不得进入发布验收或将 PR #3 标记为 ready for review。
### W0-02：修复 ExactPitch 的真实 gbank 路径语义

**风险等级：P0（调音参考音准确性）**

**审计发现**：
`AudioEngineCore::triggerNote()` 即使收到 `exactPitch == true`，仍可能调用 `sampleBank_.findZone(...)` 并把 zone 传给 `WaveguideStringVoice::noteOn()`。当前 exact-pitch 测试在真实 gbank 加载前执行，不能证明真实采样库加载后仍然是纯波导路径。

**涉及文件**：
- `android-app/app/src/main/cpp/engine/src/AudioEngineCore.cpp`
- `android-app/app/src/main/cpp/engine/src/WaveguideStringVoice.cpp`
- `android-app/app/src/main/cpp/engine/host_tests/EngineOfflineBenchTest.cpp`
- 调音参考音调用方与相关测试。

**实施要求**：
1. 明确产品语义：调音器标准参考音必须选择纯波导、可校准的确定性音源；不允许因 gbank 是否加载而改变音源路径。
2. 在命令路由层显式区分 tuner reference / exact-frequency reference 与普通演奏音符，避免只靠一个含义模糊的 bool。
3. tuner reference 路径不得选择随机 RR、随机 cents、随机微颤音或不受控的采样变调。
4. 如果未来产品决定使用真实采样作为参考音，必须建立每个参考音的实测频率校准和设备输出误差测试；不可默认复用普通采样音区。
5. 诊断快照应能识别本次参考音实际使用的渲染分支。

**测试与验收**：
- 先加载真实 `guitar_v1.gbank`，再触发全部支持的 tuner reference 音高。
- 证明每个音符走预期分支；纯波导路径不得持有或读取 sample zone。
- 离线测量基频误差：目标音高误差不超过 ±0.1 cent（以足够长、无失真的离线窗口和明确算法测量）；若当前算法/采样率无法达到，必须如实调整产品精度声明并给出误差预算。
- 连续重复触发、不同采样率、不同 buffer size 下结果一致。
- 普通演奏音符仍可按音区/力度/RR 规则使用真实采样。

### W0-03：重构 SampleBank 生命周期与安全回收证明

**风险等级：P0（潜在 UAF / 长期内存增长）**

**审计发现**：
`SampleBank::publishBuilder()` 仅在 `retiredStorages_.size() > 32` 时触发 `reclaimRetired(...)`。因此单次热更新后旧存储不一定会在 10 秒后自动回收；如果没有后续更新，旧存储可能一直保留到对象销毁。等待 10 秒本身也不是引用生命周期安全证明。

**涉及文件**：
- `android-app/app/src/main/cpp/engine/src/SampleBank.cpp`
- `android-app/app/src/main/cpp/engine/include/` 下 SampleBank/Voice 相关头文件
- `AudioEngineCore.cpp` 与 Drum/Voice 持有 sample 引用的模块
- host tests。

**实施要求**：
1. 绘制完整引用关系：active storage、retired storage、每个 Guitar Voice、Drum Voice、正在执行的 callback、后台 builder。
2. 选择并文档化可证明的回收协议（epoch/quiescent-state、显式引用计数或等价机制）；不得将固定时间延迟当作唯一安全条件。
3. 将“触发 reclaim 的调度机制”与“判定可安全释放的协议”分离。可由非 RT 管理线程定期扫描，但不得由 RT callback 执行析构/释放。
4. 明确旧 Voice 是否允许跨 bank swap 继续播放；若允许，必须持有稳定的 storage lifetime token；若不允许，必须有无爆音的确定性 voice retirement。
5. 增加引擎关闭、后台热更与 callback 并发期间的停止/销毁顺序约束。

**测试与验收**：
- 单次 OTA 更新后无后续更新，验证旧存储在所有引用释放后最终回收。
- 多轮连续热更新，旧 Voice 持续播放期间切换 bank，确认无 UAF、无音频中断、无错误 zone 访问。
- callback 与 builder 并发、引擎销毁与更新并发压力测试。
- 记录 active/retired storage 数量、引用/epoch 状态、峰值内存和最终回收数量。
- ASan/TSan 可行配置通过；RT callback 内不得发生 free/delete。
- 任何无法证明安全的引用路径均视为阻断项，不得以“压力测试暂未崩溃”替代生命周期证明。

### W0-04：将 Speaker Exciter 限定到 Guitar 专属信号路径

**风险等级：P1（混音失真/音色污染）**

**审计发现**：
`MixingBus::processMasterBusImpl()` 的低频激励器从 `dryL/dryR` 构造 mono，而此时信号可能已经是 master mix。Bass、Kick、其他低频声部可能一起进入 `tanh` 非线性，产生额外谐波与互调失真。

**涉及文件**：
- `android-app/app/src/main/cpp/engine/src/MixingBus.cpp`
- `AudioEngineCore.cpp` 总线汇聚逻辑
- 对应 MixingBus/host tests。

**实施要求**：
1. 为 Guitar 建立独立 excitation send，明确 Bass、Kick、Drums、Lead 是否旁路。
2. Exciter 的检测/激励输入只接收已定义的 Guitar Bus；最终谐波回加应遵循明确的声像/增益规则。
3. 不能通过 master mono fold-down 重新把非吉他声部混入激励器。
4. 对耳机/USB/外放模式的处理策略分别定义；外放补偿不是默认对所有输出生效。
5. 暴露可测量的 exciter 输入/输出电平诊断，避免只凭听感调参数。

**测试与验收**：
- Guitar-only、Bass-only、Kick-only、Bass+Guitar、Kick+Guitar、Drums+Guitar 组合测试。
- Bass-only / Kick-only 输入时，Guitar Exciter 输出必须为零或低于明确的数值噪声门限。
- 比较开启/关闭 Exciter 的二次、三次谐波和 IMD；Guitar-only 需证明目标频带改善，混合场景不得出现不可接受的互调增长。
- 采用固定输入电平与峰值余量，避免通过整体增益差异影响结果。

---

## 5. Wave 1 — 设备路由与实时性能门禁（P1）

### W1-01：基于 Oboe 活动流确认真实输出路由

**涉及文件**：
- `android-app/app/src/main/java/com/guitatuna/app/core/NativeOboeAudioEngine.kt`
- `android-app/app/src/main/cpp/engine/platform/android/OboeAudioDriver.cpp`
- JNI 诊断接口与设备测试。

**问题**：
Android `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` 返回的是当前可用/连接的输出设备集合，不能单独证明某个 Oboe stream 正在向哪个设备输出。USB 设备存在不代表当前流已路由到 USB。

**实施要求**：
1. 优先从实际 Oboe `AudioStream` 获取活动 device ID / route 相关信息（以当前 Oboe API 和 Android 版本实际支持能力为准）。
2. `AudioManager` 设备列表只作为候选设备和 UI 信息；不能直接作为当前路由事实。
3. 监听设备增删与 stream route change，变更后重新核验活动路由。
4. 对无法确认的路由使用保守配置：不误启用 USB/耳机优化，也不把扬声器优化错误应用到外接设备。
5. 诊断日志记录 route source、device ID、设备类型、采样率、共享/独占模式、性能模式和确认时间。
6. 明确 Oboe 通过 AAudio / OpenSL ES 请求系统低延迟路径；不要在产品文档中称其为通用“HAL 直通”或保证绕过 AudioFlinger。

**验收**：
- 至少覆盖内置扬声器、有线耳机、USB DAC/声卡、蓝牙输出、插拔切换、设备拔除后回退。
- 逐项记录期望路由、实际 route/device ID、SpeakerOpt 状态和实测输出。
- 未能确认路由时必须进入保守状态，不得静默假报。

### W1-02：建立 callback 实时性能报告与代表设备矩阵

**要求**：
- 基于 W0-01 增加生产构建诊断计数；避免在 RT callback 中格式化日志。
- 采集 callback duration、deadline、XRun、实际 framesPerBurst、buffer size、CPU/温度（设备可用时）、采样率、声部数。
- 覆盖六弦扫弦、最大复音、鼓+贝斯+吉他混合、快速切换音色、设备路由变化。
- 至少覆盖一台低端、一台中端、一台高端 Android 设备；记录型号、SoC、Android 版本与音频输出方式。
- 每台设备连续 30 分钟压力运行；关键场景另做 2 小时稳定性抽测。
- 所有测量使用 Release 构建；Debug 构建数据只能用于诊断，不可作为性能验收数据。

**验收阈值**：
- P99.9 callback duration ≤ callback 周期的 50%。
- max callback duration ≤ callback 周期的 80%。
- 目标测试场景中无持续 XRun；任何 XRun 必须有明确归因和恢复证据。
- 不允许通过自动增大 buffer 让延迟超出产品目标后仍标记通过；必须同时报告 buffer 和端到端延迟。

---

## 6. Wave 2 — 声学交接与真实参考数据集（P1）

### W2-01：修复 Period-Capture RMS 窗口不一致并验证交接

**审计发现**：
`realRmsSq_` 在 crossfade 阶段开始后不再以与波导相同的窗口持续更新，而 `wgRmsSq_` 继续更新，导致增益匹配比较的时间窗口可能不一致。两条极化环虽接收相同输入，但其延迟、滤波和模式参数不同；不能简单断言数学上完全退化，也不能未经测试宣称其已形成真实独立极化模式。

**实施要求**：
1. 为 real sample 与 waveguide 输出建立同一时间基准、同一时间常数或明确的窗口对齐策略。
2. 评估 crossfade 期间实时更新两路 RMS、周期边界交接或其他稳定方案；避免只锁存一侧统计量。
3. 对双极化环的激励、延迟、滤波和相位关系进行建模说明；不得用不同系数自动等同于物理独立极化。
4. 明确交接阶段的输入/输出监测点，允许离线导出对齐波形进行分析。
5. 保证弯音、滑音、力度变化和不同音区不会导致明显音量台阶或相位抵消。

**测试与验收**：
- 覆盖 E2、A2、B3、E4，以及高低力度、不同变调量、持续音、快速重复音和多声部。
- 记录交接前后 RMS、峰值、短时响度、频谱包络、基频/相位连续性。
- 交接窗口不得出现可闻 click/pop；音量突变需设置可量化阈值并通过盲听复核。
- 保留旧版与新版相同输入的 null/差分/听感对照报告。

### W2-02：建立真实吉他参考录音集与可复现声学指标

**目标**：从“合成器自测”转为可追溯的“真实吉他参考对照”。

**数据集要求**：
1. 录音需有来源、授权/许可、录音设备、麦克风/拾音器、采样率、位深、房间/麦克风位置、乐器型号（可知时）、弦类型/使用状态、调弦、力度和演奏动作元数据。
2. 至少包含钢弦与尼龙弦；单音、开放弦、和弦、扫弦、指弹、弱/中/强力度、闷音、自然衰减。
3. 参考录音和合成输出需匹配音高、力度、时长、响度与必要的录音链路；无法严格匹配的样本标注不可比原因。
4. 训练/调参集与最终验收集分离；冻结验收集，禁止在看到验收结果后反复调参再用同一批数据自证。

**指标建议**：
- 起音：attack time、谱质心轨迹、频谱通量、短时能量包络。
- 音高：基频偏差、谐波频率偏差、非谐波性/弦刚度相关指标。
- 音色：多频带谱包络距离、Mel/ERB 频带距离；需报告对齐方式和响度归一化方法。
- 衰减：分频带能量衰减斜率、T20/T30（数据长度和噪声底允许时）、尾音噪声/量化底噪。
- 空间/箱体：早期反射能量分布、左右相关性、实测 Body IR 对照（仅在录音链路可解释时）。
- 电平：Peak、True Peak、RMS、响度作为安全/混音指标，不作为“真实木吉他”的充分证据。

**明确不采用的单一结论**：
- 不将语音任务中常见的 MCD 作为吉他音色真实性的唯一或核心分数。
- 不以低频能量占比、LUFS、峰值或 RMS 单独宣称音色更真实。
- 不以合成信号与合成参考信号互相比对替代真实录音集。

**验收**：
- 固定版本化数据集清单、SHA-256、许可证和分析脚本。
- CI 输出每项指标、置信区间/分布和失败样本索引；不只输出一个总分。
- 至少一名具备吉他演奏经验的盲听参与者组进行 A/B 或 ABX；记录随机化、响度匹配、设备、耳机/扬声器和测试者背景。
- 盲听结果不得由开发者单人听感替代。

### W2-03：建立独立盲听与 ABX 测试协议

**要求**：
- 统一响度匹配，避免更响的一版被偏好。
- 样本顺序随机化，测试者不知道 A/B 身份。
- 区分“更像真实吉他”“更悦耳”“更清晰”“更适合练习”四个维度，不合并成一个模糊分数。
- 包含至少 3 类播放链路：手机扬声器、有线/USB 耳机或 DAC、蓝牙（蓝牙结果单独标注传输链路影响）。
- 预先定义样本数、统计方法、排除规则和通过阈值；测试后不得临时改阈值。
- 报告所有结果，包括无显著差异和负面结果。

**验收**：发布候选版本相较冻结基线，在预先声明的主要指标上达到统计上可解释的改善；若没有显著改善，必须如实写明，不得只挑选有利样本。

---

## 7. Wave 3 — 音色增强研究（P2，不阻塞 P0/P1）

### W3-01：真实 Body IR 的低延迟实现研究

建议先评估 **Direct FIR Head 64–128 taps + non-uniform partitioned convolution tail**，同时与最小相位 IIR/共振器组拟合对照。不要直接把“零延迟木腔 IR”当作既定结论。

**研究要求**：
- 采集/取得可合法商用的真实 Dreadnought / OM 箱体 IR；记录每条 IR 的来源、授权、SHA-256、采集条件。
- 先做直达声与早期反射的分离，避免 dry/wet 重复直达脉冲造成梳状滤波。
- 测量 CPU、内存、功耗、额外延迟、数值稳定性和多声部成本。
- 与现有素数 tap、IIR 模型进行盲听和客观对照。
- 只有收益稳定且移动端预算可接受时，才进入产品实现。

### W3-02：采样编码与尾音质量研究

**建议实验方向**：
- 保留 PCM16 attack（例如 80–150ms）；
- 对 sustain 尝试分块自适应压缩；
- 通过波导尾音接管降低长采样包体；
- 所有解码在非 RT 线程完成或预解码，不在 callback 解码。

**必须比较**：IMA-ADPCM、PCM16、block-adaptive 方案的包体、尾音噪声、CPU、内存峰值、启动时间和解码一致性。没有实测不得决定替换格式。

### W3-03：Formant Shift 与多锚点策略

先对比 12 锚点与 24 锚点的实际收益；不要默认采用逆滤波“去箱体”方案。若研究逆滤波，必须评估相位、噪声放大、谱包络残留和瞬态损伤。最终以真实录音对照和盲听决定。

### W3-04：Fret-Aware Sympathetic Resonator

建立明确的弦状态模型：每弦调弦音高、capo、fret、当前活动音高、闷音/制音状态、articulation。状态来自真实指法/事件输入，不得从和弦名称猜测物理按弦状态。

要求：
- 固定容量数据结构；
- 非 RT 线程构建快照，RT 线程原子/无锁消费；
- 变更平滑，不产生频率跳变或爆音；
- 覆盖 Drop D、Capo、开放调弦、单弦闷音与和弦转换。

### W3-05：双极化与物理真实性边界

区分“两个数值延迟环”与“真实琴弦两个极化模式”。若要宣称双极化物理模型，必须定义独立激励、相位/延迟关系、能量耦合、衰减和模式验证。若只是效果建模，应使用准确命名，不夸大物理含义。

### W3-06：USB Audio ROI

优先完善 Oboe 路由、主流 USB DAC/声卡兼容性和设备 quirks。除非有明确用户规模、延迟/兼容性收益和可维护性预算，否则不启动自研 UAC isochronous driver。不得宣称用户态 USB 驱动对所有 Android 设备“100% 可行”。

---

## 8. Wave 4 — 商业发布门禁（Release Blocking）

V1.6 只有在以下门禁全部完成后，才可声明“通过 V1.6 商业音频验收”。如只完成部分，应准确标记为“工程验证通过”或“限定设备 Beta”，不得使用“商业音质认证”表述。

| 门禁 | 必需证据 | 失败处理 |
|---|---|---|
| RT 安全 | callback worst-case/P99.9、XRun、并发测试、ASan/TSan 可行报告 | 阻断发布 |
| ExactPitch | 真实 gbank 加载后分支与音高精度报告 | 调音参考音功能阻断 |
| SampleBank 生命周期 | 热更、旧 Voice、关闭并发、回收和峰值内存证据 | 阻断热更新；必要时关闭 OTA bank swap |
| Speaker Bus 隔离 | guitar-only / bass / kick / mixed IMD 测试 | 外放 Exciter 默认关闭 |
| 设备路由 | 代表设备 route/device ID 与降级报告 | 未确认设备使用保守输出模式 |
| 声学对照 | 冻结真实参考集、多指标分布、失败样本 | 不得宣称“真实木吉他级” |
| 盲听 | 随机化、响度匹配、ABX/A-B 报告 | 只允许描述已证实的改善 |
| 稳定性 | 代表设备 30 分钟压力 + 2 小时抽测 | 阻断对应设备发布 |
| 资产合规 | 每资产来源/许可证/文件 SHA-256/修改记录 | 阻断打包与发布 |
| 产品声明 | 对“低延迟、真实采样、CC0、外放增强、USB 支持”等逐条核对 | 删除无证据声明 |

---

## 9. 交付物与目录建议

实现者应在代码 PR 中交付：

1. **代码改动**：仅覆盖任务所需模块，避免无关 UI/产品重构。
2. **自动化测试**：新增/更新 C++ host tests、Kotlin tests、Python DSP/asset tests。
3. **性能报告**：设备、构建、配置、负载、P50/P95/P99/P99.9/max、XRun。
4. **声学报告**：数据集版本、资产 SHA、脚本版本、指标分布、对照波形/频谱。
5. **路由报告**：每种输出设备的候选设备与实际活动路由证据。
6. **风险登记**：未解决问题、影响、规避方案和是否阻断发布。
7. **文档更新**：建议新增 `docs/audio/V1.6/`，并在现有音频架构文档中修订“HAL 直通”“零延迟”“纯波导 exactPitch”“10 秒安全回收”等不准确表述。

建议报告文件名：
- `V1.6-RT-Performance-Report.md`
- `V1.6-ExactPitch-Validation.md`
- `V1.6-SampleBank-Lifecycle-Report.md`
- `V1.6-Android-Route-Matrix.md`
- `V1.6-Acoustic-Reference-Benchmark.md`
- `V1.6-Blind-Listening-Report.md`
- `V1.6-Release-Gate-Checklist.md`

---

## 10. CI 与验证策略

### 10.1 当前已知基线

Audio Engine V1.1 Stabilization & Asset CI run `48450475272` 在 `c904d451` 基线上通过：
- Python DSP / CC0 / Catalog；
- Android NDK / Kotlin；
- C++17 Native Engine；
- C++ 离线套件加载真实 `guitar_v1.gbank`（5,832,677 bytes / 123 zones）；
- 30 秒复音渲染与已存在的 Acoustic Realism Steel E2 离线检查。

这仅是已有基线证据，不代表本 Task Book 中新增门禁已执行。

### 10.2 每个 PR 必须提供

- 关联 Task ID（如 W0-01）；
- 修改前后的测试结果；
- 受影响设备/模块；
- 新增测试与运行命令；
- 性能或音质指标的原始数据路径；
- 未覆盖场景与剩余风险；
- 明确声明是否需要真机验证。

### 10.3 CI 分层

- **每次 PR**：编译、单元测试、host tests、静态检查、资产校验。
- **Nightly**：长时间离线复音、并发热更、随机事件压力、Sanitizer。
- **硬件实验室/人工触发**：Android route matrix、真机 XRun/延迟/温度/功耗、盲听 ABX。
- 真机测试结果必须作为 artifact 或独立报告保存，不能只在 PR 评论中写“已测”。

---

## 11. 执行顺序与完成定义

### 第一批（必须先做）

1. W0-01 callback 初始化迁移。
2. W0-02 ExactPitch 真实 gbank 路径修复。
3. W0-03 SampleBank 生命周期安全协议。
4. W0-04 Speaker Exciter Guitar Bus 隔离。

以上四项全部通过代码审查和自动化测试后，才允许将 Wave 1/2 的结果作为 V1.6 候选基线。

### 第二批

5. W1-01 活动路由确认。
6. W1-02 callback 性能矩阵。
7. W2-01 Period-Capture RMS/交接。
8. W2-02 真实参考录音集与声学指标。
9. W2-03 独立盲听协议。

### 第三批

10. W3-01 至 W3-06 研究任务按证据择优进入后续版本。
11. Wave 4 发布门禁统一签核。

### Definition of Done

- 所有 P0 任务有实现、测试和审查证据；
- 所有 P1 任务有可复现报告，未通过项被明确列为发布限制；
- 不存在未经证明的 SampleBank 生命周期安全假设；
- tuner reference 的渲染分支和音高误差可验证；
- Speaker Exciter 不污染非吉他总线；
- callback worst-case 性能数据可复现；
- 真实参考录音与盲听流程已冻结；
- 产品文案与真实设备能力一致；
- 发布裁决明确区分“工程通过”“限定设备 Beta”“商业验收通过”。

---

## 12. 给 Codex / 实施工程师的执行指令

1. 开始前先读取本 Task Book、审计输入文档和当前 `main` 源码；不要假设审计基线之后没有代码变化。
2. 每个任务先复核当前实现和调用链，若代码已变化，记录差异后再实施；不要机械套用旧行号。
3. 先完成 Wave 0，不要同时开展大规模音色重写。
4. 对每项修复先写失败测试，再实现，再运行相关测试和完整 CI。
5. 禁止通过放宽阈值、减少复音、关闭真实 gbank 或只测 Debug 构建来获得通过。
6. 不得删除旧测试来消除失败；若测试语义错误，需说明原因并增加等价或更强的新测试。
7. 不得将离线模拟、合成音源或 host tests 描述成真实 Android 硬件验证。
8. 任何架构取舍必须写入 ADR 或任务报告，尤其是 SampleBank reclamation、ExactPitch 路由和实时参数快照。
9. 每批完成后提交独立 PR/commit，标明 Task ID、证据和剩余风险；不得在没有完整验证时标记整个 V1.6 完成。
10. 独立复审者应只读核对源码、测试和报告，重点挑战最坏执行时间、并发生命周期、真实路由和声学指标是否能支撑产品声明。

**最终原则：先保证每个声音事件在正确线程、正确生命周期、正确输出设备上确定地发生，再证明它听起来更像真实吉他。**

---

## 13. W0-01-C/D 增量实施记录（2026-12-10）

### STRUM_CHORD 批量准备：第一切片已接线

- `AudioEngineCore::enqueueCommand()` 对 `STRUM_CHORD` 在非 RT 侧按扫弦方向展开音符并批量构建 `PreparedVoiceState`。
- 使用 `EngineCommand` 现有字段编码最多 6 个 slot token，不扩大命令结构。
- 批次 all-or-nothing；pool 不足、prepare/publish 失败或 command queue 满时取消并回收，不让部分 slot 泄漏。
- RT 侧按音符索引精准认领 slot，RR seed 从准备态恢复。
- `PreparedVoiceCommandLifecycle` 覆盖 30-slot 占用、整批拒绝和消费后回收再入队。

### EventScheduler look-ahead worker：第一版已实现

**数据路径**

1. `TriggeredEventItem` 新增 `generation / eventIndex / loopEpoch / occurrenceId`，事件身份不依赖 MIDI/音符值反查。
2. RT 侧将 `EventScheduler` cursor snapshot 推入固定容量 SPSC；PlanSlot reader refcount 防止 worker 读取期间 plan slot 被复用。
3. 独立 worker 最多向前模拟 16 个 sub-block；仅对当前无可用 SampleZone 的 LEAD/GUITAR/BASS 事件执行 `prepareNoteOn()`，sample-backed 事件继续走现有 sample path。
4. Worker 以固定容量 PreparedVoicePool 构建状态，再通过 descriptor SPSC 发布 `generation + scheduleRevision + loopEpoch + eventIndex + occurrenceId + slotIndex`。
5. RT 侧只按完整身份匹配并 `acquireReadyAt()`；过期 descriptor 走 RT-safe ready discard。没有匹配 slot 且没有 sample zone 时，事件显式 miss，不回退到 RT ring/transient 构造。

**失效策略**

- Plan replacement 由 generation 隔离；seek/播放参数修改由 loop epoch 与 schedule revision 隔离。
- SampleBank load/register/commit/clear、sample-rate reconfigure、guitar timbre change 会使当前 look-ahead revision 失效并要求 worker 重新准备。
- 首次启动和 revision 变化后，Scheduler 暂停推进，直到 worker 完成当前 revision 的首个 look-ahead snapshot；事件原始 sample offset 不变。
- `renderOfflineInterleavedStereo()` 供离线 renderer 在 callback 外等待 worker，避免高速离线渲染把后台 worker 饿死；实时 callback 本身仍不等待、不加锁、不分配。

**容量与明确降级**

- Snapshot SPSC：8；Prepared descriptor SPSC：64；RT cache：64；PreparedVoicePool：32；look-ahead：16 sub-blocks。
- Pool exhaustion、snapshot/descriptor queue full、RT 到点未匹配 slot 都计入 underrun/miss 诊断；不在 callback 里执行高成本 fallback。
- 32-slot pool 与 16-block horizon 是有界预算，不代表任意密集 MIDI 计划都不会 miss；容量耗尽必须从 telemetry 中可见。

### 自动化验证

新增：
- `SchedulerLookAheadEventIdentity`：48 kHz / 120 BPM / 960 PPQ，tick 10 对应 250-frame sample offset；验证 loop epoch、event index 和 occurrence ID。
- `SchedulerLookAheadRealtimeAndUnderrun`：tick-zero event 精准 slot 消费、非静音输出、无 prepared miss；暂停 worker 后超过 look-ahead horizon，验证 miss/underrun 增长且 RT allocation count 为 0。
- 原 `GuitarEngineOfflineSuite` 与 `SongRendererCli` 改用 offline driver，保留高速离线渲染确定性。

代码与测试 commit `65fefebdc35d345e2c2cfe196ced792597fb6afd` 的 CI run `48491452598` 已三 Gate 全部通过：C++ Host CTest 6/6、Python Gate、Android NDK/Kotlin Gate；Android 日志确认 Daishu 与 Makam Debug build 均 `BUILD SUCCESSFUL`。

### 尚未关闭的事项

- 普通非 ExactPitch 外部 `PLUCK_NOTE` fallback 尚未全部迁移；本次不能声明所有 `noteOn()` 重初始化都已移出 RT。
- W0-03 SampleBank storage/zone 生命周期协议仍未完成；look-ahead revision invalidation 不是 SampleZone 裸指针生命周期证明。
- 仍需高密度事件、rapid loop/seek/plan replacement、SampleBank swap race、TSan 和真机 P99.9/XRun 压测。
- PR #3 继续 Draft；W0-01 整体不关闭，直到上述发布阻断项有证据。

**本轮裁决**：STRUM 批量准备和 Scheduler 无采样 look-ahead worker 第一版代码已实现；Host 6/6 通过；最新 Android Gate 等待结束。不得将 Host 结果写成真机 callback 性能认证。


---

## 14. Scheduler look-ahead 收尾复核（2026-12-10）

- 增加 `schedulerReadyRevision_`，播放门禁不再只按 plan generation 判定 ready；同时核对当前 schedule revision，并以 revision 前后双读避免并发 invalidation 造成旧 worker 结果误开门。
- `renderOfflineInterleavedStereo()` 也复用同一 readiness 判定，避免离线等待条件与实时 callback 门禁口径不一致。
- `SchedulerLookAheadRealtimeTest` 增加 tick 0 / tick 10 双引擎波形平移对照：tick 10 在 48 kHz、120 BPM、960 PPQ 下应精确延后 250 frames，且事件前 250 frames 保持静音；同时核对两个 callback 的 allocation count 为 0。
- 对一次过严的 onset 绝对帧阈值测试做了修正：波导起音包络与 bus 处理会影响第一个非零输出帧，不能把该帧简单等同于调度 offset；改用同一音符波形的精确平移比较，直接验证调度 offset 而不误判声学 attack latency。

**当前验证**：CI run `48491452598` 已三 Gate 全部通过：C++ Host CTest 6/6、Python Gate、Android NDK/Kotlin Gate。Android 日志确认 Daishu 与 Makam Debug build 均 `BUILD SUCCESSFUL`。前一版 CTest 中新增测试曾因把“首个非零声学输出帧”错误限制在 offset 后 10 帧内而失败；该断言已改为 tick 0/tick 10 波形平移对照，最新 CTest 通过。

**仍然不关闭**：W0-03 SampleBank storage/zone lifetime、TSan/高密度事件/rapid seek-loop-plan replacement 压力、真机 callback P99.9/XRun。Look-ahead 的容量是有界预算，超限显式 miss，不保证任意密度计划无丢音。PR #3 保持 Draft。


---

## 15. 吉他声音真实性规范补充（2026-12-10）

新增独立规范：

`docs/评审记录/DaishuTuner-吉他声音真实性原理与质量验收规范-20261210.md`

该规范补充了以下内容：

1. **声音形成机理**：基频、谐波、拨弦瞬态、衰减、琴体/空气共鸣、弦间行为、演奏细节与拾音/空间链路。
2. **当前引擎路线**：真实采样层 + 波导弦模型 + 起音瞬态 + 采样/波导交接 + 分轨/总线处理；明确各模块的能力边界，禁止把双延迟环或采样数量直接等同于完整物理真实性。
3. **参考数据集治理**：DEV / VALIDATION / FROZEN-TEST / LISTENING 分层；每条录音记录授权、来源、SHA-256、乐器/弦/力度/演奏动作及录音链路元数据。
4. **客观声学指标**：音高、起音、谐波包络、频带距离、衰减、动态、和弦行为；多维报告，不以单一频谱分数或响度值代表真实性。
5. **主观评测方法**：区分 ABX 的可辨别性与“更像真实吉他”的属性评分；根据任务选择 ITU-R BS.1116-3 或 BS.1534-3（MUSHRA），ISO 226:2023 仅作为等响度感知基础，不误称为吉他音质标准。
6. **阈值治理**：此前提到的 5 cents、20 人、4/5 等只能作为预实验草案，不能写成行业统一标准；正式阈值须在预注册和功效分析后冻结。
7. **发布证据口径**：没有真实参考录音时标记 SYNTHETIC_SELF_TEST；没有真实 Android 设备数据时标记 HOST_OR_SIMULATED，不得宣传成真实声学或硬件验收通过。

### 本轮执行裁决

- 现有 W2-02 / W2-03 任务定义保留，并以新规范作为数据集、指标和盲听协议的详细实施依据。
- 先完成 W0 工程风险门禁；声学评测工具可以并行开发，但不得用工具存在替代真实参考录音和盲听结果。
- 第一版自动化质量工具只负责可复现的 WAV 读取、基础信号有效性检查、单音基频/起音/频谱/衰减指标和 JSON 报告；多音和弦、感知模型分数、MUSHRA/ABX 统计后续分阶段实现。
- 不预置“真实吉他通过”结论。自动化指标只能发现回归和比较候选版本，最终结论仍需受控听音和目标设备验证。

**状态**：规范已建立；声学质量工具实现与真实录音数据集采集尚未完成。


---

## 16. W2-02 第一版自动化分析工具（2026-12-10）

### 已实现内容

新增：

- `studio-backend/audio_quality/guitar_quality.py`
- `studio-backend/audio_quality/__init__.py`
- `studio-backend/tests/test_guitar_quality.py`

第一版工具支持：

1. 读取 PCM/float WAV，支持 mono/stereo 输入并转换为单声道分析信号。
2. 检查空文件、静音、NaN/Inf 和采样率不一致。
3. 计算 onset、单音基频、频谱质心、RMS/Peak、clipping ratio 和衰减斜率。
4. 对齐起音后计算稳定段 mean log-spectral distance。
5. 输出机器可读 JSON，保留 reference/candidate 的原始指标与差值。
6. 对采样率不一致明确报错，不在工具内部偷偷重采样或时间拉伸。

### 当前限制

- 这是第一版单音 WAV 回归分析器，不是完整声学真实性模型。
- 暂不支持多基频和弦分离、弦号识别、复杂 articulation 分类、ERB 感知加权或 MUSHRA/ABX 统计。
- 没有真实录音 manifest 时，报告不能标记为真实参考对照通过；当前测试使用合成信号，仅验证工具自身的计算稳定性。
- 目前指标阈值未冻结；工具只输出度量值，不自动判定“像真实吉他”。

### 自动化测试

新增四类测试：

- 合成单音基础指标有效性；
- 同一 WAV 自比较时各差值为零；
- 采样率不一致时明确拒绝；
- 静音输入时明确拒绝。

仓库现有 Audio Engine CI 已执行 `python -m pytest -v studio-backend/tests`，因此该测试会进入现有 Python Gate，无需新增平行 CI workflow。

### 下一步

1. 在 CI 运行结果通过后，再把工具作为 W2-02 第一切片合入。
2. 增加真实录音 manifest 校验：许可字段、文件存在性、SHA-256、sample rate/bit depth 和元数据必填项。
3. 增加多力度/多音区测试矩阵和批量报告。
4. 采集并冻结第一批钢弦木吉他 FROZEN-TEST 录音。
5. 再实现和弦/扫弦指标与盲听报告，不以单音分析器替代 W2-03。

**状态**：第一版代码已提交到独立分支，等待 CI 与代码审查；尚无真实录音验收结论。


---

## 17. main 当前源码复核：W0 关闭状态校准（2026-12-10）

本节基于当前 `main@2f43f27c2c7256fdf2c8672808099f64a5b3dda5` 复核，不以旧分支记录代替当前源码。

### 17.1 W0-01：仍未关闭

已确认 main 包含 PreparedVoiceState、PreparedVoicePool、外部 STRUM_CHORD 批量准备和 Scheduler look-ahead worker 的第一版实现；对应 host tests 已注册。

但当前 main 仍有以下 RT 初始化路径：

1. `AudioEngineCore::enqueueCommand()` 只对 STRUM_CHORD 和带 EXACT_PITCH 的 PLUCK_NOTE 执行外部非 RT prepare；普通非 ExactPitch 外部 PLUCK_NOTE 没有同等准备路径。
2. `AudioEngineCore::triggerNote()` 在没有 prepared slot、且没有满足 sample fast-path 条件时，仍调用 `WaveguideStringVoice::noteOn()`。
3. `WaveguideStringVoice::noteOn()` 在 `preparedState == nullptr` 且 sample 不满足长采样 fast-path 条件时，仍会执行两条 delay ring 初始化和 `buildTransient()`。
4. sample-backed fast-path 有最小时长条件；短采样/边界样本仍可能落入完整 ring/transient 初始化分支。
5. Scheduler look-ahead 的固定容量与 miss/underrun 是明确的有界降级，不等于所有密集计划均不会 miss；仍需高密度事件和 revision/seek/loop/plan 替换压力证据。

**结论**：W0-01 仍为 P0 未完成。后续实现必须覆盖普通外部 PLUCK、Scheduler sample/no-sample 两条路径、短采样边界、所有 articulation 和 sample-rate 变更；任何 fallback 不得在 RT callback 内执行无界初始化。

### 17.2 W0-02：代码路由已有关键修正，验证仍需补齐

当前 main 的 `AudioEngineCore::triggerNote()` 仅在 `!exactPitch` 时查询 SampleBank；ExactPitch 不再因 gbank 是否加载而进入 SampleZone 路径。这是正确的代码方向。

但仍须用真实 `guitar_v1.gbank` 已加载的状态执行全支持音高、重复触发、不同采样率与 buffer 配置的测试，并输出可审计的实际渲染分支与 cents error。未完成该验证前，不宣称 W0-02 完整关闭。

### 17.3 W0-03：仍是 P0 阻断项

当前 main 的 SampleBank 仍以 atomic active storage 指针和 retired storage 列表管理快照；Voice 的 sample lookup 返回指向 storage 内部 SampleZone 的裸指针。当前 Voice 接口没有可证明的 storage lease/ref token。

当前 reclaim 条件包含“至少两个 RT epoch”与“达到时间 horizon”；但时间经过并不能证明某个旧 Voice 已不再读取旧 SampleZone。只要 Voice 仍持有旧 zone 指针，单纯经过固定时间后释放 retired storage 就不能构成安全证明。

此外，main 当前 host CMake 中没有独立的 SampleBankLifetimeSuite。已有普通 sample playback / allocation 测试不能替代 hot-swap + active voice lifetime 测试。

**结论**：在实现并验证稳定 storage lease、epoch/quiescent-state 或等价可证明协议前，W0-03 不得关闭；不能以“等待 10 秒”“两个 epoch”或压力测试暂未崩溃替代生命周期证明。

### 17.4 W0-04 / W1 实施状态

PR #4 的 Guitar-only Exciter、Oboe 活动流路由确认和 callback histogram/诊断 UI 已进入 main。其 host 测试和 Android 构建记录见 PR #4。

但 W1 的真实设备矩阵仍须由实体 Android 设备验证；host histogram、Android build 和模拟路由均不能冒充真机 P99.9/XRun/route evidence。

### 17.5 PR / CI 状态口径

- main 上已有合并提交 `eeb20438766f498d178f2942a6099f0f6e181d05`，其提交说明包含 PR #3 与 PR #4 的合并。
- GitHub PR 列表仍将 PR #3 显示为 Open / Draft。代码进入 main 与 PR 元数据状态是两个不同事实；后续应清理 PR 元数据或明确保留原因，不得在报告中把它们写成同一状态。
- 本节只确认源码中已存在的第一切片，不把先前某个 commit 的 CI success 外推为当前所有分支/最新 head 均通过。

**当前 Wave 0 裁决**：W0-01 未关闭；W0-02 代码路径已修正、真实 gbank 验证待补；W0-03 未关闭且为 P0；W0-04 已实现但真机行为仍待验证。


---

## 18. W2-02 自动化工具 CI 首轮结果（2026-12-10）

PR #5：`feat(audio): add guitar acoustic quality gate foundation`

- PR：https://github.com/rogerlzp/guitatuna/pull/5
- 分支：`feat/audio-v16-acoustic-quality-gate`
- 初始 CI run：`48500059767`

### 已完成的 Gate

- Python Clean-Room DSP / CC0 / Catalog Gate：**31 passed**；新增的四个 `test_guitar_quality.py` 测试全部通过。
- C++17 Native Engine Host Gate：**success**；CTest、离线 gbank 渲染和现有 Guitar Engine Host Bench 均通过。
- Android NDK / Kotlin Gate：记录时仍在执行 Daishu Debug build 与 Kotlin tests；未将其提前标记为通过。

### 裁决

本轮证明第一版 WAV 指标工具已进入现有 Python CI，并能稳定计算/拒绝基础输入异常；不证明真实吉他音色已通过验收。PR #5 保持 Draft，待 Android Gate 结束、独立代码审查和后续真实录音集建设。


---

## 19. 六项算法推进任务的执行拆分（2026-12-10 增补）

本节将后续六项工作拆为可独立验证的工程切片。状态按当前已核对源码填写，不把计划、CI 或离线测试误记为真机结论。

### 19.1 W0-01-R：普通 PLUCK / 短采样 / 全触发路径的 RT 闭环

**当前代码事实**：
- enqueueCommand() 对 STRUM_CHORD 和 EXACT_PITCH PLUCK_NOTE 已做非 RT prepare；普通 PLUCK_NOTE 仍没有统一 prepare。
- triggerNote() 仍允许无 prepared state 的路径进入 WaveguideStringVoice::noteOn()。
- noteOn() 在无 prepared state 时可能调用 setupModeParameters(..., initRing=true) 和 buildTransient()。
- 长 sample fast-path 不能代表短 sample、边界长度、FRET_NOISE、PALM_MUTE、HARMONIC、CHUCK、HAMMER_PULL 等所有 articulation 都已覆盖。
- Scheduler look-ahead 有明确容量边界；容量耗尽时必须 miss，不得回退到昂贵 RT 初始化。

**实施方案**：
1. 将外部 PLUCK 统一转换为 PreparedNoteRequest，在 producer/non-RT 侧构建完整 PreparedVoiceState。
2. Scheduler look-ahead 与外部命令共用同一套 prepare builder 和状态协议，禁止两套逻辑产生不同 DSP 初始化结果。
3. 明确 sample-backed 的短样本策略：若 sample attack 足够完整且不需要 waveguide handoff，则采用纯 sample playback；若必须 handoff，则在非 RT 侧准备 handoff 状态；否则显式降级/拒绝，不在 callback 临时初始化。
4. 对每种 articulation 建立 fast-path / prepared-path / explicit-miss 三种可观察路由；任何 RT noteOn() fallback 必须在测试中被计数并要求为零。
5. Voice stealing、queue full、command cancellation、sample-rate change、timbre change、plan replacement、seek/loop epoch 变化时，所有 prepared slot 必须恰好释放一次。
6. 增加最大复音 + 六弦扫弦 + scheduler 密集事件混合测试，并测 callback P99/P99.9/max，而不仅是 allocation count。

**DoD**：
- 所有 PLUCK、STRUM、Scheduler 触发源覆盖；
- articulation × sample duration 边界 × sample-rate 变化矩阵通过；
- callback 内 ring initialization / transient build 计数恒为 0；
- pool/queue 不足时只有可诊断 miss，无昂贵 fallback；
- ASan/TSan 可用配置通过；
- Release 真机压力测试单独出具，不以 host 结果代替。

### 19.2 W0-03-R：SampleBank lease 协议与安全回收

**当前代码事实**：
- SampleBank::findZone() 返回 const SampleZoneData*，该指针指向 SampleBankStorage::zones 内部。
- WaveguideStringVoice::zone_ 跨 callback 持有该裸指针。
- retiredAtSample、retiredAtEpoch 和 10 秒 horizon 不是对 Voice 引用生命周期的证明。
- activeVoices == 0 || elapsedEnough 的逻辑在 elapsedEnough 成立时，即使仍有 active voice，也可能回收旧 storage；因此不能以当前实现宣称无 UAF。

**推荐协议（实现前先做 ADR）**：
- SampleBankStorage 使用不可变快照；每个 Voice 在 RT 侧取得稳定 lease/token，并在 Voice 结束、steal、choke 完成或 reset 时释放。
- lease acquisition 必须使用可证明的 hazard/epoch pin 顺序：不能简单“先读 active pointer 再递增 refcount”，也不能只用一个未定义竞态的全局计数。
- 可选实现为固定槽 hazard pointers / QSBR：RT reader 在读取 storage 前发布 hazard，再复核 active pointer；若指针已变化则清 hazard 并重试/显式 miss。回收线程只在所有 reader hazard/quiescent 条件成立后析构。
- 所有 hazard 槽固定容量，RT 侧无锁等待、无分配；若槽耗尽则拒绝 sample-backed voice 或走已准备的无 sample path。
- 旧 Voice 跨 bank swap 可继续播放，但其 lease 必须保持旧 storage；不允许在 RT 线程释放 storage 或执行析构。
- 管理线程负责扫描和回收；析构只在非 RT 线程发生。Engine shutdown 必须先停止并 join callback/worker，再清理 active/retired storage。

**DoD**：
- active Voice 跨多轮 bank swap 可持续读旧 PCM；
- lease/hazard release 后旧 storage 最终回收；
- 单次 swap 后不再更新也可最终回收；
- callback 与 builder / clear / shutdown 并发测试通过；
- 记录 storage ID、lease/hazard 数、retired 数和回收原因；
- ASan/TSan 通过；任何“固定等待若干秒”都不能作为唯一证明。

### 19.3 W0-02-R / W1-02-R：真实 gbank ExactPitch 与真机 RT

**离线 gbank 验证**：
- 使用仓库资产 guitar_v1.gbank，在加载成功后执行 ExactPitch 全支持音域和重复触发。
- 记录每个事件的渲染分支（PureWaveguide / SampleBacked / Miss），ExactPitch 必须是 PureWaveguide。
- 覆盖 44.1/48/96 kHz、不同 buffer/block 配置、重复触发与并发 bank swap。
- 对足够长的稳态窗口估计 f0 和 cents error；误差预算需包含采样率离散、FFT/估计器偏差，不能未经实测承诺 ±0.1 cent。
- 普通演奏音符则应证明在同一 gbank 加载状态下正常命中 SampleZone，避免测试通过是因为根本没有加载音源。

**真机 RT 压测**：
- 设备、Android 版本、Oboe backend、输出路由、sample rate、framesPerBurst、buffer size、Release build、温度/电源状态均写入报告。
- 至少测试目标设备 30 分钟连续运行；场景包括最大复音、六弦扫弦、密集 scheduler、快速 seek/loop/plan 替换、bank 热切换。
- 报告 callback P50/P95/P99/P99.9/max、周期占比、XRun、miss、温度和实际路由。
- 无实体设备数据时标记 HOST_OR_SIMULATED，不得写真机通过。

### 19.4 W2-02-R：多音区、多力度与和弦算法分析

本轮在 GAB 分支的 studio-backend/audio_quality/guitar_quality.py 增加：
- analyze_chord_audio()：已知 MIDI/谱面参考音高条件下的谐波证据、逐音 cents error、覆盖率与谐波显著度。
- analyze_condition_matrix()：批量读取 WAV，并按 register / intensity / articulation / mono-or-chord 分层汇总。
- 新增合成和弦、多条件矩阵及非法参考音列表测试。

**限制**：
- 和弦分析属于 reference-conditioned diagnostic，不是盲多音高转录；expected frequencies 必须来自可信 MIDI/谱面/人工标注。
- 谐波重叠、失真、琴体共鸣和房间模态可能造成误判；salience 不是置信概率。
- 当前批处理仍不验证 GAB manifest 的 license/hash/split；下一切片需补 manifest reader 和文件 SHA-256 校验。
- 新增测试只证明算法在合成输入上可运行，不证明真实钢弦吉他声学质量。

### 19.5 W2-03-R：钢弦参考录音冻结与盲听

这两项不能由代码自动“完成”，必须由有权录音的演奏者和真实监听链路提供输入。

**DRGS 第一批采集**：
- 两把不同钢弦木吉他、两名演奏者起步；覆盖低/中/高音区、软/中/强力度、指弹/拨片/闷音/泛音/滑音/颤音、开放和弦/封闭和弦/分解/扫弦。
- 统一录音 protocol，保留原始 24-bit WAV；同步记录近讲麦克风、房间麦克风及可用 pickup/DI，所有链路独立命名。
- 每条录音记录琴弦规格/使用时长、调弦、演奏者匿名 ID、琴体 ID、麦克风/前级/接口、距离/角度、房间、sample rate、gain staging、take 和 SHA-256。
- 先做授权文件与数据许可审查；未授权的表演/录音不进入商业清洁池。
- 通过人工质检和 hash 后按 performer/session/take 分组，冻结 FROZEN-TEST；冻结后不再用于调参。

**盲听协议**：
- 以同一乐谱/演奏动作对比真实参考、当前 main、候选版本；确保相同播放链路、响度匹配、随机顺序、隐藏身份。
- 分开收集“真实感”“拨弦/起音自然度”“衰减自然度”“偏好”评分；ABX 只用于可辨别性，不替代真实性评分。
- 保存匿名受试者编号、播放设备、训练样本、随机种子、排除规则和统计脚本。
- 盲听协议和阈值预注册；测试样本不得在结果出来后挑选。

**DoD**：
- 参考录音授权、元数据、hash、split 和设备链路完整；
- 冻结 manifest 版本可复现；
- 盲听随机化和统计脚本通过自测；
- 报告提供样本数、效应量/置信区间、分域评分和失败案例；
- 未采集真实录音前保持 NOT_RUN，不能以合成样本代替。

### 19.6 本轮代码变更边界

本轮可在远端代码分支完成并由 CI 验证的部分：多音区/力度条件矩阵和参考条件和弦分析器。

本轮不能凭远端 GitHub 操作宣称完成的部分：W0-01 所有 RT 路径关闭、W0-03 生命周期证明、真实 gbank 的目标设备播放路径、Android 真机 callback 压测、钢弦吉他录音采集和正式盲听。它们需要继续的 C++ 源码实现、宿主/Android 构建、实体设备或授权录音，并须逐项保留证据。

**当前裁决**：W0-01、W0-03 继续 P0 OPEN；W0-02 代码路径正确方向已存在，真实 gbank 完整验证 OPEN；W2-02 扩展分析器第一切片已实现待 CI；DRGS 与盲听 NOT_RUN。


---

## 20. 算法推进 PR 与最新 CI 证据（2026-12-10）

### 20.1 W2-02 / GAB 分析器扩展 — PR #5

- PR： https://github.com/rogerlzp/guitatuna/pull/5
- 分支：feat/audio-v16-acoustic-quality-gate
- 和弦分析：参考条件逐音 f0/cents、谐波显著度和覆盖率。
- 条件矩阵：按 register / intensity / articulation / mono-or-chord 分组批量报告。
- 最新修复 commit：e08840c186a4f274353f3e9c7507f9d4f0e4802f。
- CI run：48503691948；Python Gate 已通过。Android NDK/Kotlin Gate 在记录时仍运行。
- 早期 run 48503183241 曾暴露 FFT 初始化代码的 NameError；已修复并由新 run 的 Python Gate 复核通过。早期失败不能被隐藏或算作通过。

### 20.2 W0-03 保守回收修复 — PR #8

- PR：https://github.com/rogerlzp/guitatuna/pull/8
- 分支：fix/audio-w0-03-conservative-reclaim-guard
- 回收条件现在要求 epoch grace、elapsed horizon、active voice count == 0 同时满足。
- 增加 retired storage 诊断计数和 SampleBankLifetimeSuite。
- CI run：48503357921；Python Gate 与 C++17 Host Gate 已通过，Android NDK/Kotlin Gate 在记录时仍运行。

**限制**：这只是已知错误回收条件的保守加固。SampleZone 裸指针仍存在，没有 per-voice lease/hazard pointer，也没有完整的并发发布/获取证明。W0-03 继续 P0 OPEN。

### 20.3 W0-01 普通 PLUCK 与短采样准备 — PR #9

- PR：https://github.com/rogerlzp/guitatuna/pull/9
- 分支：fix/audio-w0-01-all-pluck-preparation
- 所有外部 PLUCK_NOTE（包括非 ExactPitch）现在在 enqueue 前构建 PreparedVoiceState。
- 使用 producer-side atomic RR seed，避免在非 RT 线程读取 RT 所有的可变 RR 状态。
- Scheduler worker 区分长采样 fast-path 与短采样 handoff；短采样准备 waveguide ring/transient。
- 短采样到达 callback 时若缺失 prepared slot，则记录 miss/underrun 并拒绝事件，不再退回昂贵初始化。
- PreparedVoiceCommandLifecycle 增加普通 PLUCK 和全部声明 articulation 的覆盖。
- CI run：48503633505；C++17 Host Gate 与 Python Gate 已通过，Android NDK/Kotlin Gate 在记录时仍运行。

**限制**：CHUCK 特殊语义、全部采样时长边界 × articulation × sample-rate 矩阵、高密度 pool/queue 压力、rapid seek/loop/plan replacement、TSan 和真机 callback P99.9/XRun 仍未完成。W0-01 继续 P0 OPEN。

### 20.4 证据状态表

| 工作 | 代码状态 | 最新自动化证据 | 最终验收 |
|---|---|---|---|
| 普通外部 PLUCK prepare | PR #9 已实现 | C++ Host / Python 通过；Android 仍运行 | 待完整触发矩阵、TSan、真机 |
| Scheduler 短采样 handoff | PR #9 已实现 | C++ Host / Python 通过；Android 仍运行 | 待短采样专项回归与密集事件压力 |
| SampleBank 回收条件 | PR #8 保守修复 | C++ Host / Python 通过；Android 仍运行 | lease/hazard 协议未完成 |
| 多音区/力度矩阵 | PR #5 已实现 | Python 通过 | 待真实录音集验证 |
| 参考条件和弦分析 | PR #5 已实现 | 修复后 Python 通过 | 待真实和弦/扫弦录音验证 |
| 真实 gbank ExactPitch | 既有代码路径已修正 | Host gbank render gate 正在执行/已有基线 | 待完整 ExactPitch 分支与 cents 报告 |
| Android 真机 RT | 未执行 | 无真机证据 | BLOCKED / 需要目标设备 |
| DRGS 钢弦参考录音 | 未执行 | 无授权录音 | NOT_RUN |
| 正式盲听 | 未执行 | 无受控听音数据 | NOT_RUN |

**裁决**：上述三个 PR 均保持 Draft。任何 PR 的 C++ Host / Python Gate 通过，都不等于 Android 真机性能、SampleBank 最终生命周期安全或真实吉他声学真实性通过。
