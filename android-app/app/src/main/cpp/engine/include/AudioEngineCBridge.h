#pragma once

/*
 * DaishuTuner cross-platform C-ABI bridge (C++17 implementation, pure C interface).
 *
 * 面向 iOS / 跨端宿主：封装 guitatuna::engine::AudioEngineCore 为不透明句柄
 * DaishuEngineHandle*，无任何 Android / JNI / Oboe 依赖，可直接被 Swift/Obj-C
 * 通过 AVAudioSourceNode 等实时回调路径调用。
 *
 * 线程约定（与 AudioEngineCore 一致）：
 * - daishu_engine_create / destroy / load_* / pluck_note / set_playing：非实时线程调用；
 * - daishu_engine_render_interleaved_f32：实时音频线程调用，严格零堆分配、零锁；
 * - daishu_engine_get_xrun_count：任意线程只读。
 */

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct DaishuEngineHandle DaishuEngineHandle;

/* 创建并 prepare 引擎；sample_rate <= 0 时使用引擎默认采样率。失败返回 NULL。 */
DaishuEngineHandle* daishu_engine_create(int32_t sample_rate);

/* 销毁引擎句柄（NULL 安全）。 */
void daishu_engine_destroy(DaishuEngineHandle* handle);

/* 加载 GBANK v1 采样库。成功返回 1，失败/参数非法返回 0。 */
int32_t daishu_engine_load_gbank(DaishuEngineHandle* handle, const uint8_t* data, size_t len);

/* 加载 GPL1 回放计划。成功返回 1，失败返回 0。 */
int32_t daishu_engine_load_plan_gpl1(
    DaishuEngineHandle* handle,
    const uint8_t* data,
    size_t len,
    int32_t loop_start,
    int32_t loop_end,
    double speed,
    int32_t transpose,
    uint8_t mute_mask
);

/*
 * 拨弦：string_idx 0..15 通道；midi_note 0..127；velocity 0..127（0 取默认力度）；
 * timbre_mode 0=auto 1=nylon(优先尼龙采样) 其余值保留；target_hz 仅当 exact_pitch != 0 时生效；
 * exact_pitch != 0 表示以 target_hz 精确音高渲染。入队成功返回 1，失败返回 0。
 */
int32_t daishu_engine_pluck_note(
    DaishuEngineHandle* handle,
    int32_t string_idx,
    int32_t midi_note,
    float velocity,
    int32_t timbre_mode,
    float target_hz,
    int32_t exact_pitch
);

/* 播放控制：playing != 0 激活已加载计划，0 停止回放并静音全部声部。 */
void daishu_engine_set_playing(DaishuEngineHandle* handle, int32_t playing);

/*
 * 实时渲染入口：输出 num_frames 帧交错立体声（out_stereo 长度 >= 2*num_frames）。
 * 严格零堆分配、零锁；handle/out_stereo 为 NULL 时静默返回。
 */
void daishu_engine_render_interleaved_f32(DaishuEngineHandle* handle, float* out_stereo, int32_t num_frames);

/* 读取累计 xrun 计数。 */
int64_t daishu_engine_get_xrun_count(const DaishuEngineHandle* handle);

#ifdef __cplusplus
} /* extern "C" */
#endif
