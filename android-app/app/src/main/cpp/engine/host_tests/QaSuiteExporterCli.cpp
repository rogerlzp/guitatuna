#include "AudioEngineCore.h"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <sys/stat.h>
#include <vector>

using namespace guitatuna::engine;

namespace {

double midiToHz(int midi) {
    return 440.0 * std::pow(2.0, (midi - 69) / 12.0);
}

bool readBinaryFile(const std::string& path, std::vector<uint8_t>& out) {
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    const long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (sz <= 0) {
        std::fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(sz));
    const size_t n = std::fread(out.data(), 1, out.size(), f);
    std::fclose(f);
    return n == out.size();
}

bool writeMonoWavPcm16(const std::string& path, const std::vector<int16_t>& pcm, int32_t sr) {
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    const uint32_t dataBytes = static_cast<uint32_t>(pcm.size() * 2);
    auto u32 = [&](uint32_t v) { std::fwrite(&v, 4, 1, f); };
    auto u16 = [&](uint16_t v) { std::fwrite(&v, 2, 1, f); };
    std::fwrite("RIFF", 1, 4, f);
    u32(36 + dataBytes);
    std::fwrite("WAVE", 1, 4, f);
    std::fwrite("fmt ", 1, 4, f);
    u32(16); u16(1); u16(1); u32(static_cast<uint32_t>(sr));
    u32(static_cast<uint32_t>(sr) * 2); u16(2); u16(16);
    std::fwrite("data", 1, 4, f);
    u32(dataBytes);
    std::fwrite(pcm.data(), sizeof(int16_t), pcm.size(), f);
    std::fclose(f);
    return true;
}

struct QaItem {
    std::string id;
    std::string category;
    std::string instrument;
    uint8_t timbreMode{TIMBRE_STEEL};
    int kind{0}; // 0=pluck, 1=strum, 2=drum
    std::string noteName;
    int midi{0};
    float freqHz{0.0f};
    int stringNum{0};
    int fret{0};
    std::string velLabel{"med"};
    float gain{0.45f};
    float warmth{0.22f};
    bool isBass{false};
    bool exactPitch{false};
    std::string chord;
    std::vector<int> chordMidis;
    bool upstroke{false};
    int drumId{0};
    float durationSec{1.85f};
    float renderSec{2.0f};
};

std::vector<QaItem> buildCatalog() {
    std::vector<QaItem> out;
    struct OpenStr { const char* name; int midi; int strNum; };
    const OpenStr opens[] = {
        {"E2", 40, 6}, {"A2", 45, 5}, {"D3", 50, 4},
        {"G3", 55, 3}, {"B3", 59, 2}, {"E4", 64, 1}
    };
    const std::pair<const char*, float> vels[] = {{"soft", 0.22f}, {"med", 0.45f}, {"loud", 0.78f}};
    for (const auto& s : opens) {
        for (const auto& v : vels) {
            QaItem it;
            it.id = std::string("steel_") + s.name + "_" + v.first;
            it.category = "steel_open";
            it.instrument = "steel_guitar";
            it.timbreMode = TIMBRE_STEEL;
            it.kind = 0;
            it.noteName = s.name;
            it.midi = s.midi;
            it.freqHz = static_cast<float>(midiToHz(s.midi));
            it.stringNum = s.strNum;
            it.fret = 0;
            it.velLabel = v.first;
            it.gain = v.second;
            it.warmth = s.strNum >= 4 ? 0.24f : 0.18f;
            it.durationSec = 2.0f;
            it.renderSec = 2.4f;
            out.push_back(it);
        }
    }
    struct Landmark { const char* name; int midi; int strNum; int fret; };
    const Landmark marks[] = {
        {"Fs2", 42, 6, 2}, {"C3", 48, 5, 3}, {"E3", 52, 5, 7}, {"A3", 57, 3, 2}, {"C4", 60, 2, 1},
        {"D4", 62, 3, 7}, {"G4", 67, 1, 3}, {"A4", 69, 1, 5}, {"C5", 72, 1, 8}, {"E5", 76, 1, 12}
    };
    for (const auto& m : marks) {
        QaItem it;
        it.id = std::string("steel_") + m.name + "_med";
        it.category = "steel_frets";
        it.instrument = "steel_guitar";
        it.timbreMode = TIMBRE_STEEL;
        it.kind = 0;
        it.noteName = m.name;
        it.midi = m.midi;
        it.freqHz = static_cast<float>(midiToHz(m.midi));
        it.stringNum = m.strNum;
        it.fret = m.fret;
        it.gain = 0.45f;
        it.warmth = m.strNum >= 4 ? 0.22f : 0.17f;
        it.durationSec = 1.75f;
        it.renderSec = 2.0f;
        out.push_back(it);
    }
    for (const auto& s : opens) {
        QaItem it;
        it.id = std::string("nylon_") + s.name + "_med";
        it.category = "nylon_open";
        it.instrument = "nylon_guitar";
        it.timbreMode = TIMBRE_NYLON;
        it.noteName = s.name;
        it.midi = s.midi;
        it.freqHz = static_cast<float>(midiToHz(s.midi));
        it.stringNum = s.strNum;
        it.gain = 0.45f;
        it.warmth = 0.30f;
        it.durationSec = 1.9f;
        it.renderSec = 2.2f;
        out.push_back(it);
    }
    const OpenStr elecC[] = {{"E2", 40, 6}, {"D3", 50, 4}, {"G3", 55, 3}, {"E4", 64, 1}};
    for (const auto& s : elecC) {
        QaItem it;
        it.id = std::string("elec_clean_") + s.name + "_med";
        it.category = "electric_clean";
        it.instrument = "electric_clean";
        it.timbreMode = TIMBRE_ELECTRIC_CLEAN;
        it.noteName = s.name;
        it.midi = s.midi;
        it.freqHz = static_cast<float>(midiToHz(s.midi));
        it.stringNum = s.strNum;
        it.gain = 0.42f;
        it.warmth = 0.20f;
        it.durationSec = 1.9f;
        it.renderSec = 2.2f;
        out.push_back(it);
    }
    const OpenStr elecD[] = {{"E2", 40, 6}, {"A2", 45, 5}, {"D3", 50, 4}, {"G3", 55, 3}};
    for (const auto& s : elecD) {
        QaItem it;
        it.id = std::string("elec_drive_") + s.name + "_med";
        it.category = "electric_drive";
        it.instrument = "electric_drive";
        it.timbreMode = TIMBRE_ELECTRIC_DRIVE;
        it.noteName = s.name;
        it.midi = s.midi;
        it.freqHz = static_cast<float>(midiToHz(s.midi));
        it.stringNum = s.strNum;
        it.gain = 0.40f;
        it.warmth = 0.18f;
        it.durationSec = 1.9f;
        it.renderSec = 2.2f;
        out.push_back(it);
    }
    const OpenStr bass[] = {{"E1", 28, 4}, {"A1", 33, 3}, {"D2", 38, 2}, {"G2", 43, 1}};
    for (const auto& s : bass) {
        QaItem it;
        it.id = std::string("bass_") + s.name + "_med";
        it.category = "bass_open";
        it.instrument = "bass_4str";
        it.timbreMode = TIMBRE_STEEL;
        it.noteName = s.name;
        it.midi = s.midi;
        it.freqHz = static_cast<float>(midiToHz(s.midi));
        it.stringNum = s.strNum;
        it.gain = 0.48f;
        it.warmth = 0.34f;
        it.isBass = true;
        it.durationSec = 1.9f;
        it.renderSec = 2.2f;
        out.push_back(it);
    }
    const OpenStr uke[] = {{"G4", 67, 4}, {"C4", 60, 3}, {"E4", 64, 2}, {"A4", 69, 1}};
    for (const auto& s : uke) {
        QaItem it;
        it.id = std::string("uke_") + s.name + "_med";
        it.category = "ukulele_open";
        it.instrument = "ukulele";
        it.timbreMode = TIMBRE_NYLON;
        it.noteName = s.name;
        it.midi = s.midi;
        it.freqHz = static_cast<float>(midiToHz(s.midi));
        it.stringNum = s.strNum;
        it.gain = 0.42f;
        it.warmth = 0.24f;
        it.durationSec = 1.7f;
        it.renderSec = 2.0f;
        out.push_back(it);
    }
    struct ChordDef { const char* name; std::vector<int> midis; };
    const std::vector<ChordDef> chords = {
        {"C", {48, 52, 55, 60, 64}},
        {"G", {43, 47, 50, 55, 59, 67}},
        {"Am", {45, 52, 57, 60, 64}},
        {"F", {41, 48, 53, 57, 60, 65}},
        {"D", {50, 57, 62, 66}},
        {"Em", {40, 47, 52, 55, 59, 64}},
        {"Dm", {50, 57, 62, 65}},
        {"G7", {43, 47, 50, 55, 59, 65}},
        {"Fmaj7", {48, 53, 57, 60, 64}}
    };
    for (const auto& c : chords) {
        QaItem it;
        it.id = std::string("chord_") + c.name + "_down";
        it.category = "chords_down";
        it.instrument = "steel_guitar";
        it.timbreMode = TIMBRE_STEEL;
        it.kind = 1;
        it.chord = c.name;
        it.chordMidis = c.midis;
        it.gain = 0.34f;
        it.durationSec = 2.2f;
        it.renderSec = 2.6f;
        out.push_back(it);
    }
    for (size_t i = 0; i < 4; ++i) {
        QaItem it;
        it.id = std::string("chord_") + chords[i].name + "_up";
        it.category = "chords_up";
        it.instrument = "steel_guitar";
        it.timbreMode = TIMBRE_STEEL;
        it.kind = 1;
        it.chord = chords[i].name;
        it.chordMidis = chords[i].midis;
        it.gain = 0.30f;
        it.upstroke = true;
        it.durationSec = 2.2f;
        it.renderSec = 2.6f;
        out.push_back(it);
    }
    struct RefDef { const char* name; int midi; float hz; int strNum; };
    const RefDef refs[] = {
        {"E2", 40, 82.41f, 6}, {"A2", 45, 110.0f, 5}, {"D3", 50, 146.83f, 4},
        {"G3", 55, 196.0f, 3}, {"B3", 59, 246.94f, 2}, {"E4", 64, 329.63f, 1}, {"A4", 69, 440.0f, 0}
    };
    for (const auto& r : refs) {
        QaItem it;
        it.id = std::string("ref_") + r.name + "_exact";
        it.category = "tuner_ref";
        it.instrument = "reference_tone";
        it.timbreMode = TIMBRE_STEEL;
        it.noteName = r.name;
        it.midi = r.midi;
        it.freqHz = r.hz;
        it.stringNum = r.strNum;
        it.gain = 0.45f;
        it.warmth = 0.20f;
        it.exactPitch = true;
        it.durationSec = 1.85f;
        it.renderSec = 2.0f;
        out.push_back(it);
    }
    const std::pair<const char*, int> drums[] = {
        {"kick", 1}, {"snare", 2}, {"hihat", 3}, {"rim", 4}, {"accent", 5}, {"click", 6}
    };
    for (const auto& d : drums) {
        QaItem it;
        it.id = std::string("drum_") + d.first;
        it.category = "percussion";
        it.instrument = "drums";
        it.timbreMode = TIMBRE_STEEL;
        it.kind = 2;
        it.noteName = d.first;
        it.drumId = d.second;
        it.gain = 0.65f;
        it.durationSec = 0.8f;
        it.renderSec = 1.2f;
        out.push_back(it);
    }
    return out;
}

} // namespace

int main(int argc, char** argv) {
    std::string gbankPath;
    std::string outDir;
    bool speakerOpt = false;
    for (int i = 1; i + 1 < argc; ++i) {
        const std::string a = argv[i];
        if (a == "--gbank") gbankPath = argv[++i];
        else if (a == "--out-dir") outDir = argv[++i];
        else if (a == "--speaker") speakerOpt = (std::atoi(argv[++i]) != 0);
    }
    if (outDir.empty()) {
        std::fprintf(stderr, "Usage: guitar_qa_suite_exporter --gbank <gbank> --out-dir <dir> [--speaker 0|1]\n");
        return 2;
    }
    mkdir(outDir.c_str(), 0755);
    const std::string wavDir = outDir + "/wavs";
    mkdir(wavDir.c_str(), 0755);

    constexpr int32_t kSr = 48000;
    AudioEngineCore engine;
    engine.prepare(kSr);
    if (!gbankPath.empty()) {
        std::vector<uint8_t> gbankBytes;
        if (!readBinaryFile(gbankPath, gbankBytes) || !engine.loadGbankV1(gbankBytes.data(), gbankBytes.size())) {
            std::fprintf(stderr, "Failed to load gbank: %s\n", gbankPath.c_str());
            return 3;
        }
    }

    const auto catalog = buildCatalog();
    FILE* mf = std::fopen((outDir + "/manifest.json").c_str(), "w");
    if (!mf) return 4;
    std::fprintf(mf, "{\n  \"schema_version\": 1,\n  \"app_version\": \"host-cli-4.4.1-rc1\",\n  \"device_manufacturer\": \"macOS\",\n  \"device_model\": \"HostCli\",\n  \"android_sdk\": 0,\n  \"sample_rate\": %d,\n  \"backend\": \"native_cpp_host_core\",\n  \"speaker_opt\": %s,\n  \"total_items\": %zu,\n  \"items\": [\n",
                 kSr, speakerOpt ? "true" : "false", catalog.size());

    for (size_t idx = 0; idx < catalog.size(); ++idx) {
        const auto& it = catalog[idx];
        engine.setGuitarTimbreMode(it.timbreMode);
        engine.setSpeakerOptimization(speakerOpt);
        engine.resetOfflineState();

        if (it.kind == 0) {
            EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLUCK_NOTE);
            cmd.f0 = it.freqHz;
            cmd.f1 = it.durationSec;
            cmd.f2 = it.gain;
            cmd.i0 = static_cast<int32_t>(std::clamp(it.warmth, 0.02f, 0.9f) * 65536.0f);
            cmd.channel = static_cast<uint8_t>(std::clamp(it.stringNum, 0, 15));
            if (it.isBass) cmd.flags |= CmdFlags::CMD_FLAG_IS_BASS;
            if (it.exactPitch) cmd.flags |= CmdFlags::CMD_FLAG_EXACT_PITCH;
            engine.enqueueCommand(cmd);
        } else if (it.kind == 1) {
            EngineCommand cmd = EngineCommand::makeEmpty(CmdType::STRUM_CHORD);
            cmd.noteCount = static_cast<uint8_t>(std::min<size_t>(it.chordMidis.size(), 6));
            for (size_t k = 0; k < cmd.noteCount; ++k) cmd.notes[k] = static_cast<uint8_t>(it.chordMidis[k]);
            cmd.f2 = it.gain;
            if (it.upstroke) cmd.flags |= CmdFlags::CMD_FLAG_UPSTROKE;
            engine.enqueueCommand(cmd);
        } else {
            EngineCommand cmd = EngineCommand::makeEmpty(CmdType::PLAY_DRUM);
            cmd.drumPiece = static_cast<uint8_t>(std::clamp(it.drumId, 0, static_cast<int>(kMaxDrumPieceId)));
            cmd.f2 = it.gain;
            engine.enqueueCommand(cmd);
        }

        const int32_t frames = std::max<int32_t>(kSr / 2, static_cast<int32_t>(std::llround(it.renderSec * kSr)));
        std::vector<float> stereo(static_cast<size_t>(frames) * 2, 0.0f);
        for (int32_t off = 0; off < frames; off += 256) {
            engine.renderOfflineInterleavedStereo(stereo.data() + static_cast<size_t>(off) * 2, std::min(256, frames - off));
        }
        std::vector<int16_t> mono(static_cast<size_t>(frames), 0);
        double peak = 0.0, sumSq = 0.0;
        int clipped = 0;
        for (int32_t i = 0; i < frames; ++i) {
            const double m = std::clamp(0.5 * (stereo[i * 2] + stereo[i * 2 + 1]), -1.0, 1.0);
            const double a = std::abs(m);
            if (a > peak) peak = a;
            if (a >= 0.999) ++clipped;
            sumSq += m * m;
            mono[i] = static_cast<int16_t>(std::llround(m * 32767.0));
        }
        const double peakDb = 20.0 * std::log10(std::max(1e-6, peak));
        const double rmsDb = 20.0 * std::log10(std::max(1e-6, std::sqrt(sumSq / frames)));
        const std::string rel = "wavs/" + it.id + ".wav";
        writeMonoWavPcm16(outDir + "/" + rel, mono, kSr);

        const char* kindStr = it.kind == 0 ? "pluck" : (it.kind == 1 ? "strum" : "drum");
        std::fprintf(mf,
            "    {\"id\":\"%s\",\"category\":\"%s\",\"instrument\":\"%s\",\"timbre_mode\":%u,\"kind\":\"%s\","
            "\"note_name\":\"%s\",\"midi\":%d,\"freq_hz\":%.3f,\"string_num\":%d,\"fret\":%d,"
            "\"velocity_label\":\"%s\",\"gain\":%.3f,\"chord\":\"%s\",\"wav_path\":\"%s\","
            "\"duration_sec\":%.4f,\"peak_dbfs\":%.2f,\"rms_dbfs\":%.2f,\"clipped_samples\":%d}%s\n",
            it.id.c_str(), it.category.c_str(), it.instrument.c_str(), it.timbreMode, kindStr,
            it.noteName.c_str(), it.midi, it.freqHz, it.stringNum, it.fret,
            it.velLabel.c_str(), it.gain, it.chord.c_str(), rel.c_str(),
            static_cast<double>(frames) / kSr, peakDb, rmsDb, clipped,
            (idx + 1 < catalog.size()) ? "," : ""
        );
    }
    std::fprintf(mf, "  ]\n}\n");
    std::fclose(mf);
    std::printf("[OK] Exported %zu QA clips to %s\n", catalog.size(), outDir.c_str());
    return 0;
}
