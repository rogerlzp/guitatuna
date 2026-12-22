import XCTest
@testable import DaishuAudioEngineBridge

final class DaishuAudioEngineBridgeTests: XCTestCase {

    func testNon48kSampleRateInitializationAndOfflineRenderProducesAudio() {
        let bridge = DaishuAudioEngineBridge(sampleRate: 44100)
        XCTAssertEqual(bridge.sampleRate, 44100, accuracy: 0.1)
        XCTAssertEqual(bridge.xrunCount, 0)

        bridge.pluckNote(stringIndex: 1, midiNote: 64, velocity: 0.9, timbreMode: .auto)
        let pcm = bridge.renderOfflineInterleaved(frames: 2048)
        XCTAssertEqual(pcm.count, 4096)

        let peak = pcm.reduce(0.0 as Float) { max($0, abs($1)) }
        XCTAssertGreaterThan(peak, 0.005, "Expected non-silent waveguide pluck output at 44100 Hz")
        XCTAssertLessThanOrEqual(peak, 1.5, "Output peak must stay safely bounded")
    }

    func testConcurrentControlAndRenderDoesNotDeadlock() {
        let bridge = DaishuAudioEngineBridge(sampleRate: 48000)
        let exp = expectation(description: "concurrent render & pluck")
        exp.expectedFulfillmentCount = 2

        DispatchQueue.global(qos: .userInteractive).async {
            for _ in 0..<20 {
                let pcm = bridge.renderOfflineInterleaved(frames: 256)
                XCTAssertEqual(pcm.count, 512)
            }
            exp.fulfill()
        }

        DispatchQueue.global(qos: .utility).async {
            for i in 0..<20 {
                bridge.pluckNote(stringIndex: Int32((i % 6) + 1), midiNote: Int32(40 + i), velocity: 0.8)
                _ = bridge.loadGbank(Data([0x01, 0x02, 0x03]))
            }
            exp.fulfill()
        }

        waitForExpectations(timeout: 5.0)
        bridge.stop()
        XCTAssertFalse(bridge.isRunning)
    }
}
