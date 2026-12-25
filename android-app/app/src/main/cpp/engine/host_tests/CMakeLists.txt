cmake_minimum_required(VERSION 3.22)
project(guitar_engine_host_tests LANGUAGES CXX)

find_package(Threads REQUIRED)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(ENGINE_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/..")

add_library(guitar_engine_core STATIC
    ${ENGINE_ROOT}/src/AudioEngineCore.cpp
    ${ENGINE_ROOT}/src/AudioEngineCBridge.cpp
    ${ENGINE_ROOT}/src/DrumSynthBank.cpp
    ${ENGINE_ROOT}/src/EventScheduler.cpp
    ${ENGINE_ROOT}/src/MixingBus.cpp
    ${ENGINE_ROOT}/src/SampleBank.cpp
    ${ENGINE_ROOT}/src/SampleClock.cpp
    ${ENGINE_ROOT}/src/WaveguideStringVoice.cpp
)

target_include_directories(guitar_engine_core PUBLIC ${ENGINE_ROOT}/include)
target_link_libraries(guitar_engine_core PUBLIC Threads::Threads)
target_compile_definitions(guitar_engine_core PUBLIC GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(guitar_engine_core PRIVATE -O3 -Wall -Wextra)

add_executable(guitar_engine_bench
    RealtimeAllocHook.cpp
    EngineOfflineBenchTest.cpp
)
target_link_libraries(guitar_engine_bench PRIVATE guitar_engine_core)
target_compile_definitions(guitar_engine_bench PRIVATE GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(guitar_engine_bench PRIVATE -O3 -Wall -Wextra)

add_executable(guitar_song_renderer
    RealtimeAllocHook.cpp
    SongRendererCli.cpp
)
target_link_libraries(guitar_song_renderer PRIVATE guitar_engine_core)
target_compile_definitions(guitar_song_renderer PRIVATE GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(guitar_song_renderer PRIVATE -O3 -Wall -Wextra)

add_executable(guitar_qa_suite_exporter
    QaSuiteExporterCli.cpp
)
target_link_libraries(guitar_qa_suite_exporter PRIVATE guitar_engine_core)
target_compile_options(guitar_qa_suite_exporter PRIVATE -O3 -Wall -Wextra)

enable_testing()
add_test(
    NAME GuitarEngineOfflineSuite
    COMMAND guitar_engine_bench --out-wav ${CMAKE_CURRENT_BINARY_DIR}/wave1_preview.wav --gbank ${ENGINE_ROOT}/../../assets/samples/guitar_v1.gbank
)

add_executable(guitar_exciter_isolation_test
    RealtimeAllocHook.cpp
    GuitarExciterIsolationTest.cpp
)
target_link_libraries(guitar_exciter_isolation_test PRIVATE guitar_engine_core)
target_compile_definitions(guitar_exciter_isolation_test PRIVATE GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(guitar_exciter_isolation_test PRIVATE -O3 -Wall -Wextra)
add_test(
    NAME GuitarExciterIsolationSuite
    COMMAND guitar_exciter_isolation_test
)
set_tests_properties(GuitarExciterIsolationSuite PROPERTIES TIMEOUT 30)

add_executable(callback_perf_histogram_test
    CallbackPerfHistogramTest.cpp
)
target_include_directories(callback_perf_histogram_test PRIVATE ${ENGINE_ROOT}/include)
target_compile_options(callback_perf_histogram_test PRIVATE -O3 -Wall -Wextra)
add_test(
    NAME CallbackPerfHistogramSuite
    COMMAND callback_perf_histogram_test
)
set_tests_properties(CallbackPerfHistogramSuite PROPERTIES TIMEOUT 30)

add_executable(prepared_voice_pool_test PreparedVoicePoolTest.cpp)
target_include_directories(prepared_voice_pool_test PRIVATE ${ENGINE_ROOT}/include)
target_link_libraries(prepared_voice_pool_test PRIVATE Threads::Threads)
target_compile_options(prepared_voice_pool_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME PreparedVoicePoolOwnership COMMAND prepared_voice_pool_test)
set_tests_properties(PreparedVoicePoolOwnership PROPERTIES TIMEOUT 20)

add_executable(prepared_voice_install_test PreparedVoiceInstallTest.cpp)
target_link_libraries(prepared_voice_install_test PRIVATE guitar_engine_core)
target_compile_options(prepared_voice_install_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME PreparedVoiceInstallParity COMMAND prepared_voice_install_test)
set_tests_properties(PreparedVoiceInstallParity PROPERTIES TIMEOUT 10)

add_executable(prepared_voice_command_test PreparedVoiceCommandTest.cpp)
target_link_libraries(prepared_voice_command_test PRIVATE guitar_engine_core)
target_compile_options(prepared_voice_command_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME PreparedVoiceCommandLifecycle COMMAND prepared_voice_command_test)
set_tests_properties(PreparedVoiceCommandLifecycle PROPERTIES TIMEOUT 10)

add_executable(scheduler_lookahead_identity_test SchedulerLookAheadIdentityTest.cpp)
target_link_libraries(scheduler_lookahead_identity_test PRIVATE guitar_engine_core)
target_compile_options(scheduler_lookahead_identity_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME SchedulerLookAheadEventIdentity COMMAND scheduler_lookahead_identity_test)
set_tests_properties(SchedulerLookAheadEventIdentity PROPERTIES TIMEOUT 10)

add_executable(scheduler_lookahead_realtime_test RealtimeAllocHook.cpp SchedulerLookAheadRealtimeTest.cpp)
target_link_libraries(scheduler_lookahead_realtime_test PRIVATE guitar_engine_core)
target_compile_definitions(scheduler_lookahead_realtime_test PRIVATE GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(scheduler_lookahead_realtime_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME SchedulerLookAheadRealtimeAndUnderrun COMMAND scheduler_lookahead_realtime_test)
set_tests_properties(SchedulerLookAheadRealtimeAndUnderrun PROPERTIES TIMEOUT 20)


add_executable(sample_bank_lifetime_test SampleBankLifetimeTest.cpp)
target_link_libraries(sample_bank_lifetime_test PRIVATE guitar_engine_core)
target_compile_options(sample_bank_lifetime_test PRIVATE -O3 -Wall -Wextra)
add_test(NAME SampleBankLifetimeSuite COMMAND sample_bank_lifetime_test)
set_tests_properties(SampleBankLifetimeSuite PROPERTIES TIMEOUT 10)

add_executable(exact_pitch_gbank_test ExactPitchGbankTest.cpp)
target_link_libraries(exact_pitch_gbank_test PRIVATE guitar_engine_core)
target_compile_options(exact_pitch_gbank_test PRIVATE -O3 -Wall -Wextra)
add_test(
    NAME ExactPitchWithLoadedGbankSuite
    COMMAND exact_pitch_gbank_test ${ENGINE_ROOT}/../../assets/samples/guitar_v1.gbank
)
set_tests_properties(ExactPitchWithLoadedGbankSuite PROPERTIES TIMEOUT 30)

add_executable(c_abi_ios_bridge_test
    RealtimeAllocHook.cpp
    CAbiIosBridgeTest.cpp
)
target_link_libraries(c_abi_ios_bridge_test PRIVATE guitar_engine_core)
target_compile_definitions(c_abi_ios_bridge_test PRIVATE GUITAR_ENGINE_TEST_ALLOC_GUARD=1)
target_compile_options(c_abi_ios_bridge_test PRIVATE -O3 -Wall -Wextra)
add_test(
    NAME CAbiIosBridgeZeroAllocSuite
    COMMAND c_abi_ios_bridge_test
)
set_tests_properties(CAbiIosBridgeZeroAllocSuite PROPERTIES TIMEOUT 20)
