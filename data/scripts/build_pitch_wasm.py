#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
零外部依赖生成标准 W3C WebAssembly 二进制模块 (miniprogram/core/pitch.wasm)
导出:
  - memory (1 page = 64KB, Float32 PCM 输入存放在 byte offset 0..8192, NSDF 工作区存放在 8192..16384)
  - compute_nsdf(n: i32, tau_min: i32, tau_max: i32) -> i32
    在 WASM 线性内存中高速执行 O(N * tau_max) 归一化平方差函数 (NSDF) 核心内层循环，
    将每个延迟点 tau 的归一化相关性写入 byte offset 8192 + tau * 4 (f32)，返回峰值过零搜索所需的有效长度。
"""

from pathlib import Path


def uleb128(val: int) -> bytes:
    out = bytearray()
    while True:
        b = val & 0x7F
        val >>= 7
        if val == 0:
            out.append(b)
            break
        out.append(b | 0x80)
    return bytes(out)


def sleb128(val: int) -> bytes:
    out = bytearray()
    more = True
    while more:
        b = val & 0x7F
        val >>= 7
        if (val == 0 and (b & 0x40) == 0) or (val == -1 and (b & 0x40) != 0):
            more = False
        else:
            b |= 0x80
        out.append(b)
    return bytes(out)


def section(sec_id: int, payload: bytes) -> bytes:
    return bytes([sec_id]) + uleb128(len(payload)) + payload


def vec(items: list) -> bytes:
    return uleb128(len(items)) + b"".join(items)


def export_entry(name: str, kind: int, idx: int) -> bytes:
    nb = name.encode("utf-8")
    return uleb128(len(nb)) + nb + bytes([kind]) + uleb128(idx)


def build_wasm_bytes() -> bytes:
    # Types
    I32 = 0x7F
    F32 = 0x7D

    # Type 0: (n: i32, tau_min: i32, tau_max: i32) -> i32
    func_type_0 = bytes([0x60, 3, I32, I32, I32, 1, I32])
    sec_type = section(1, vec([func_type_0]))

    # Function 0 uses type 0
    sec_func = section(3, vec([uleb128(0)]))

    # Memory: min 1 page (64KB), max 2 pages
    mem_entry = bytes([0x01]) + uleb128(1) + uleb128(2)
    sec_mem = section(5, vec([mem_entry]))

    # Exports: memory (kind=2, idx=0), compute_nsdf (kind=0, idx=0)
    sec_export = section(7, vec([
        export_entry("memory", 2, 0),
        export_entry("compute_nsdf", 0, 0),
    ]))

    # Locals in compute_nsdf(p0=n:i32, p1=tau_min:i32, p2=tau_max:i32):
    # l3=tau:i32, l4=j:i32, l5=limit:i32
    # l6=acf:f32, l7=norm:f32, l8=xj:f32, l9=xjt:f32
    locals_decl = vec([
        uleb128(3) + bytes([I32]),  # l3, l4, l5
        uleb128(4) + bytes([F32]),  # l6, l7, l8, l9
    ])

    import struct
    f32_zero = b"\x43" + struct.pack("<f", 0.0)
    f32_two = b"\x43" + struct.pack("<f", 2.0)
    f32_eps = b"\x43" + struct.pack("<f", 1e-9)

    # WebAssembly opcodes
    # l3 = tau_min
    # block $break_outer
    #   loop $outer
    #     br_if $break_outer (l3 >= tau_max)
    #     l5 = n - l3 (limit)
    #     l6 = 0.0 (acf)
    #     l7 = 1e-9 (norm)
    #     l4 = 0 (j)
    #     block $break_inner
    #       loop $inner
    #         br_if $break_inner (l4 >= l5)
    #         l8 = f32.load(l4 << 2)
    #         l9 = f32.load((l4 + l3) << 2)
    #         l6 = l6 + l8 * l9
    #         l7 = l7 + (l8 * l8 + l9 * l9)
    #         l4 = l4 + 1
    #         br $inner
    #       end
    #     end
    #     f32.store(8192 + (l3 << 2), (2.0 * l6) / l7)
    #     l3 = l3 + 1
    #     br $outer
    #   end
    # end
    # return tau_max
    code_ops = bytearray()
    # l3 = p1 (tau_min)
    code_ops += b"\x20\x01\x21\x03"

    # block $break_outer (void = 0x40), loop $outer (void = 0x40)
    code_ops += b"\x02\x40\x03\x40"
    # if l3 >= p2 (i32.ge_s = 0x4E) br 1 ($break_outer)
    code_ops += b"\x20\x03\x20\x02\x4E\x0D\x01"

    # l5 = p0 - l3
    code_ops += b"\x20\x00\x20\x03\x6B\x21\x05"
    # l6 = 0.0
    code_ops += f32_zero + b"\x21\x06"
    # l7 = 1e-9
    code_ops += f32_eps + b"\x21\x07"
    # l4 = 0
    code_ops += b"\x41\x00\x21\x04"

    # block $break_inner, loop $inner
    code_ops += b"\x02\x40\x03\x40"
    # if l4 >= l5 br 1
    code_ops += b"\x20\x04\x20\x05\x4E\x0D\x01"

    # l8 = f32.load align=2 offset=0 (l4 << 2)
    code_ops += b"\x20\x04\x41\x02\x74\x2A\x02\x00\x21\x08"
    # l9 = f32.load align=2 offset=0 ((l4 + l3) << 2)
    code_ops += b"\x20\x04\x20\x03\x6A\x41\x02\x74\x2A\x02\x00\x21\x09"

    # l6 = l6 + (l8 * l9)   (f32.mul=0x94, f32.add=0x92)
    code_ops += b"\x20\x06\x20\x08\x20\x09\x94\x92\x21\x06"
    # l7 = l7 + ((l8 * l8) + (l9 * l9))
    code_ops += b"\x20\x07\x20\x08\x20\x08\x94\x20\x09\x20\x09\x94\x92\x92\x21\x07"

    # l4 = l4 + 1; br 0 ($inner)
    code_ops += b"\x20\x04\x41\x01\x6A\x21\x04\x0C\x00"
    # end $inner, end $break_inner
    code_ops += b"\x0B\x0B"

    # f32.store align=2 offset=8192 (addr = l3 << 2, val = (2.0 * l6) / l7)  (f32.store=0x38, f32.div=0x95)
    code_ops += b"\x20\x03\x41\x02\x74"
    code_ops += f32_two + b"\x20\x06\x94\x20\x07\x95"
    code_ops += b"\x38\x02" + uleb128(8192)

    # l3 = l3 + 1; br 0 ($outer)
    code_ops += b"\x20\x03\x41\x01\x6A\x21\x03\x0C\x00"
    # end $outer, end $break_outer
    code_ops += b"\x0B\x0B"

    # return p2 (tau_max) + end func
    code_ops += b"\x20\x02\x0B"

    func_body = locals_decl + bytes(code_ops)
    body_with_len = uleb128(len(func_body)) + func_body
    sec_code = section(10, vec([body_with_len]))

    header = b"\x00asm\x01\x00\x00\x00"
    return header + sec_type + sec_func + sec_mem + sec_export + sec_code


def main():
    out_path = Path(__file__).resolve().parent.parent.parent / "miniprogram" / "core" / "pitch.wasm"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    wasm_bytes = build_wasm_bytes()
    out_path.write_bytes(wasm_bytes)
    print(f"[OK] Generated W3C WebAssembly binary: {out_path} ({len(wasm_bytes)} bytes)")


if __name__ == "__main__":
    main()
