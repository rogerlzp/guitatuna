#include "OboeAudioDriver.h"
#include <algorithm>
#include <chrono>
#include <cmath>

namespace guitatuna::engine::android {

OboeAudioDriver::OboeAudioDriver() {
    controlThread_ = std::thread(&OboeAudioDriver::controlLoop, this);
}

OboeAudioDriver::~OboeAudioDriver() {
    stopAndClose();
}

void OboeAudioDriver::updateStreamDiagnosticsLocked(const std::shared_ptr<oboe::AudioStream>& s) noexcept {
    if (!s) return;
    diagFramesPerBurst_.store(s->getFramesPerBurst(), std::memory_order_relaxed);
    diagBufferSizeFrames_.store(s->getBufferSizeInFrames(), std::memory_order_relaxed);
    diagBufferCapacityFrames_.store(s->getBufferCapacityInFrames(), std::memory_order_relaxed);
    diagSharingMode_.store(
        s->getSharingMode() == oboe::SharingMode::Exclusive ? 0 : 1,
        std::memory_order_relaxed
    );
    const auto api = s->getAudioApi();
    int64_t apiCode = 0;
    if (api == oboe::AudioApi::OpenSLES) apiCode = 1;
    else if (api == oboe::AudioApi::AAudio) apiCode = 2;
    diagAudioApi_.store(apiCode, std::memory_order_relaxed);

    const int32_t sr = s->getSampleRate() > 0 ? s->getSampleRate() : kDefaultSampleRate;
    const int32_t burst = s->getFramesPerBurst();
    diagSampleRate_.store(sr, std::memory_order_relaxed);
    diagDeviceId_.store(static_cast<int64_t>(s->getDeviceId()), std::memory_order_relaxed);

    int64_t perfCode = 0;
    const auto pm = s->getPerformanceMode();
    if (pm == oboe::PerformanceMode::LowLatency) perfCode = 2;
    else if (pm == oboe::PerformanceMode::PowerSaving) perfCode = 1;
    diagPerformanceMode_.store(perfCode, std::memory_order_relaxed);

    const int64_t periodUs = (sr > 0 && burst > 0)
        ? (static_cast<int64_t>(burst) * 1000000LL / static_cast<int64_t>(sr))
        : 0;
    diagCallbackPeriodUs_.store(periodUs, std::memory_order_relaxed);
}

bool OboeAudioDriver::openStreamLocked(bool isReconnect) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(oboe::kUnspecified)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Best)
        ->setUsage(oboe::Usage::Game)
        ->setContentType(oboe::ContentType::Music)
        ->setSpatializationBehavior(oboe::SpatializationBehavior::Never)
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
    if (isReconnect) {
        core_.syncSampleRateIfNeeded(sr);
    } else {
        core_.prepare(sr);
    }

    const int32_t burst = stream_->getFramesPerBurst();
    if (burst > 0) {
        const int32_t cap = stream_->getBufferCapacityInFrames();
        const int32_t maxInitial = std::min(cap, burst * 6);
        const int32_t target = std::min(maxInitial, burst * 2);
        if (target > 0) {
            stream_->setBufferSizeInFrames(target);
        }
    }
    lastXRunCount_ = 0;
    updateStreamDiagnosticsLocked(stream_);
    return true;
}

bool OboeAudioDriver::start() {
    std::lock_guard<std::mutex> lock(streamMutex_);
    if (started_.load(std::memory_order_acquire) && stream_) {
        if (paused_.load(std::memory_order_acquire)) {
            if (stream_->requestStart() == oboe::Result::OK) {
                paused_.store(false, std::memory_order_release);
                controlCv_.notify_one();
                return true;
            }
            return false;
        }
        return true;
    }

    closing_.store(false, std::memory_order_release);
    if (!openStreamLocked(/*isReconnect=*/false)) {
        return false;
    }

    if (stream_->requestStart() != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }

    updateStreamDiagnosticsLocked(stream_);
    started_.store(true, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    controlCv_.notify_one();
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
    if (!started_.load(std::memory_order_acquire)) {
        return;
    }
    if (!stream_) {
        if (!openStreamLocked(/*isReconnect=*/true)) {
            return;
        }
    }
    if (paused_.load(std::memory_order_acquire) || stream_->getState() != oboe::StreamState::Started) {
        if (stream_->requestStart() == oboe::Result::OK) {
            paused_.store(false, std::memory_order_release);
            updateStreamDiagnosticsLocked(stream_);
            controlCv_.notify_one();
        }
    }
}

void OboeAudioDriver::stopAndClose() {
    closing_.store(true, std::memory_order_release);
    {
        std::lock_guard<std::mutex> lk(controlMutex_);
        workerExit_ = true;
    }
    controlCv_.notify_all();
    if (controlThread_.joinable()) {
        controlThread_.join();
    }

    std::shared_ptr<oboe::AudioStream> toClose;
    {
        std::lock_guard<std::mutex> lock(streamMutex_);
        toClose = std::move(stream_);
        started_.store(false, std::memory_order_release);
        paused_.store(false, std::memory_order_release);
        reconnecting_.store(false, std::memory_order_release);
    }
    if (toClose) {
        toClose->requestStop();
        toClose->close();
    }
}

void OboeAudioDriver::controlLoop() {
    while (true) {
        bool doTune = false;
        bool doReconnect = false;
        {
            std::unique_lock<std::mutex> lk(controlMutex_);
            auto hasControlWork = [&]() {
                return workerExit_ ||
                       pendingBufferTune_.load(std::memory_order_acquire) ||
                       reconnectRequested_.load(std::memory_order_acquire);
            };
            const bool activeStream = started_.load(std::memory_order_acquire) &&
                                      !paused_.load(std::memory_order_acquire);
            if (activeStream) {
                controlCv_.wait_for(lk, std::chrono::milliseconds(80), hasControlWork);
            } else {
                // Zero idle wakeups when Oboe stream is standby or paused in background
                controlCv_.wait(lk, [&]() {
                    return hasControlWork() ||
                           (started_.load(std::memory_order_acquire) && !paused_.load(std::memory_order_acquire));
                });
            }
            if (workerExit_) {
                return;
            }
            doReconnect = reconnectRequested_.exchange(false, std::memory_order_acq_rel);
            doTune = pendingBufferTune_.exchange(false, std::memory_order_acq_rel);
        }

        if (doReconnect && !closing_.load(std::memory_order_acquire)) {
            reconnecting_.store(true, std::memory_order_release);
            {
                // Brief settle delay (45ms) so AudioFlinger/Bluetooth route finishes switching
                std::unique_lock<std::mutex> lk(controlMutex_);
                controlCv_.wait_for(lk, std::chrono::milliseconds(45), [&]() { return workerExit_; });
                if (workerExit_) {
                    reconnecting_.store(false, std::memory_order_release);
                    return;
                }
            }

            std::lock_guard<std::mutex> lock(streamMutex_);
            if (!closing_.load(std::memory_order_acquire)) {
                const bool wasPaused = paused_.load(std::memory_order_acquire);
                stream_.reset();
                if (openStreamLocked(/*isReconnect=*/true)) {
                    if (!wasPaused) {
                        if (stream_->requestStart() == oboe::Result::OK) {
                            started_.store(true, std::memory_order_release);
                            paused_.store(false, std::memory_order_release);
                        }
                    } else {
                        started_.store(true, std::memory_order_release);
                    }
                }
            }
            reconnecting_.store(false, std::memory_order_release);
        }

        if (doTune && !closing_.load(std::memory_order_acquire)) {
            std::lock_guard<std::mutex> lock(streamMutex_);
            if (stream_ && !closing_.load(std::memory_order_acquire)) {
                const int32_t burst = stream_->getFramesPerBurst();
                const int32_t curBuf = stream_->getBufferSizeInFrames();
                const int32_t cap = stream_->getBufferCapacityInFrames();
                const int32_t maxAllowed = std::min(cap, std::max(burst * 2, burst * 6));
                if (burst > 0 && curBuf + burst <= maxAllowed) {
                    const auto res = stream_->setBufferSizeInFrames(curBuf + burst);
                    if (res) {
                        diagBufferTuneCount_.fetch_add(1, std::memory_order_relaxed);
                    }
                }
                updateStreamDiagnosticsLocked(stream_);
            }
        }
    }
}

void OboeAudioDriver::readDiagnostics(EngineDiagnosticsSnapshot& out) const noexcept {
    const TransportSnapshot t = core_.readTransportSnapshot();
    out.sampleRate = t.streamSampleRate;
    out.framesPerBurst = diagFramesPerBurst_.load(std::memory_order_relaxed);
    out.bufferSizeInFrames = diagBufferSizeFrames_.load(std::memory_order_relaxed);
    out.bufferCapacityInFrames = diagBufferCapacityFrames_.load(std::memory_order_relaxed);
    out.xrunCount = t.xrunCount;
    out.sharingMode = diagSharingMode_.load(std::memory_order_relaxed);
    out.audioApi = diagAudioApi_.load(std::memory_order_relaxed);
    if (reconnecting_.load(std::memory_order_relaxed)) {
        out.streamState = 3;
    } else if (!started_.load(std::memory_order_relaxed)) {
        out.streamState = 0;
    } else if (paused_.load(std::memory_order_relaxed)) {
        out.streamState = 2;
    } else {
        out.streamState = 1;
    }
    out.loadedZoneCount = core_.loadedZoneCount();
    out.activeVoices = t.activeVoices;
    out.realSamplesActive = core_.isRealSamplesActiveSnapshot() ? 1 : 0;
    out.bufferTuneCount = diagBufferTuneCount_.load(std::memory_order_relaxed);
}

void OboeAudioDriver::readStreamStats(int64_t out4[4]) const noexcept {
    const TransportSnapshot t = core_.readTransportSnapshot();
    const auto perf = cbPerf_.snapshot();
    out4[0] = t.xrunCount;
    out4[1] = diagFramesPerBurst_.load(std::memory_order_relaxed);
    out4[2] = perf.avgUs;
    out4[3] = perf.maxUs;
}

void OboeAudioDriver::readV16Diagnostics(int64_t out12[12]) const noexcept {
    const auto perf = cbPerf_.snapshot();
    const auto exc = core_.readExciterDiagnostics();
    out12[0] = diagDeviceId_.load(std::memory_order_relaxed);
    out12[1] = diagPerformanceMode_.load(std::memory_order_relaxed);
    out12[2] = perf.count;
    out12[3] = perf.avgUs;
    out12[4] = perf.maxUs;
    out12[5] = perf.p999Us;
    out12[6] = perf.over50Pct;
    out12[7] = perf.over80Pct;
    out12[8] = perf.over100Pct;
    out12[9] = diagCallbackPeriodUs_.load(std::memory_order_relaxed);
    out12[10] = static_cast<int64_t>(std::llround(exc.inputPeak * 1000.0f));
    out12[11] = static_cast<int64_t>(std::llround(exc.outputPeak * 1000.0f));
}

int32_t OboeAudioDriver::readReferenceMono(float* outBuf, int32_t maxFrames) const noexcept {
    return refRing_.readRecentMono(outBuf, maxFrames);
}

oboe::DataCallbackResult OboeAudioDriver::onAudioReady(
    oboe::AudioStream* audioStream,
    void* audioData,
    int32_t numFrames
) {
    const auto t0 = std::chrono::steady_clock::now();
    auto* out = static_cast<float*>(audioData);
    core_.renderInterleavedStereo(out, numFrames);
    if (out && numFrames > 0) {
        refRing_.writeStereoDownmix(out, numFrames);
    }
    const auto t1 = std::chrono::steady_clock::now();
    const int64_t elapsedUs = std::chrono::duration_cast<std::chrono::microseconds>(t1 - t0).count();
    const int64_t sr = diagSampleRate_.load(std::memory_order_relaxed);
    const int64_t periodUs = (sr > 0 && numFrames > 0)
        ? (static_cast<int64_t>(numFrames) * 1000000LL / sr)
        : diagCallbackPeriodUs_.load(std::memory_order_relaxed);
    cbPerf_.record(elapsedUs, periodUs);

    // Strictly lock-free inside RT callback: only record xrun delta & flag (no futex/notify_one syscalls)
    if (audioStream) {
        const auto xruns = audioStream->getXRunCount();
        if (xruns && xruns.value() > lastXRunCount_) {
            const int32_t delta = xruns.value() - lastXRunCount_;
            lastXRunCount_ = xruns.value();
            core_.addXruns(delta);
            pendingBufferTune_.store(true, std::memory_order_release);
        }
    }
    return oboe::DataCallbackResult::Continue;
}

void OboeAudioDriver::onErrorAfterClose(oboe::AudioStream* /*audioStream*/, oboe::Result error) {
    if (closing_.load(std::memory_order_acquire)) return;
    if (error == oboe::Result::ErrorDisconnected) {
        std::lock_guard<std::mutex> lk(controlMutex_);
        reconnectRequested_.store(true, std::memory_order_release);
        controlCv_.notify_one();
    }
}

} // namespace guitatuna::engine::android
