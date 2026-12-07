#include "OboeAudioDriver.h"
#include <algorithm>
#include <thread>

namespace guitatuna::engine::android {

OboeAudioDriver::~OboeAudioDriver() {
    stopAndClose();
}

bool OboeAudioDriver::openStreamLocked() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(kDefaultSampleRate)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK || !stream_) {
        builder.setSharingMode(oboe::SharingMode::Shared);
        result = builder.openStream(stream_);
    }
    if (result != oboe::Result::OK || !stream_) {
        return false;
    }

    const int32_t sr = stream_->getSampleRate() > 0 ? stream_->getSampleRate() : kDefaultSampleRate;
    core_.prepare(sr);

    const int32_t burst = stream_->getFramesPerBurst();
    if (burst > 0) {
        const int32_t target = std::min(stream_->getBufferCapacityInFrames(), burst * 2);
        stream_->setBufferSizeInFrames(target);
    }
    lastXRunCount_ = 0;
    return true;
}

bool OboeAudioDriver::start() {
    std::lock_guard<std::mutex> lock(streamMutex_);
    if (started_.load(std::memory_order_acquire) && stream_) {
        if (paused_.load(std::memory_order_acquire)) {
            const auto res = stream_->requestStart();
            if (res == oboe::Result::OK) {
                paused_.store(false, std::memory_order_release);
                return true;
            }
        }
        return true;
    }

    closing_.store(false, std::memory_order_release);
    if (!openStreamLocked()) {
        return false;
    }
    const oboe::Result res = stream_->requestStart();
    if (res != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }
    started_.store(true, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    return true;
}

void OboeAudioDriver::pause() {
    std::lock_guard<std::mutex> lock(streamMutex_);
    if (!stream_ || !started_.load(std::memory_order_acquire) || paused_.load(std::memory_order_acquire)) {
        return;
    }
    if (stream_->requestPause() == oboe::Result::OK) {
        paused_.store(true, std::memory_order_release);
    }
}

void OboeAudioDriver::resume() {
    std::lock_guard<std::mutex> lock(streamMutex_);
    if (!stream_) {
        if (!closing_.load(std::memory_order_acquire) && openStreamLocked()) {
            if (stream_->requestStart() == oboe::Result::OK) {
                started_.store(true, std::memory_order_release);
                paused_.store(false, std::memory_order_release);
            }
        }
        return;
    }
    if (paused_.load(std::memory_order_acquire)) {
        if (stream_->requestStart() == oboe::Result::OK) {
            paused_.store(false, std::memory_order_release);
        }
    }
}

void OboeAudioDriver::stopAndClose() {
    closing_.store(true, std::memory_order_release);
    std::shared_ptr<oboe::AudioStream> toClose;
    {
        std::lock_guard<std::mutex> lock(streamMutex_);
        started_.store(false, std::memory_order_release);
        paused_.store(false, std::memory_order_release);
        toClose = std::move(stream_);
    }
    if (toClose) {
        toClose->requestStop();
        toClose->close();
    }
}

oboe::DataCallbackResult OboeAudioDriver::onAudioReady(
    oboe::AudioStream* audioStream,
    void* audioData,
    int32_t numFrames
) {
    auto* out = static_cast<float*>(audioData);
    core_.renderInterleavedStereo(out, numFrames);

    // Lightweight adaptive xrun guard without locks or allocations
    if (audioStream) {
        const auto xruns = audioStream->getXRunCount();
        if (xruns && xruns.value() > lastXRunCount_) {
            lastXRunCount_ = xruns.value();
            core_.notifyXrun();
            const int32_t burst = audioStream->getFramesPerBurst();
            const int32_t curBuf = audioStream->getBufferSizeInFrames();
            const int32_t cap = audioStream->getBufferCapacityInFrames();
            if (burst > 0 && curBuf + burst <= cap) {
                audioStream->setBufferSizeInFrames(curBuf + burst);
            }
        }
    }
    return oboe::DataCallbackResult::Continue;
}

void OboeAudioDriver::onErrorAfterClose(oboe::AudioStream* /*audioStream*/, oboe::Result error) {
    if (closing_.load(std::memory_order_acquire)) return;
    if (error == oboe::Result::ErrorDisconnected) {
        std::thread([this]() {
            if (closing_.load(std::memory_order_acquire)) return;
            std::lock_guard<std::mutex> lock(streamMutex_);
            if (closing_.load(std::memory_order_acquire)) return;
            stream_.reset();
            if (openStreamLocked()) {
                if (stream_->requestStart() == oboe::Result::OK) {
                    started_.store(true, std::memory_order_release);
                    paused_.store(false, std::memory_order_release);
                }
            }
        }).detach();
    }
}

} // namespace guitatuna::engine::android
