cmake_minimum_required(VERSION 3.22.1)
project("guitatuna_dsp" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_library(log-lib log)
find_package(oboe REQUIRED CONFIG)

# Legacy FX engine preserved for existing NativeGuitarFxBridge compatibility
add_library(
    guitatuna_dsp
    SHARED
    guitatuna_dsp.cpp
)
target_compile_options(guitatuna_dsp PRIVATE -O3 -ffast-math)
target_link_options(guitatuna_dsp PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(
    guitatuna_dsp
    ${log-lib}
)

# Wave 1 Native Guitar Audio Engine (Platform-independent C++17 core + Google Oboe)
add_library(
    guitar_engine
    SHARED
    engine/src/AudioEngineCore.cpp
    engine/src/AudioEngineCBridge.cpp
    engine/src/DrumSynthBank.cpp
    engine/src/EventScheduler.cpp
    engine/src/MixingBus.cpp
    engine/src/SampleBank.cpp
    engine/src/SampleClock.cpp
    engine/src/WaveguideStringVoice.cpp
    engine/platform/android/OboeAudioDriver.cpp
    engine/platform/android/GuitarEngineJni.cpp
)
target_include_directories(
    guitar_engine
    PRIVATE
    engine/include
    engine/platform/android
)
target_compile_options(guitar_engine PRIVATE -O3 -ffast-math)
target_link_options(guitar_engine PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(
    guitar_engine
    oboe::oboe
    ${log-lib}
)
