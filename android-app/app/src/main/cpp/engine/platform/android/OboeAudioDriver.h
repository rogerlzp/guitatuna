#pragma once

#include "AudioEngineCore.h"
#include <oboe/Oboe.h>
#include <atomic>
#include <memory>
#include <mutex>

namespace guitatuna::engine::android {

class OboeAudioDriver : public oboe::AudioStreamDataCallback,
                        public oboe::AudioStreamErrorCallback {
public:
    OboeAudioDriver() = default;
    ~OboeAudioDriver() override;

    bool start();
    void pause();
    void resume();
    void stopAndClose();

    AudioEngineCore& core() noexcept { return core_; }
    const AudioEngineCore& core() const noexcept { return core_; }

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    bool openStreamLocked();

    AudioEngineCore core_;
    std::mutex streamMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<bool> started_{false};
    std::atomic<bool> paused_{false};
    std::atomic<bool> closing_{false};
    int32_t lastXRunCount_{0};
};

} // namespace guitatuna::engine::android
