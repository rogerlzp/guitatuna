# W0-01 ADR：预计算 Voice 初始化与 RT 所有权协议

- 状态：Implementation in progress（A/B 已提交；C 的 ExactPitch 外部 PLUCK 接线与槽位回收已实现；D 的长采样区事件快路径已实现；C/D 仍有未覆盖路径，待 CI 与补齐验收；E 未完成）
- 日期：2026-12-10
- 基线：`fix/audio-v16-wave0-exactpitch@568e5d88162ac4ab74a56a0fcd4c22e3b45a9c73`
- 关联任务：DaishuTuner Audio V1.6 Task Book / W0-01

## 1. 当前问题已复核

实时音频线程存在两条进入昂贵初始化的路径：

1. 外部命令：`renderSubBlock → processPendingCommands → handleCommand → triggerNote → WaveguideStringVoice::noteOn`。
2. 乐谱事件：`renderSubBlock → EventScheduler::advanceBlock → scheduled event dispatch → triggerNote → WaveguideStringVoice::noteOn`。

`noteOn()` 中的主要高成本工作：
- `setupModeParameters()`：按谐波数 × 延迟长度循环，执行 `sin()`、`pow()`、`exp()` 并填充两个 delay ring。
- `buildTransient()`：生成噪声、执行滤波与衰减计算，写入 transient buffer。

只迁移外部命令不能关闭乐谱路径；只检查零分配也不能证明 callback deadline。

## 2. 决策目标

- RT callback 不再执行谐波环初始化与瞬态波形构造。
- Voice 的运行态只由音频线程拥有和修改。
- 非 RT 线程构建不可变的 PreparedVoiceState；RT 线程只消费已发布状态。
- 准备队列耗尽时采用明确、可计数的降级策略，不阻塞、不加锁、不分配。
- SampleZone 指针不得因为准备状态排队而延长/伪造生命周期；其稳定所有权交由 W0-03 协议解决。

## 3. 拟定架构

### 3.1 分离准备态与运行态

新增固定布局的 `PreparedVoiceState`，保存 noteOn 期间需要构造的静态 DSP 状态：
- 两个模式的 delay 长度、滤波/衰减参数、初始 ring 内容；
- transient 内容与长度；
- noteOn 计算得到的标量参数（频率、包络、声像、时长、力度、articulation 等）。

它不拥有 SampleBank storage，也不把裸 `SampleZoneData*` 当作跨线程生命周期凭证。SampleZone 的绑定应在明确的存储代际/引用协议下完成。

`WaveguideStringVoice` 拆为两类操作：
- 非 RT：构建 PreparedVoiceState（允许三角函数、指数计算和固定数组填充）。
- RT：将已准备状态安装到一个空闲 Voice slot，并设置事件偏移；不得重新构造 ring/transient。

### 3.2 固定容量槽与发布协议

采用预分配槽池和 SPSC 索引队列，不在 callback 中复制大型状态或释放内存：

`FREE → BUILDING → READY → RT_OWNED → FREE`

- Producer 仅写 BUILDING 槽；完成全部字段后以 release 发布 READY 索引。
- Audio callback 以 acquire 消费 READY 索引，接管该槽的不可变状态。
- Voice 安装完成后，或状态生命周期结束后，按明确协议把槽索引归还给非 RT 回收端。
- 任何队列满、槽池耗尽、过期计划或取消路径都必须有计数器和确定性行为。
- 禁止 producer 覆写 READY/RT_OWNED 槽；禁止 callback 等待 producer。

最终实现需验证 SPSC 的实际生产者数量。若控制 API 允许多生产者，必须在非 RT 侧串行化生产，不能把多生产者误用成 SPSC。

### 3.3 两类事件入口必须统一

**外部命令**：在非 RT 入队阶段准备状态；命令与 PreparedVoiceState 的关联必须原子地表达，不能依赖两个独立队列“碰巧同序”。

**乐谱事件**：在 `loadPlaybackPlanGpl1()` 非 RT 阶段预处理计划事件，或使用有界 look-ahead worker。必须覆盖循环播放、seek、transpose、loop 更新、计划替换和 SampleBank 变化。不能在 callback 中临时补算，也不能把 16K 个事件直接展开成每事件完整的 20KB 左右 ring/transient 副本。

计划预处理需有明确内存预算和唯一模板上限；超出预算时应在加载计划阶段拒绝/降级并报告，不得在 RT 侧退回昂贵路径后仍标记 W0-01 通过。

### 3.4 SampleBank 生命周期边界

W0-01 与 W0-03 有依赖关系：
- PreparedVoiceState 不应隐式持有旧 bank 的裸指针。
- 若 SampleZone 在 RT 安装时绑定，必须保证 bank storage 在绑定与 Voice 播放期间受保护。
- W0-03 完成前，不能声称热更新与预计算队列并发安全。
- 不允许在 callback 中析构 shared ownership 对象或触发最后一次引用释放。

## 4. 禁止采用的伪修复

- 只把外部 PLUCK_NOTE 改为预计算，遗漏 EventScheduler 路径。
- 把完整 WaveguideStringVoice 临时对象直接放进大队列而不核算固定内存和拷贝成本。
- 在 callback 中复制两个完整 2048 样本 ring 后宣称初始化已移出 callback。
- 让 UI/控制线程直接写正在播放的 Voice 对象。
- 依靠固定 sleep、延迟若干毫秒或增大 buffer 来规避初始化峰值。
- 队列满时在 callback 中等待、加锁、分配或执行昂贵 fallback。
- 把无堆分配测试作为最坏时延验收的替代。

## 4.1 W0-01-B 当前实现切片（2026-12-10）

已在 `WaveguideStringVoice` 建立以下 API/数据流：

- `prepareNoteOn(PreparedVoiceState&, ...)`：仅供非 RT 调用。复用当前 canonical `noteOn` 初始化路径构建两个 delay ring 与 transient，再将结果复制进调用方提供的固定容量状态槽。
- `noteOn(..., PreparedVoiceState*)`：安装时将 Voice 的 ring/transient 指针绑定到该槽，复制的只有模式标量和指针；不会在 RT 路径复制 2 × 2048 ring 或 transient 大数组，也不会调用 `setupModeParameters(initRing=true)` / `buildTransient()`。
- `preparedState()`：向引擎暴露非拥有句柄，供后续 C 阶段在 Voice 停止后归还槽位。
- `PreparedVoicePool::acquireReady()` 返回可变的 RT 独占 payload：delay ring 在 Voice 播放期间是运行态，RT 必须写入；producer 在槽归还前不得读取或改写。
- 新增 `PreparedVoiceInstallParity` host test，覆盖普通音、ExactPitch、Bass Palm Mute、Harmonic、Slide，与原 inline 初始化输出逐样本对照。
- 并发池测试增加 10 秒硬超时及 published/consumed 进度诊断，避免 CI 永久挂起；这不是放宽正确性断言。

**本切片的明确边界**：

1. 尚未把 `AudioEngineCore` 外部命令或 `EventScheduler` 接到 prepare/install API；它们仍可能走旧 inline `noteOn`。
2. 目前 `prepareNoteOn` 为保持 DSP 公式唯一来源，使用一个临时 Voice 在非 RT 构建，再把固定数组复制到目标 slot。复制发生在非 RT，RT 安装不复制大型数组；后续需测量 builder 栈占用和非 RT 准备吞吐。
3. `PreparedVoiceState` 不保存 `SampleZoneData*`。sample zone 仍由既有调用方传给 RT install；在 W0-03 生命周期协议完成前，不得宣称 bank swap 与 prepared voice 生命周期安全。
4. 当前 host parity 是波导/瞬态合成分支的输出一致性证据，不代表手动命令、计划事件、STRUM、队列耗尽降级或 callback 最坏时延已完成验收。


### W0-01-C：外部命令精准绑定与槽位全路径回收（实现切片）

本轮已将 `PreparedVoicePool` 接入 `AudioEngineCore` 的外部 `PLUCK_NOTE + EXACT_PITCH` 命令：

- `EngineCommand.reserved` 携带固定池 slot index；`enqueueCommand()` 在 `nonRtMutex_` 串行化保护下完成非 RT prepare、publish，再将 slot token 与同一条 command 一起入队。
- `acquireReadyAt(index)` 按命令指定索引认领，不再扫描任意 Ready 槽；增加 `cancelBuild()` / `cancelReady()`，覆盖准备失败和 command queue 满。
- RT 安装只绑定 slot 内 ring/transient 指针；slot index 保存在 Voice 中。
- Voice 被 stealing 覆盖前释放旧 slot；正常 render 完成后释放；`ALL_NOTES_OFF` / `STOP_PLAYBACK` 通过 choke 结束后走同一 render 完成回收路径；`prepare()` reset 前先回收。
- 若命令引用的 slot 未 Ready 或准备态 sample rate 与当前引擎不一致，确定性丢弃该命令，不退回昂贵 RT 初始化。
- 新增 `PreparedVoiceCommandLifecycle` host test：填满 32 个待消费 prepared command，验证第 33 个被拒绝；render 完成后再次填满，验证槽位已全部回收。

**C 尚未关闭的范围**：

1. 当前只把外部 `PLUCK_NOTE + EXACT_PITCH` 接入 prepared slot；普通 PLUCK 的无采样 fallback 和 `STRUM_CHORD` 的六音展开仍需接入批量准备/事件化队列。
2. 当前回收通过固定 Voice slot index 完成；需继续覆盖 queue teardown、引擎销毁/重建并发和更全面的 Voice-stealing/rapid retrigger 压力。
3. 当前没有单独的 prepared-drop telemetry counter；测试能验证拒绝行为，但生产诊断计数仍待补。

### W0-01-D：EventScheduler 采样事件快路径（实现切片）

对 `sampleZone != nullptr` 且采样长度足以覆盖 230ms period-capture 窗口 + 最长 waveguide delay capture 的 Voice：

- `noteOn()` 仍计算标量模式参数，但跳过谐波 ring 激励填充和 transient 构造。
- 将两个 ring cursor/filter history 初始化为 period-capture 所需的起点；真实采样先写入 ring，后续交接阶段再读取 waveguide。
- 短于 `230ms + (kMaxDelayLine-4)/outputSampleRate` 的 sample zone 保留原完整初始化路径，避免未完整捕获时从未初始化 ring 进入 handoff。
- 该优化由统一 `triggerNote()` 承接，因此适用于 EventScheduler 触发的采样命中和 STRUM 中的采样命中，不需要为 16K 计划事件保存完整 DSP 状态。

**D 尚未关闭的范围**：

1. EventScheduler 无采样命中时仍走 inline ring/transient 构造；尚无有界 look-ahead worker / 计划模板机制。
2. ExactPitch 计划事件目前没有独立的 event-to-slot 映射；本轮精准 slot 只用于外部 PLUCK command。
3. 采样 fast path 依赖当前 SampleZone 在播放期的存储生命周期；W0-03 未完成前，不得宣称 SampleBank 热切换与 Voice 引用安全。
4. 需要新增 sample-backed fast-path 对照测试，覆盖长/短 sample、FRET_NOISE、PALM_MUTE、HARMONIC、sample tail handoff 和 bank swap。

因此本轮是 C/D 的可验证实现切片，不是 C/D 全项完成，也不满足第 6 节“所有 RT noteOn 都不再执行昂贵构造”的最终验收。
## 5. 实施分解

| 子项 | 交付 | 验证 |
|---|---|---|
| W0-01-A | 准备态数据结构、固定槽池、所有权状态机 | 状态转换单测、队列满/取消/回收测试 |
| W0-01-B | WaveguideStringVoice 拆分 prepare/install，移出 ring/transient 构造 | 新旧输出 null/diff 对照、固定音高/力度/音区测试 |
| W0-01-C | 外部 ExactPitch PLUCK 与 STRUM_CHORD 非 RT 批量准备已接线；普通非 ExactPitch 外部 PLUCK fallback 仍待补 | 精准 slot、整批拒绝/回收、voice stealing/结束回收、命令队列满和 TSan |
| W0-01-D | Sample-backed fast path + 有界 look-ahead worker + generation/event/loop occurrence slot 映射已实现；欠载显式 miss，不在 RT 回退构建 | 事件 sample offset、loop identity、worker 欠载、RT alloc=0、计划替换/seek/参数变更 |
| W0-01-E | callback 计时与最坏负载门禁 | P50/P95/P99/P99.9/max、deadline、XRun；设备门禁另在 Wave 1 完成 |

## 6. 验收门槛

- RT callback 不再调用 `setupModeParameters(initRing=true)` 或 `buildTransient()`。
- 手动命令和 EventScheduler 两条路径都消费已准备状态。
- RT 路径无锁、无堆分配、无文件/解码 I/O、无等待。
- 队列/槽池耗尽行为可预测并有诊断计数；不得静默丢音或执行高成本 fallback。
- 事件 sample offset 不变；若因准备未完成无法按时触发，必须计为 missed/deferred event 并使验收失败，不能通过整体延迟隐藏。
- 六弦扫弦、最大复音、快速重复音、混合声部和计划循环压力测试通过。
- Host 报告 callback P50/P95/P99/P99.9/max；真实设备仍需满足 Task Book 的 P99.9 ≤ callback 周期 50%、max ≤ 80%，并连续压力运行 30 分钟。
- 对照输出的频率、包络和波形差异有明确阈值；不得仅凭“听起来一样”通过。

## 7. 当前状态与未决事项

本 ADR 是基于当前源码调用链的架构方案，不是实现完成声明。实现前仍需在代码中确认：
- `PlanSlot` 的完整定义、内存预算及其四槽复用/并发规则；
- `TriggeredEventItem` 到原始事件索引的传递方式；
- `SampleBank` storage/zone 所有权与正在播放 Voice 的关系；
- `enqueueCommand()` 的真实生产者模型与队列满处理；
- Android callback 的实际 block/burst 配置和计时采样开销。

这些事项必须通过源码、测试和 CI 证据关闭后，才能将 W0-01 标为完成。


## 8. 第二轮源码核验补充（2026-12-10）

已进一步读取 `PlanSlot`、`TriggeredEventItem`、`SampleBank` 和完整调度分发路径，确认以下实现约束：

1. `PlanSlot` 当前每个槽预分配 `kMaxPlanEvents=16384` 个 `EventRecord`；共 `kPlanSlotCount=4` 个槽。若为每个事件直接内嵌两个 2048-float ring 与 1024-float transient，单个计划的准备态就会达到数百 MB 量级，不可接受。
2. `TriggeredEventItem` 目前只保存 `sampleOffsetInBlock` 和事件副本，没有原始事件索引。因此若采用 PlanSlot 共享模板，必须增加稳定的 event index/template index 传递，不能按事件值反查（重复音符会有歧义）。
3. `EventScheduler::advanceBlock()` 支持 loop seek 和循环回绕；准备态映射必须与原始事件索引绑定，循环播放可复用同一不可变模板。
4. `SampleBank::findZone()` 返回 active storage 内部的裸 `SampleZoneData*`；`WaveguideStringVoice` 在播放期直接持有该指针。当前 `SampleBankStorage` 只有 active/retired 快照，没有 zone 独立引用 token。故 W0-01 的准备状态不得跨线程携带这个裸指针，也不得在本任务中自行引入未经验证的共享所有权析构。
5. `enqueueCommand()` 当前用 `nonRtMutex_` 串行化 producer 后写 SPSC command queue；新准备队列必须保持同样的 producer 约束，且命令与准备槽的绑定需要单一队列记录或等价的原子关联。
6. `triggerStrum()` 在 RT 侧将一个 chord 命令展开为多次 `triggerNote()`；因此不能只准备单个 PLUCK_NOTE，还需在非 RT 侧把 STRUM_CHORD 展开成有序的 note requests，保留每个音的 offset/jitter/velocity/pan 语义，或设计有界的批量准备接口。

**由此收敛的实现选择**：计划播放采用“每个计划槽有限容量的去重模板表 + 每事件轻量 template index”；外部 PLUCK/STRUM 命令采用“命令与准备槽索引一体化的固定容量队列”。模板容量、命令队列容量、准备失败策略必须在代码中显式定义并压力验证。此方案避免每事件复制完整 DSP 状态，同时覆盖两条 RT 入口。


## 9. 实施进度更新（2026-12-10）

### W0-01-A：第一批基础设施已提交

新增：
- `engine/include/PreparedVoiceState.h`：固定布局的 `PreparedVoiceState`，包含两个模式的固定 delay ring、transient buffer 和初始化标量；明确不携带 `SampleZoneData*`。
- `PreparedVoicePool<Capacity>`：固定容量槽池，使用 `FREE → BUILDING → READY → RT_OWNED → FREE` 状态转移；publish/acquire 使用 release/acquire 语义；RT 获取和归还均为固定上界扫描，无锁、无分配、无等待、无 payload copy。
- `host_tests/PreparedVoicePoolTest.cpp`：覆盖发布可见性、所有权交接、槽位回收和容量耗尽。
- Host CMake 注册 `PreparedVoiceOwnership` 测试。

**范围声明**：这只是 W0-01-A 的基础设施切片。当前 `WaveguideStringVoice::noteOn()` 仍在 RT 路径中执行 ring 初始化与 transient 构造；尚未完成 prepare/install 接线，也未解决计划事件、STRUM 批处理和 SampleBank 生命周期。因此 W0-01 仍未通过，不能用于发布验收。



### W0-01-A 并发测试补充

在基础所有权测试之上，新增真实双线程 SPSC 发布压力测试（100,000 次交接）：
- Producer 在线程 A 获取 BUILDING 槽，写入序号、采样率、频率和两个 ring 哨兵值，再 release-publish。
- Consumer 在线程 B acquire-consume，逐项核对同一序号对应的全部字段，再 release-return。
- 测试校验消费序号严格递增、无重复/跳号/撕裂读取，并核对总 checksum。
- Host CMake 显式链接 Threads::Threads。

该测试是内存可见性与所有权交接的宿主机压力验证，不等同于 ThreadSanitizer，也不替代 Android 设备上的 callback 压测。当前 commit 尚未取得 GitHub Actions 结果；CI 以 PR 触发后结果为准。

### W0-01-A 后续必须补齐

- 将 pool 状态机测试扩展到非法状态转换、重复 publish/release、并发可见性与压力循环。
- 明确生产者线程约束，并在调用点证明非 RT 侧串行化。
- 对槽池容量按最大同时待消费命令、Voice 持有时长和计划模板独立预算；当前模板仅是基础数据结构，不是最终容量承诺。

## 10. STRUM 批量准备进度（2026-12-10）

在 W0-01-C 外部 ExactPitch PLUCK 精准绑定基础上，新增 STRUM_CHORD 的非 RT 批量准备切片：

- enqueueCommand(STRUM_CHORD) 在 producer 侧按与 RT 相同的上/下扫弦音符排序和弦展开，逐音构建 PreparedVoiceState。
- 最多 6 个 slot index 使用 EngineCommand.i0 的 30 bit 紧凑编码传递；transpose 的保留位标识该命令携带 prepared batch，不改变 EngineCommand 固定 32-byte 布局。
- 批次采用 all-or-nothing：pool 不足、任一 slot 构建失败、publish 失败或 command queue 满时，回收已取得的 Building/Ready slots，不允许半批命令进入 RT。
- RT 展开时按 note index 精准认领 slot；Voice 正常结束、被 stealing 覆盖或准备态校验失败时沿用既有释放路径。
- PreparedVoiceState 保存的 RR seed 用于恢复准备时 ring 激励参数，避免安装时使用另一组 RR 参数。

新增 host 生命周期覆盖：5 个六音和弦占用 30 slots 后，第 6 个和弦必须整批拒绝；render 消费后再次入队必须成功。

尚未关闭：当前测试验证 pool 耗尽/回收与批次拒绝，但还需补充 command queue 满、publish 失败注入、rapid strum/voice stealing、音频波形 parity 与 TSan 压力。该切片不能单独证明所有 STRUM 实时路径已零分配。

## 11. EventScheduler 无采样 fallback：实现与边界（2026-12-10）

**实现状态：代码已接入，Host 验证通过；Android Gate 以最新 CI 为准。**

### 11.1 数据与所有权

- `TriggeredEventItem` 新增 `eventIndex`、`loopEpoch`、`generation` 和 `occurrenceId`。Occurrence ID 由 loop epoch 与原始事件索引组合，重复音符不再依赖事件值反查。
- `PlanSlot` 增加 worker reader refcount。RT 发布 look-ahead snapshot 前取得引用，worker 完成或丢弃 snapshot 后归还；plan loader 只复用非 active、非 pending 且无 worker reader 的槽位。
- Snapshot queue 为 RT→worker 的固定容量 SPSC；PreparedEvent queue 为 worker→RT 的固定容量 SPSC；RT 侧另有固定数组 cache。队列和 cache 均不在 callback 分配。
- Prepared descriptor 绑定 `generation + scheduleRevision + loopEpoch + eventIndex + occurrenceId`，slot 只能由完全匹配的调度事件认领。

### 11.2 Worker 与播放策略

- Worker 使用独立 `std::thread`，每个 snapshot 向前模拟 16 个 callback sub-block，最大每块 `kSubBlockFrames=512`；在非 RT 线程构建无可用 sample zone 的 LEAD/GUITAR/BASS waveguide ring 与 transient。
- Sample-backed 事件继续走原有 SampleZone 路径，不占 prepared slot；worker 在非 RT 锁保护下检查 sample availability，但不把 `SampleZoneData*` 放进 prepared state。
- Ring excitation 由事件音高、articulation 和确定性 event-derived RR seed 构建；gain、pan、duration、polyphony 等 callback 动态标量仍由 `noteOn()` 按事件实际触发时参数计算，prepared install 只复用 ring/transient，并重算轻量 mode scalar。
- 首次启动或 seek/参数/采样库/音色 revision 变化后，Scheduler 暂停推进，直到 worker 为当前 revision 完成首个 look-ahead snapshot。恢复后事件仍由原 Scheduler 计算 sample offset，不把整批事件整体平移。
- Worker 欠载、pool exhaustion 或 descriptor queue 满时不在 RT 线程做昂贵构造。无 sample zone 且无匹配 slot 的事件记 `schedulerPreparedMissCount` / `schedulerLookAheadUnderrunCount` 并跳过；Sample-backed 事件仍可正常播放。
- `renderOfflineInterleavedStereo()` 仅供离线 renderer 使用，在 callback 外等待 worker；真实 callback 仍不等待、不锁、不分配。

### 11.3 失效与循环

- Plan replacement 由 generation 隔离；seek/参数修改由 loop epoch 与 schedule revision 隔离。
- SampleBank load/register/commit/clear、sample-rate reconfigure、guitar timbre change 会递增 schedule revision 并清空 ready generation；worker 重新评估 sample availability。 Readiness 同时记录 `readyGeneration + readyRevision`，消费门禁以稳定双读确认当前 revision，避免 worker 最终 publish 与非 RT 配置变更交错时把旧准备态误判为 ready。
- stale descriptor 由 RT 侧 `discardReadyFromRealtime()` 回收；PlanSlot 复用受 worker reader refcount 保护。
- Loop 未来 epoch 的 descriptor 可以留在 cache；已过期 epoch 会被丢弃。Loop wrap 不改变事件 sample offset 计算。

### 11.4 自动化验证

新增 Host tests：
1. `SchedulerLookAheadEventIdentity`：验证 48 kHz / 120 BPM / 960 PPQ 下 tick 10 对应 block offset 250，并验证 loop epoch 和 occurrence ID。
2. `SchedulerLookAheadRealtimeAndUnderrun`：验证 tick-zero event 通过精确 slot 播放、没有 prepared miss、输出非静音；新增 tick 10 与 tick 0 的端到端波形平移对照，确认事件延后 250 samples 而音频内容保持对齐；暂停 worker 后推进超过 look-ahead horizon，确认 miss/underrun 计数上升且 callback allocation count 为 0。
3. 原有 `GuitarEngineOfflineSuite` 改走 offline driver，验证高速离线渲染不依赖后台 worker 的实时调度速度。

代码与测试 commit `65fefebdc35d345e2c2cfe196ced792597fb6afd` 的 CI run `48491452598` 已三 Gate 全部通过：C++ Host CTest 6/6、Python Gate、Android NDK/Kotlin Gate。Android 日志确认 Daishu Debug build 与 Makam Debug build 均 `BUILD SUCCESSFUL`。

### 11.5 未关闭边界

- 普通非 ExactPitch 外部 `PLUCK_NOTE` 尚未全部迁移到 prepared fallback；本 ADR 不宣称所有 noteOn 都已离开 RT 初始化。
- W0-03 SampleBank storage lifetime protocol 仍未完成。revision invalidation 解决的是 look-ahead 准备态陈旧问题，不等于 SampleZone 裸指针在 Voice 播放期的生命周期已安全。
- 需要补充高密度事件、rapid loop/seek/plan replacement、sample-bank swap race、TSan 和真机 callback P99.9/XRun 压测。
- Worker horizon 固定为 16 个 sub-block、pool 固定 32 slots；密集事件超过可用 prepared 容量时会显式 miss，不能据此宣称任意密度都无丢音。

**裁决**：Scheduler 无采样 fallback 已完成第一版有界 look-ahead 实现与 Host 自动化验证；W0-01 整体仍未完成，PR #3 继续保持 Draft，直到普通外部 PLUCK fallback、W0-03 生命周期和硬件实时门禁关闭。


### 11.6 并发 readiness 修正（2026-12-10）

独立复核发现，若 worker 在非 RT 配置变更清空 ready generation 与 schedule revision 递增之间完成旧 snapshot 的最后一次检查，单独按 generation 发布 readiness 可能留下过期 ready 标记。现已增加 `schedulerReadyRevision_`：worker 先发布 revision 再发布 generation；callback/offline driver 同时核对 active generation、ready generation、active revision、ready revision，并对 revision 做前后稳定读取。旧 revision 的 worker 结果无法打开新 revision 的播放门禁。
