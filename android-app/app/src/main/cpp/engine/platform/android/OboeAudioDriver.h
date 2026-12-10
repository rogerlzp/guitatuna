#pragma once

#include "AudioEngineCore.h"
#include "CallbackPerfHistogram.h"
#include "SpeakerReferenceRing.h"
#include <oboe/Oboe.h>
#include <atomic>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <thread>

namespace guitatuna::engine::android {

class OboeAudioDriver : public oboe::AudioStreamDataCallback,
                        public oboe::AudioStreamErrorCallback {
public:
    OboeAudioDriver();
    ~OboeAudioDriver() override;

    bool start();
    void pause();
    void resume();
    void stopAndClose();

    AudioEngineCore& core() noexcept { return core_; }
    const AudioEngineCore& core() const noexcept { return core_; }

    void readDiagnostics(EngineDiagnosticsSnapshot& out) const noexcept;
    void readStreamStats(int64_t out4[4]) const noexcept;
    void readV16Diagnostics(int64_t out12[12]) const noexcept;
    int32_t readReferenceMono(float* outBuf, int32_t maxFrames) const noexcept;

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    bool openStreamLocked(bool isReconnect);
    void updateStreamDiagnosticsLocked(const std::shared_ptr<oboe::AudioStream>& s) noexcept;
    void controlLoop();

    AudioEngineCore core_;
    std::mutex streamMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<bool> started_{false};
    std::atomic<bool> paused_{false};
    std::atomic<bool> closing_{false};
    int32_t lastXRunCount_{0};

    // Controlled, joinable non-RT worker thread for xrun buffer tuning & disconnect recovery
    std::mutex controlMutex_;
    std::condition_variable controlCv_;
    std::thread controlThread_;
    bool workerExit_{false};
    std::atomic<bool> pendingBufferTune_{false};
    std::atomic<bool> reconnectRequested_{false};

    // Atomic diagnostics for UI/telemetry
    std::atomic<int64_t> diagFramesPerBurst_{0};
    std::atomic<int64_t> diagBufferSizeFrames_{0};
    std::atomic<int64_t> diagBufferCapacityFrames_{0};
    std::atomic<int64_t> diagSharingMode_{-1}; // 0=Exclusive, 1=Shared, -1=Unknown
    std::atomic<int64_t> diagAudioApi_{0};     // 0=Unspecified, 1=OpenSLES, 2=AAudio
    std::atomic<int64_t> diagBufferTuneCount_{0};
    std::atomic<int64_t> diagDeviceId_{0};
    std::atomic<int64_t> diagPerformanceMode_{0}; // 0=None, 1=PowerSaving, 2=LowLatency
    std::atomic<int64_t> diagSampleRate_{kDefaultSampleRate};
    std::atomic<int64_t> diagCallbackPeriodUs_{0};
    std::atomic<bool> reconnecting_{false};
    guitatuna::engine::CallbackPerfHistogram cbPerf_;

    // Wave 4 lock-free speaker reference ring buffer (~682ms ring, max 341ms read @ 48kHz)
    guitatuna::engine::SpeakerReferenceRing refRing_;
};

} // namespace guitatuna::engine::android
