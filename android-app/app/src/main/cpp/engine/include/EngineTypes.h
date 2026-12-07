#pragma once

#include <cstdint>
#include <cstring>
#include <type_traits>

namespace guitatuna::engine {

constexpr int32_t kDefaultSampleRate = 48000;
constexpr int32_t kDefaultPpq = 960;
constexpr int32_t kMaxBlockFrames = 2048;
constexpr int32_t kSubBlockFrames = 512;
constexpr uint32_t kMaxPlanEvents = 16384;
constexpr int32_t kPlanSlotCount = 4;
constexpr int32_t kMaxStringVoices = 24;
constexpr int32_t kMaxDrumVoices = 16;

constexpr uint32_t kGpl1Magic = 0x314C5047u; // "GPL1" LE
constexpr uint32_t kGbankMagic = 0x4B4E4247u; // "GBNK" LE

enum class StemId : uint8_t {
    LEAD = 0,
    GUITAR = 1,
    BASS = 2,
    DRUMS = 3
};

enum class ArticulationId : uint8_t {
    NONE = 0,
    UPSTROKE = 1,
    CHUCK = 2,
    SLIDE = 3,
    BEND = 4,
    VIBRATO = 5,
    HAMMER_PULL = 6,
    HARMONIC = 7,
    PALM_MUTE = 8
};

enum class DrumPieceId : uint8_t {
    NONE = 0,
    KICK = 1,
    SNARE = 2,
    HIHAT = 3,
    RIM = 4,
    ACCENT = 5,
    CLICK = 6,
    CHUCK = 7,
    CHIME = 8
};

enum class CmdType : uint16_t {
    NONE = 0,
    PLUCK_NOTE = 1,
    STRUM_CHORD = 2,
    PLAY_DRUM = 3,
    PLAY_CHIME = 4,
    ALL_NOTES_OFF = 5,
    START_METRONOME = 6,
    UPDATE_METRONOME = 7,
    STOP_METRONOME = 8,
    ACTIVATE_PLAN = 9,
    UPDATE_PLAYBACK_PARAMS = 10,
    STOP_PLAYBACK = 11,
    SET_SPEAKER_OPT = 12
};

enum CmdFlags : uint8_t {
    CMD_FLAG_IS_BASS = 1u << 0,
    CMD_FLAG_EXACT_PITCH = 1u << 1,
    CMD_FLAG_UPSTROKE = 1u << 2,
    CMD_FLAG_ENABLED = 1u << 3
};

enum GbankCodec : uint16_t {
    GBANK_CODEC_PCM16_LE = 0,
    GBANK_CODEC_OGG_VORBIS = 1
};

struct Gpl1Header {
    uint32_t magic;
    uint16_t version;
    uint16_t ppq;
    uint16_t bpm;
    uint16_t beatsPerBar;
    uint32_t totalBars;
    uint32_t totalTicks;
    uint32_t eventCount;
    uint32_t loopStartTick;
    uint32_t loopEndTick;
};
static_assert(sizeof(Gpl1Header) == 32, "Gpl1Header must be 32 bytes");
static_assert(std::is_trivially_copyable_v<Gpl1Header>, "Gpl1Header must be POD");

struct EventRecord {
    int32_t tick;
    int32_t durationTicks;
    uint8_t stem;
    uint8_t stringChannel;
    uint8_t midiNote;
    uint8_t velocity;
    uint8_t articulation;
    uint8_t drumType;
    int8_t panQ7;
    uint8_t flags;
};
static_assert(sizeof(EventRecord) == 16, "EventRecord must be 16 bytes");
static_assert(std::is_trivially_copyable_v<EventRecord>, "EventRecord must be POD");

struct GbankHeader {
    uint32_t magic;
    uint16_t version;
    uint16_t codec;
    uint32_t entryCount;
    uint32_t sampleRate;
    uint32_t payloadOffset;
    uint32_t payloadBytes;
    uint32_t flags;
    uint32_t crc32;
};
static_assert(sizeof(GbankHeader) == 32, "GbankHeader must be 32 bytes");
static_assert(std::is_trivially_copyable_v<GbankHeader>, "GbankHeader must be POD");

struct GbankZoneEntry {
    uint8_t instrumentId;
    uint8_t midiNote;
    uint8_t velMin;
    uint8_t velMax;
    uint8_t rrIndex;
    uint8_t articulation;
    uint16_t sampleRateOverride;
    uint32_t dataOffset;
    uint32_t dataBytes;
    uint32_t frameCount;
    uint16_t attackSamples;
    int16_t fineTuneCents;
};
static_assert(sizeof(GbankZoneEntry) == 24, "GbankZoneEntry must be 24 bytes");
static_assert(std::is_trivially_copyable_v<GbankZoneEntry>, "GbankZoneEntry must be POD");

struct EngineCommand {
    uint16_t cmdType;
    uint8_t flags;
    uint8_t channel;
    uint8_t articulation;
    uint8_t drumPiece;
    uint8_t notes[6];
    uint8_t noteCount;
    int8_t transpose;
    uint8_t muteMask;
    uint8_t reserved;
    float f0;
    float f1;
    float f2;
    int32_t i0;

    static EngineCommand makeEmpty(CmdType type) {
        EngineCommand cmd{};
        std::memset(&cmd, 0, sizeof(cmd));
        cmd.cmdType = static_cast<uint16_t>(type);
        return cmd;
    }
};
static_assert(sizeof(EngineCommand) == 32, "EngineCommand must be 32 bytes");
static_assert(std::is_trivially_copyable_v<EngineCommand>, "EngineCommand must be POD");

struct TransportSnapshot {
    int64_t sampleCounter;
    int64_t currentTick;
    int64_t currentBar;
    int64_t currentBeat;
    int64_t activeVoices;
    int64_t xrunCount;
    int64_t tailQuiet;
    int64_t streamSampleRate;
};

} // namespace guitatuna::engine
