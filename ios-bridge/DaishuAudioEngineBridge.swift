import Foundation
import AVFoundation

/// DaishuTuner iOS 音频引擎桥。
///
/// 通过 `AudioEngineCBridge.h` 的纯 C ABI 驱动 guitatuna 引擎：
/// `AVAudioEngine` + `AVAudioSourceNode` 提供实时渲染回调，
/// 回调内仅调用 `daishu_engine_render_interleaved_f32`（引擎侧严格零堆分配）。
///
/// 使用方式：
/// ```swift
/// let bridge = DaishuAudioEngineBridge(sampleRate: 48000)
/// try bridge.start()
/// bridge.pluckNote(stringIndex: 1, midiNote: 64, velocity: 100)
/// ```
public final class DaishuAudioEngineBridge {

    public enum TimbreMode: Int32 {
        case auto = 0
        case nylon = 1
    }

    public private(set) var isRunning = false
    public var xrunCount: Int64 {
        renderLock.lock()
        let count = daishu_engine_get_xrun_count(engine)
        renderLock.unlock()
        return count
    }

    private let engine: DaishuEngineHandle?
    private let avEngine = AVAudioEngine()
    /// 保护 C 引擎句柄生命周期；渲染回调与加载/拨弦控制互斥。
    private let renderLock = NSLock()

    public init(sampleRate: Double = 48000) {
        let sr = sampleRate > 0 ? Int32(sampleRate) : Int32(48000)
        engine = daishu_engine_create(sr)
        guard engine != nil else { return }
        attachSourceNode()
    }

    deinit {
        stop()
        renderLock.lock()
        daishu_engine_destroy(engine)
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
        daishu_engine_pluck_note(
            engine, stringIndex, midiNote, velocity,
            timbreMode.rawValue, targetHz, exactPitch ? 1 : 0
        )
        renderLock.unlock()
    }

    public func setPlaying(_ playing: Bool) {
        renderLock.lock()
        daishu_engine_set_playing(engine, playing ? 1 : 0)
        renderLock.unlock()
    }

    // MARK: - AVAudioEngine 接线

    private func attachSourceNode() {
        let format = AVAudioFormat(
            commonFormat: .pcmFormatFloat32,
            sampleRate: 48000,
            channels: 2,
            interleaved: true
        )!

        let sourceNode = AVAudioSourceNode(format: format) { [weak self] _, _, frameCount, audioBufferList -> OSStatus in
            guard let abl = audioBufferList, abl.pointee.mNumberBuffers > 0 else { return noErr }
            let out = abl.pointee.mBuffers[0]
            let frames = Int(frameCount)

            guard let self = self, let engine = self.engine else {
                if let data = out.mData {
                    memset(data, 0, Int(out.mDataByteSize))
                }
                return noErr
            }

            self.renderLock.lock()
            daishu_engine_render_interleaved_f32(
                engine, out.mData?.assumingMemoryBound(to: Float.self), Int32(frames)
            )
            self.renderLock.unlock()
            return noErr
        }

        avEngine.attach(sourceNode)
        avEngine.connect(sourceNode, to: avEngine.mainMixerNode, format: format)
    }
}
