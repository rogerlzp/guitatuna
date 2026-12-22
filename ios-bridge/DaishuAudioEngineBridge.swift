import Foundation
import AVFoundation
import CDaishuAudioEngine

/// DaishuTuner iOS / macOS 跨端音频引擎桥。
///
/// 通过 `AudioEngineCBridge.h` 的纯 C ABI 驱动共享 C++17 guitatuna 引擎：
/// - 对齐 `sampleRate` 与 `AVAudioFormat`（消除非 48kHz 速率失配）；
/// - `AVAudioSourceNode` 实时回调使用非阻塞 `renderLock.try()`（竞争时输出静音帧，杜绝优先级反转与阻塞）；
/// - 延迟挂载音频节点至 `start()`，支持无硬件环境下 `renderOfflineInterleaved` 离线单测。
public final class DaishuAudioEngineBridge {

    public enum TimbreMode: Int32 {
        case auto = 0
        case nylon = 1
    }

    public let sampleRate: Double
    public private(set) var isRunning = false
    private var nodeAttached = false

    public var xrunCount: Int64 {
        renderLock.lock()
        defer { renderLock.unlock() }
        guard let engine = engine else { return 0 }
        return daishu_engine_get_xrun_count(engine)
    }

    private let engine: OpaquePointer?
    private let avEngine = AVAudioEngine()
    /// 保护 C 引擎句柄生命周期；渲染回调内仅允许非阻塞 `try()`。
    private let renderLock = NSLock()

    public init(sampleRate: Double = 48000) {
        let resolvedSr = sampleRate > 0 ? sampleRate : 48000
        self.sampleRate = resolvedSr
        self.engine = daishu_engine_create(Int32(resolvedSr))
    }

    deinit {
        stop()
        renderLock.lock()
        if let engine = engine {
            daishu_engine_destroy(engine)
        }
        renderLock.unlock()
    }

    // MARK: - 生命周期

    public func start() throws {
        guard engine != nil else {
            throw NSError(domain: "DaishuAudioEngineBridge", code: -1, userInfo: [
                NSLocalizedDescriptionKey: "engine handle is nil"
            ])
        }
        if isRunning { return }
        if !nodeAttached {
            try attachSourceNode()
        }
        try avEngine.start()
        isRunning = true
    }

    public func stop() {
        if !isRunning { return }
        avEngine.stop()
        isRunning = false
    }

    // MARK: - 内容加载（非实时线程调用）

    @discardableResult
    public func loadGbank(_ data: Data) -> Bool {
        renderLock.lock()
        defer { renderLock.unlock() }
        guard let engine = engine, !data.isEmpty else { return false }
        return data.withUnsafeBytes { ptr -> Bool in
            guard let base = ptr.baseAddress else { return false }
            return daishu_engine_load_gbank(
                engine, base.assumingMemoryBound(to: UInt8.self), data.count
            ) != 0
        }
    }

    @discardableResult
    public func loadPlanGpl1(
        _ data: Data,
        loopStart: Int32,
        loopEnd: Int32,
        speed: Double = 1.0,
        transpose: Int32 = 0,
        muteMask: UInt8 = 0
    ) -> Bool {
        renderLock.lock()
        defer { renderLock.unlock() }
        guard let engine = engine, !data.isEmpty else { return false }
        return data.withUnsafeBytes { ptr -> Bool in
            guard let base = ptr.baseAddress else { return false }
            return daishu_engine_load_plan_gpl1(
                engine, base.assumingMemoryBound(to: UInt8.self), data.count,
                loopStart, loopEnd, speed, transpose, muteMask
            ) != 0
        }
    }

    // MARK: - 演奏控制

    public func pluckNote(
        stringIndex: Int32,
        midiNote: Int32,
        velocity: Float,
        timbreMode: TimbreMode = .auto,
        targetHz: Float = 0,
        exactPitch: Bool = false
    ) {
        renderLock.lock()
        if let engine = engine {
            daishu_engine_pluck_note(
                engine, stringIndex, midiNote, velocity,
                timbreMode.rawValue, targetHz, exactPitch ? 1 : 0
            )
        }
        renderLock.unlock()
    }

    public func setPlaying(_ playing: Bool) {
        renderLock.lock()
        if let engine = engine {
            daishu_engine_set_playing(engine, playing ? 1 : 0)
        }
        renderLock.unlock()
    }

    /// 离线确定性渲染交错双声道 Float32 PCM（供宿主测试与无硬件校验使用）。
    public func renderOfflineInterleaved(frames: Int32) -> [Float] {
        guard frames > 0, let engine = engine else { return [] }
        var buffer = [Float](repeating: 0, count: Int(frames) * 2)
        renderLock.lock()
        buffer.withUnsafeMutableBufferPointer { ptr in
            daishu_engine_render_interleaved_f32(engine, ptr.baseAddress, frames)
        }
        renderLock.unlock()
        return buffer
    }

    // MARK: - AVAudioEngine 接线

    private func attachSourceNode() throws {
        guard let format = AVAudioFormat(
            commonFormat: .pcmFormatFloat32,
            sampleRate: sampleRate,
            channels: 2,
            interleaved: true
        ) else {
            throw NSError(domain: "DaishuAudioEngineBridge", code: -2, userInfo: [
                NSLocalizedDescriptionKey: "failed to create AVAudioFormat for sampleRate=\(sampleRate)"
            ])
        }

        let sourceNode = AVAudioSourceNode(format: format) { [weak self] _, _, frameCount, audioBufferList -> OSStatus in
            let ablPointer = UnsafeMutableAudioBufferListPointer(audioBufferList)
            guard let out = ablPointer.first else { return noErr }
            let frames = Int(frameCount)

            guard let self = self, let engine = self.engine else {
                if let data = out.mData {
                    memset(data, 0, Int(out.mDataByteSize))
                }
                return noErr
            }

            // Real-time thread must never block on control-thread lock.
            guard self.renderLock.try() else {
                if let data = out.mData {
                    memset(data, 0, Int(out.mDataByteSize))
                }
                return noErr
            }
            defer { self.renderLock.unlock() }

            if let floatPtr = out.mData?.assumingMemoryBound(to: Float.self) {
                daishu_engine_render_interleaved_f32(engine, floatPtr, Int32(frames))
            }
            return noErr
        }

        avEngine.attach(sourceNode)
        avEngine.connect(sourceNode, to: avEngine.mainMixerNode, format: format)
        nodeAttached = true
    }
}
