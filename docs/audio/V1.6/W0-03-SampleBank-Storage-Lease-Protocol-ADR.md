# W0-03 ADR：SampleBank Storage Lease 与非 RT 回收协议

- 状态：Implementation and automated validation complete（PR #10 已合并；独立复审记录待补；W1 真机性能门禁独立跟踪）
- 日期：2026-12-10
- 基线：`main@2f43f27c2c7256fdf2c8672808099f64a5b3dda5`，实现分支从 W0-03 保守修补提交继续演进
- 关联：Audio V1.6 Task Book / W0-03；PR #8（保守修补）；PR #10（lease 协议）

## 1. 问题与目标

`SampleBank::findZone()` 原先返回指向 active snapshot 内部 `SampleZoneData` 的裸指针。发布新 snapshot 后，旧 snapshot 被放入 retired list；但正在播放的 Voice 仍可能跨多个 callback 读取旧 `pcmMono`。全局 `activeVoices` 快照、RT epoch 和固定等待时间无法证明某个具体 Storage 已无人引用，也无法关闭“读取 active 指针与增加引用计数”之间的竞争窗口。

本 ADR 的目标：

1. 每次 SampleBank 查找都获得对**具体 Storage 代际**的拥有型 lease。
2. lease 覆盖查找、Voice 安装、完整 PCM 播放及 Voice stealing / choke / EOF 生命周期。
3. 旧 Storage 只有在没有正在进行的 acquisition、且该 Storage 的 lease 数为零时才能回收。
4. 任何 Storage/PCM 析构都只发生在非 RT 回收线程。
5. 单次换库后即使没有下一次换库，也能在最后一个 lease 释放后自动回收。

## 2. 决策

采用：

- 不可变 `SampleBankStorage` 快照；
- 一个短暂的全局 acquisition gate；
- 每个 Storage 独立的原子 lease 计数；
- move-only `SampleZoneLease`；
- SampleBank 自有非 RT reclaimer thread；retired Storage 采用 intrusive linked list，publication 时不为 retired-list 节点额外分配内存。

不使用在 RT 最后一次释放时触发析构的 `shared_ptr`，也不依赖固定 10 秒 grace period。

### 2.1 Storage acquisition

`SampleBank::pinActiveStorage()` 的操作顺序：

1. `acquiringReaders_.fetch_add(1, seq_cst)`；
2. `activeStorage_.load(seq_cst)`；
3. 若非空，对该 Storage 的 `leaseCount.fetch_add(1, seq_cst)`；
4. `acquiringReaders_.fetch_sub(1, seq_cst)`；
5. 在已 pin 的不可变 Storage 上执行 zone 查找，并返回 move-only lease。

acquisition gate 只覆盖“读取 active 指针并增加 Storage lease”的短窗口，不覆盖整个 PCM 播放周期。成功返回的 lease 持续 pin 住对应 Storage。

### 2.2 Publication 与 reclamation

发布线程以 `seq_cst exchange` 将新 Storage 设置为 active，并把旧 Storage 放入受 mutex 保护的 retired list。

非 RT reclaimer 每 20ms 扫描 retired list。仅当：

- `acquiringReaders_ == 0`；
- 该 retired Storage 的 `leaseCount == 0`；

才执行 `delete` 并移除该 Storage。

reclaimer 在持有 retired-list mutex 时再次检查 acquisition gate。新 acquisition 若发生在旧 Storage 已从 active 发布出去之后，只能取得新 Storage；若它在 exchange 之前取得旧 Storage，则必须先增加旧 Storage lease，reclaimer 会观察到非零 lease 或 acquisition gate。

### 2.3 内存序证明概要

所有参与安全判定的操作——active pointer load/exchange、acquisition gate 增减、Storage lease 增减与 reclaimer 检查——使用 sequentially consistent 原子操作，建立单一全序。

对任何一次 acquisition：

- 若其 gate increment 排在 reclaimer 的第二次 gate check 之前，则 reclaimer 必须观察到 acquisition 尚未退出，或观察到其已完成的 Storage lease increment；
- 若其 gate increment 排在 reclaimer 检查之后，则该 acquisition 发生时旧 Storage 已经从 active pointer 移除，只能加载新 Storage；
- 若 acquisition 在 publication 之前加载到旧 Storage，则 lease increment 在退出 gate 之前完成，旧 Storage 不可能满足 leaseCount 为零。

因此，reclaimer 不会在 acquisition 成功 pin 旧 Storage 后释放它。此证明依赖所有访问都通过 `acquireZone()/pinActiveStorage()`，不允许绕过 lease API 缓存裸指针。

## 3. Voice 所有权接线

### 3.1 Guitar / Bass

`AudioEngineCore::triggerNote()` 通过 `SampleBank::acquireZone()` 获取 lease，并将其 move 到 `WaveguideStringVoice::noteOn()`。Voice 同时保存 zone pointer（仅作 lease 内部的非拥有访问句柄）和 lease。

lease 在以下路径释放：

- Voice 正常 render 到 EOF；
- choke 渐隐结束；
- Voice reset；
- Voice stealing 后被新音符覆盖。

`WaveguideStringVoice::renderBlock()` 在最后一次 PCM 读取完成后立即释放 lease。非 RT reclaimer 随后才可能释放对应 Storage。

### 3.2 Percussion

`AudioEngineCore::triggerDrum()` 对 SampleBank percussion zone 获取 lease，并 move 到 `DrumPlaybackVoice`。该 Voice 在播放期间持有 lease，在 EOF、choke 完成或 reset 时释放。

如果 percussion zone 不存在，则回退到 `DrumSynthBank` 自己拥有的生成缓冲区，不持有 SampleBank lease。两个缓冲区所有权域明确分离。

### 3.3 其他查找

- Scheduler look-ahead worker 使用短生命周期 lease 完成存在性检查；检查结束即释放。
- `hasInstrument()` 与 `zoneCount()` 在扫描期间临时 pin active Storage。
- 生产代码和 host tests 不再使用裸指针 `findZone()` API。

## 4. RT 约束

Audio callback 中允许：

- 固定次数的 32-bit 原子增减/读取；
- move-only lease 的指针转移；
- lease 结束时一次原子 decrement。

Audio callback 中禁止：

- mutex / condition variable；
- 等待 reclaimer；
- heap allocation；
- Storage / vector / PCM 析构；
- 通过 shared ownership 最后一次释放触发任意析构。

Storage 的实际 `delete` 和 PCM vector 析构由 SampleBank 的非 RT reclaimer 执行。

头文件对 `std::atomic<uint32_t>::is_always_lock_free` 加静态断言，避免目标平台把计数操作实现成内部锁。

## 5. 生命周期边界

- SampleBank Storage 发布后不可变；builder 只在非 RT 控制路径修改。
- SampleZoneLease 是 move-only，不允许复制或隐式共享。
- lease 不得比 SampleBank 本身活得更久。
- AudioEngineCore 销毁前，音频流必须先停止并 join callback；引擎成员销毁顺序保证 Voices 先于 SampleBank 析构。
- SampleBank 析构不支持与 callback 或外部 bank mutation 并发执行；这是 Engine owner 的 shutdown 前置条件。
- 已核对 Android owner 链：JNI `nativeDestroy()` 先调用 `OboeAudioDriver::stopAndClose()` 再 delete driver；driver 的 `stopAndClose()` 先停止并 join control worker，再对 stream 执行 `requestStop()` 与 `close()`；`AudioEngineCore core_` 是 driver 首个成员，因此在 stream close 和其余成员销毁之后最后析构。该源码顺序满足“先关闭音频流，再析构 Voice/SampleBank”的设计前置条件；仍需通过 Android Gate 和设备运行验证关闭过程没有 callback 并发残留。
- `retiredAtSample/retiredAtEpoch` 不再参与安全判定；安全性来自 acquisition gate + per-storage lease count。

## 6. 测试

PR #10 的 `SampleBankLifetimeSuite` 覆盖：

1. 单次 Storage swap 后不再进行后续 bank mutation；
2. 活跃 lease 持有期间，旧 PCM 仍可读且 retired Storage 不回收；
3. 最后一个 lease 释放后，后台 reclaimer 自动回收；
4. Guitar Voice 在 SampleBank swap 后持续播放旧 PCM，直到 EOF 才允许回收；
5. DrumPlaybackVoice 播放 SampleBank percussion PCM，直到 EOF 才允许回收；
6. 并发 lookup 与重复 publication / clear 压力；
7. 活跃 Guitar/Drum Voice 跨多次 Storage publication 仍固定 pin 住第一代 Storage；
8. FRET_NOISE 拒绝安装路径立即释放不匹配的 lease；
9. 所有 lease 释放后 retired list 最终归零。

CI 证据（run 48508801518，source head `04b097904eef504c1239ac89c170cbb5a29775e0`）：
- C++17 Host build、CTest 与 bundled gbank offline render：通过；
- Python Clean-Room Gate：通过；
- SampleBank ASan/UBSan：通过；
- SampleBank TSan：通过；
- Android NDK/Kotlin：通过；Daishu 与 Makam Debug APK 构建、Kotlin unit tests 和 artifact upload 均完成。

合并记录：PR #10 已合并至 `main`，merge commit `ca90e42c0c8f32840f7d64d6e8b5a7103d1c7fa1`。CI 结果对应合并前测试源码 head；合并后应确认 `main` 未出现额外源代码差异。

源码审计：
- AudioEngineCore 的 SampleBank lookup 只通过 acquireZone；EngineOfflineBenchTest / PreparedVoiceInstallTest 已迁移，审计文件中无旧 findZone 调用。
- Guitar/Bass、SampleBank percussion、scheduler look-ahead、hasInstrument/zoneCount 均纳入 lease 生命周期。
- JNI nativeDestroy → OboeAudioDriver::stopAndClose → requestStop/close stream → AudioEngineCore 最后析构的 owner 顺序已核对。
- PR #8 已关闭并标记由 PR #10 supersede。

剩余执行项与边界：
- PR #10 已合并；当前没有记录到独立外部 Review submission。建议将本 ADR 交由非实现者做一次只读复核，重点核对内存序证明、lease 覆盖面、析构顺序与 callback 约束；不得把 PR 合并等同于独立审查通过。
- 真实 Android callback P99.9 / max / XRun 与 lease atomic cache-coherence 测量仍属于独立 W1 真机门禁，不阻塞本协议的代码实现与自动化验证状态。

## 7. 风险与限制

- acquisition gate 是全局短临界区计数，所有 acquisition 都会争用同一个原子缓存行；它不阻塞，但高并发压力下可能增加 cache-coherence 成本。需在真实设备测量。
- reclaimer 以 20ms 周期扫描，释放后存在最多一个扫描周期左右的正常滞后；这不是安全 grace period。
- retired list 在长期持有 lease 时可能增长；应增加高水位诊断，并在压力测试中检查内存上界。不能为了限制 list 长度而强制回收活跃 Storage。
- 若未来出现新的 SampleBank PCM 消费者，必须使用 lease 并增加生命周期测试；禁止新增裸指针逃逸。
- 当前实现的内存序证明是源码协议证明概要，仍需独立审查和 TSan/ASan 实证；PR #10 通过 CI 前不能关闭 W0-03。

## 8. 完成标准

W0-03 Storage 保护协议只有在以下条件全部满足后才能关闭：

- [ ] PR #10 最新 head C++ Host、Android NDK/Kotlin、Python CI 全通过；
- [ ] 独立审查确认全部 SampleBank 查找/PCM 消费路径均受 lease 保护；
- [ ] ASan / TSan 或等价 Sanitizer 报告无 use-after-free / data race；
- [ ] 单次 swap、重复 swap、活跃 guitar/drum voice、并发查找与 shutdown 测试通过；
- [ ] RT callback 无锁、无分配、无析构的源码审计通过；
- [ ] SampleBank shutdown 前置条件写入 Engine / Oboe owner 文档并验证。

**独立 W1 设备门禁（不阻塞 Storage 内存安全协议关闭）**：真实 Android callback P99.9 / max / XRun 和 lease atomic cache-coherence 成本仍需真机测量；不得由 Host/Sanitizer CI 替代。

当前结论：协议实现、Voice 所有权接线、自动化测试、Android 构建及 Sanitizer 门禁均已完成，PR #10 已合并。W0-03 可标记为“实现与自动化验证完成”；独立只读复审仍需补档，W1 真机性能测量另行跟踪。不得把本结论扩大为真实设备 RT 性能通过或 V1.6 商业音频验收通过。
