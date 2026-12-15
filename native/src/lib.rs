#![allow(unsafe_op_in_unsafe_fn)]

mod entity;
mod noise;
mod terrain;
mod weather;

use std::ffi::c_void;
use std::mem::size_of;
use std::panic::{UnwindSafe, catch_unwind};
use std::ptr;
use std::slice;
use std::sync::OnceLock;

pub const ABI_VERSION: i32 = 8;
pub const OK: i32 = 0;
pub const SKIP: i32 = 1;
pub const INVALID_BUFFER: i32 = -1;
pub const PANIC: i32 = -2;
pub const POOL_FULL: i32 = -3;
pub const SKIP_BATCH: i32 = -4;

pub const FEATURE_AVX2_FMA: i32 = 1 << 0;

const MAX_ENTITY_VERTICES: i32 = 256;
const MAX_ENTITY_INPUT: i32 = 12 + MAX_ENTITY_VERTICES / 4 * 41;

type Env = *const *const *const c_void;
type Object = *mut c_void;

static CPU_FEATURES: OnceLock<i32> = OnceLock::new();

#[inline]
pub fn cpu_features() -> i32 {
    *CPU_FEATURES.get_or_init(|| {
        #[cfg(target_arch = "x86_64")]
        {
            if std::arch::is_x86_feature_detected!("avx2")
                && std::arch::is_x86_feature_detected!("fma")
            {
                return FEATURE_AVX2_FMA;
            }
        }
        0
    })
}

#[inline]
pub fn has_avx2_fma() -> bool {
    (cpu_features() & FEATURE_AVX2_FMA) != 0
}

fn guarded(body: impl FnOnce() -> i32 + UnwindSafe) -> i32 {
    catch_unwind(body).unwrap_or(PANIC)
}

fn guarded_i64(body: impl FnOnce() -> i64 + UnwindSafe) -> i64 {
    catch_unwind(body).unwrap_or(PANIC as i64)
}

/// Validates a raw off-heap pointer + byte capacity without any JNI vtable lookup.
#[inline]
unsafe fn checked_slice<'a, T>(addr: i64, byte_len: i32, elems: usize) -> Option<&'a [T]> {
    if addr == 0 || byte_len < 0 {
        return None;
    }
    let bytes = byte_len as usize;
    let needed = elems.checked_mul(size_of::<T>())?;
    if bytes < needed || needed > isize::MAX as usize {
        return None;
    }
    let ptr = addr as usize as *const T;
    if ptr.is_null() || !ptr.is_aligned() {
        return None;
    }
    Some(unsafe { slice::from_raw_parts(ptr, elems) })
}

#[inline]
unsafe fn checked_slice_mut<'a, T>(addr: i64, byte_len: i32, elems: usize) -> Option<&'a mut [T]> {
    if addr == 0 || byte_len < 0 {
        return None;
    }
    let bytes = byte_len as usize;
    let needed = elems.checked_mul(size_of::<T>())?;
    if bytes < needed || needed > isize::MAX as usize {
        return None;
    }
    let ptr = addr as usize as *mut T;
    if ptr.is_null() || !ptr.is_aligned() {
        return None;
    }
    Some(unsafe { slice::from_raw_parts_mut(ptr, elems) })
}

#[inline]
fn checked_byte_ptr(addr: i64, byte_len: i32, min_bytes: usize) -> Option<*mut u8> {
    if addr == 0 || byte_len < 0 {
        return None;
    }
    let cap = byte_len as usize;
    if cap < min_bytes || min_bytes > isize::MAX as usize {
        return None;
    }
    let ptr = addr as usize as *mut u8;
    if ptr.is_null() {
        return None;
    }
    Some(ptr)
}

// ============================= PHASE 0: ABI & CPU CAPABILITIES =============================

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_abiVersion(
    _env: Env,
    _class: Object,
) -> i32 {
    ABI_VERSION
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_cpuFeatures(
    _env: Env,
    _class: Object,
) -> i32 {
    guarded(cpu_features)
}

// ============================= RUST #1: ENTITY ARENA & AVX2 KERNELS =============================

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_allocGeometry(
    _env: Env,
    _class: Object,
    src_ptr: i64,
    byte_len: i32,
) -> i64 {
    guarded_i64(|| {
        if byte_len <= 0 {
            return INVALID_BUFFER as i64;
        }
        let Some(blob) = (unsafe { checked_slice::<u8>(src_ptr, byte_len, byte_len as usize) }) else {
            return INVALID_BUFFER as i64;
        };
        entity::alloc_geometry(blob)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_freeGeometry(
    _env: Env,
    _class: Object,
    handle: i64,
) -> i32 {
    guarded(|| entity::free_geometry(handle))
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_geometryVertices(
    _env: Env,
    _class: Object,
    handle: i64,
) -> i32 {
    guarded(|| entity::geometry_vertices(handle))
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_writeEntityPart56(
    _env: Env,
    _class: Object,
    handle: i64,
    m00: f32,
    m10: f32,
    m20: f32,
    m30: f32,
    m01: f32,
    m11: f32,
    m21: f32,
    m31: f32,
    m02: f32,
    m12: f32,
    m22: f32,
    m32: f32,
    out_ptr: i64,
    out_cap_bytes: i32,
    foil_ptr: i64,
    foil_cap_bytes: i32,
    color: u32,
    overlay: u32,
    light: u32,
    entity_ids: u32,
    item: i16,
    format_flags: i32,
) -> i32 {
    guarded(|| {
        if out_ptr == 0 || out_cap_bytes < 0 || foil_cap_bytes < 0 {
            return INVALID_BUFFER;
        }
        let pos_mat = [m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32];
        let norm_mat = [0.0f32; 9];
        let layout = entity::Layout {
            color,
            overlay,
            light,
            entity_ids,
            item,
        };
        unsafe {
            entity::write_part(
                handle,
                &pos_mat,
                &norm_mat,
                out_ptr as usize as *mut u8,
                out_cap_bytes as usize,
                foil_ptr as usize as *mut u8,
                foil_cap_bytes as usize,
                layout,
                format_flags,
            )
        }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_writeEntityPart36(
    _env: Env,
    _class: Object,
    handle: i64,
    m00: f32,
    m10: f32,
    m20: f32,
    m30: f32,
    m01: f32,
    m11: f32,
    m21: f32,
    m31: f32,
    m02: f32,
    m12: f32,
    m22: f32,
    m32: f32,
    n00: f32,
    n10: f32,
    n20: f32,
    n01: f32,
    n11: f32,
    n21: f32,
    n02: f32,
    n12: f32,
    n22: f32,
    out_ptr: i64,
    out_cap_bytes: i32,
    foil_ptr: i64,
    foil_cap_bytes: i32,
    color: u32,
    overlay: u32,
    light: u32,
    format_flags: i32,
) -> i32 {
    guarded(|| {
        if out_ptr == 0 || out_cap_bytes < 0 || foil_cap_bytes < 0 {
            return INVALID_BUFFER;
        }
        let pos_mat = [m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32];
        let norm_mat = [n00, n10, n20, n01, n11, n21, n02, n12, n22];
        let layout = entity::Layout {
            color,
            overlay,
            light,
            entity_ids: 0,
            item: 0,
        };
        unsafe {
            entity::write_part(
                handle,
                &pos_mat,
                &norm_mat,
                out_ptr as usize as *mut u8,
                out_cap_bytes as usize,
                foil_ptr as usize as *mut u8,
                foil_cap_bytes as usize,
                layout,
                format_flags,
            )
        }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_writeEntityBatch(
    _env: Env,
    _class: Object,
    cmd_ptr: i64,
    cmd_count: i32,
    out_ptr: i64,
    out_cap_bytes: i32,
    foil_ptr: i64,
    foil_cap_bytes: i32,
    format_flags: i32,
) -> i32 {
    guarded(|| {
        if cmd_count <= 0 || cmd_count > 65_536 || out_ptr == 0 || out_cap_bytes < 0 || foil_cap_bytes < 0 {
            return INVALID_BUFFER;
        }
        let count = cmd_count as usize;
        let Some(cmd_bytes) = count.checked_mul(entity::DRAW_CMD_BYTES) else {
            return INVALID_BUFFER;
        };
        let Ok(cmd_bytes_i32) = i32::try_from(cmd_bytes) else {
            return INVALID_BUFFER;
        };
        let Some(cmds) = (unsafe { checked_slice::<u8>(cmd_ptr, cmd_bytes_i32, cmd_bytes) }) else {
            return INVALID_BUFFER;
        };
        unsafe {
            entity::write_batch(
                cmds,
                count,
                out_ptr as usize as *mut u8,
                out_cap_bytes as usize,
                foil_ptr as usize as *mut u8,
                foil_cap_bytes as usize,
                format_flags,
            )
        }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_writeEntityRaw(
    _env: Env,
    _class: Object,
    source_ptr: i64,
    source_cap_bytes: i32,
    source_floats: i32,
    destination: i64,
    position_tex: i64,
    vertices: i32,
    fused: u8,
    color: u32,
    overlay: u32,
    light: u32,
    entity_ids: u32,
    item: i16,
) -> i32 {
    guarded(|| {
        if !(53..=MAX_ENTITY_INPUT).contains(&source_floats)
            || !(4..=MAX_ENTITY_VERTICES).contains(&vertices)
            || vertices % 4 != 0
            || destination == 0
        {
            return INVALID_BUFFER;
        }
        let len = source_floats as usize;
        let Some(source) = (unsafe { checked_slice::<f32>(source_ptr, source_cap_bytes, len) }) else {
            return INVALID_BUFFER;
        };
        let layout = entity::Layout {
            color,
            overlay,
            light,
            entity_ids,
            item,
        };
        unsafe {
            entity::write_legacy(
                source,
                destination as usize as *mut u8,
                position_tex as usize as *mut u8,
                vertices as usize,
                fused != 0,
                layout,
            )
        }
    })
}

// ============================= RUST #2: AVX2 BATCH NOISE (PERLIN & BLENDED) =============================

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_registerPerlin(
    _env: Env,
    _class: Object,
    octaves_ptr: i64,
    byte_len: i32,
    octave_count: i32,
) -> i64 {
    guarded_i64(|| {
        if !(1..=32).contains(&octave_count) {
            return INVALID_BUFFER as i64;
        }
        let Some(octs) = (unsafe { checked_slice::<noise::Octave>(octaves_ptr, byte_len, octave_count as usize) }) else {
            return INVALID_BUFFER as i64;
        };
        noise::register_perlin(octs)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_registerBlended(
    _env: Env,
    _class: Object,
    octaves_ptr: i64,
    byte_len: i32,
    present_mask: i64,
    xz_multiplier: f64,
    y_multiplier: f64,
    xz_factor: f64,
    y_factor: f64,
    smear_scale_multiplier: f64,
) -> i64 {
    guarded_i64(|| {
        let Some(octs) = (unsafe { checked_slice::<noise::Octave>(octaves_ptr, byte_len, 40) }) else {
            return INVALID_BUFFER as i64;
        };
        let Ok(arr): Result<&[noise::Octave; 40], _> = octs.try_into() else {
            return INVALID_BUFFER as i64;
        };
        noise::register_blended(
            arr,
            present_mask as u64,
            xz_multiplier,
            y_multiplier,
            xz_factor,
            y_factor,
            smear_scale_multiplier,
        )
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_registerNormalNoise(
    _env: Env,
    _class: Object,
    octaves_ptr: i64,
    byte_len: i32,
    first_count: i32,
    second_count: i32,
    overall_value_factor: f64,
) -> i64 {
    guarded_i64(|| {
        if !(0..=32).contains(&first_count) || !(0..=32).contains(&second_count) {
            return INVALID_BUFFER as i64;
        }
        let fc = first_count as usize;
        let sc = second_count as usize;
        let total = fc + sc;
        if total == 0 {
            return noise::register_normal_noise(&[], &[], overall_value_factor);
        }
        let Some(octs) = (unsafe { checked_slice::<noise::Octave>(octaves_ptr, byte_len, total) }) else {
            return INVALID_BUFFER as i64;
        };
        noise::register_normal_noise(&octs[..fc], &octs[fc..total], overall_value_factor)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalNormalCoords(
    _env: Env,
    _class: Object,
    handle: i64,
    x_ptr: i64,
    y_ptr: i64,
    z_ptr: i64,
    out_ptr: i64,
    count: i32,
) -> i32 {
    guarded(|| {
        if count <= 0 || count > 1_048_576 {
            return INVALID_BUFFER;
        }
        let n = count as usize;
        let bytes = match i32::try_from(n.saturating_mul(size_of::<f64>())) {
            Ok(b) => b,
            Err(_) => return INVALID_BUFFER,
        };
        let (Some(xs), Some(ys), Some(zs), Some(out)) = (unsafe {
            (
                checked_slice::<f64>(x_ptr, bytes, n),
                checked_slice::<f64>(y_ptr, bytes, n),
                checked_slice::<f64>(z_ptr, bytes, n),
                checked_slice_mut::<f64>(out_ptr, bytes, n),
            )
        }) else {
            return INVALID_BUFFER;
        };
        noise::eval_normal_coords(handle, xs, ys, zs, out)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalNormalGrid(
    _env: Env,
    _class: Object,
    handle: i64,
    x0: f64,
    dx: f64,
    nx: i32,
    y0: f64,
    dy: f64,
    ny: i32,
    z0: f64,
    dz: f64,
    nz: i32,
    order: i32,
    out_ptr: i64,
    out_cap_bytes: i32,
) -> i32 {
    guarded(|| {
        if nx <= 0 || ny <= 0 || nz <= 0 {
            return INVALID_BUFFER;
        }
        let Some(total) = (nx as usize)
            .checked_mul(ny as usize)
            .and_then(|v| v.checked_mul(nz as usize))
        else {
            return INVALID_BUFFER;
        };
        if total > 1_048_576 {
            return INVALID_BUFFER;
        }
        let Some(out) = (unsafe { checked_slice_mut::<f64>(out_ptr, out_cap_bytes, total) }) else {
            return INVALID_BUFFER;
        };
        noise::eval_normal_grid(
            handle,
            x0,
            dx,
            nx as usize,
            y0,
            dy,
            ny as usize,
            z0,
            dz,
            nz as usize,
            order,
            out,
        )
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_freeNoise(
    _env: Env,
    _class: Object,
    handle: i64,
) -> i32 {
    guarded(|| noise::free_noise(handle))
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalPerlinCoords(
    _env: Env,
    _class: Object,
    handle: i64,
    x_ptr: i64,
    y_ptr: i64,
    z_ptr: i64,
    out_ptr: i64,
    count: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: u8,
) -> i32 {
    guarded(|| {
        if count <= 0 || count > 1_048_576 {
            return INVALID_BUFFER;
        }
        let n = count as usize;
        let bytes = match i32::try_from(n.saturating_mul(size_of::<f64>())) {
            Ok(b) => b,
            Err(_) => return INVALID_BUFFER,
        };
        let (Some(xs), Some(ys), Some(zs), Some(out)) = (unsafe {
            (
                checked_slice::<f64>(x_ptr, bytes, n),
                checked_slice::<f64>(y_ptr, bytes, n),
                checked_slice::<f64>(z_ptr, bytes, n),
                checked_slice_mut::<f64>(out_ptr, bytes, n),
            )
        }) else {
            return INVALID_BUFFER;
        };
        noise::eval_perlin_coords(handle, xs, ys, zs, out, y_scale, y_limit, use_origin != 0)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalPerlinGrid(
    _env: Env,
    _class: Object,
    handle: i64,
    x0: f64,
    dx: f64,
    nx: i32,
    y0: f64,
    dy: f64,
    ny: i32,
    z0: f64,
    dz: f64,
    nz: i32,
    order: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: u8,
    out_ptr: i64,
    out_cap_bytes: i32,
) -> i32 {
    guarded(|| {
        if nx <= 0 || ny <= 0 || nz <= 0 {
            return INVALID_BUFFER;
        }
        let Some(total) = (nx as usize)
            .checked_mul(ny as usize)
            .and_then(|v| v.checked_mul(nz as usize))
        else {
            return INVALID_BUFFER;
        };
        if total > 1_048_576 {
            return INVALID_BUFFER;
        }
        let Some(out) = (unsafe { checked_slice_mut::<f64>(out_ptr, out_cap_bytes, total) }) else {
            return INVALID_BUFFER;
        };
        noise::eval_perlin_grid(
            handle,
            x0,
            dx,
            nx as usize,
            y0,
            dy,
            ny as usize,
            z0,
            dz,
            nz as usize,
            order,
            y_scale,
            y_limit,
            use_origin != 0,
            out,
        )
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalBlendedCoords(
    _env: Env,
    _class: Object,
    handle: i64,
    x_ptr: i64,
    y_ptr: i64,
    z_ptr: i64,
    out_ptr: i64,
    count: i32,
) -> i32 {
    guarded(|| {
        if count <= 0 || count > 1_048_576 {
            return INVALID_BUFFER;
        }
        let n = count as usize;
        let ibytes = match i32::try_from(n.saturating_mul(size_of::<i32>())) {
            Ok(b) => b,
            Err(_) => return INVALID_BUFFER,
        };
        let dbytes = match i32::try_from(n.saturating_mul(size_of::<f64>())) {
            Ok(b) => b,
            Err(_) => return INVALID_BUFFER,
        };
        let (Some(xs), Some(ys), Some(zs), Some(out)) = (unsafe {
            (
                checked_slice::<i32>(x_ptr, ibytes, n),
                checked_slice::<i32>(y_ptr, ibytes, n),
                checked_slice::<i32>(z_ptr, ibytes, n),
                checked_slice_mut::<f64>(out_ptr, dbytes, n),
            )
        }) else {
            return INVALID_BUFFER;
        };
        noise::eval_blended_coords(handle, xs, ys, zs, out)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_evalBlendedGrid(
    _env: Env,
    _class: Object,
    handle: i64,
    x0: i32,
    dx: i32,
    nx: i32,
    y0: i32,
    dy: i32,
    ny: i32,
    z0: i32,
    dz: i32,
    nz: i32,
    order: i32,
    out_ptr: i64,
    out_cap_bytes: i32,
) -> i32 {
    guarded(|| {
        if nx <= 0 || ny <= 0 || nz <= 0 {
            return INVALID_BUFFER;
        }
        let Some(total) = (nx as usize)
            .checked_mul(ny as usize)
            .and_then(|v| v.checked_mul(nz as usize))
        else {
            return INVALID_BUFFER;
        };
        if total > 1_048_576 {
            return INVALID_BUFFER;
        }
        let Some(out) = (unsafe { checked_slice_mut::<f64>(out_ptr, out_cap_bytes, total) }) else {
            return INVALID_BUFFER;
        };
        noise::eval_blended_grid(
            handle,
            x0,
            dx,
            nx as usize,
            y0,
            dy,
            ny as usize,
            z0,
            dz,
            nz as usize,
            order,
            out,
        )
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_sampleOctavesRaw(
    _env: Env,
    _class: Object,
    data_ptr: i64,
    data_cap_bytes: i32,
    output_ptr: i64,
    output_cap_bytes: i32,
    count: i32,
    x: f64,
    y: f64,
    z: f64,
    y_scale: f64,
    y_limit: f64,
    use_origin: u8,
    weighted: u8,
) -> i32 {
    guarded(|| {
        if !(1..=32).contains(&count) {
            return INVALID_BUFFER;
        }
        let count = count as usize;
        let Some(data) = (unsafe { checked_slice::<noise::Octave>(data_ptr, data_cap_bytes, count) }) else {
            return INVALID_BUFFER;
        };
        let Some(output) = (unsafe { checked_slice_mut::<f64>(output_ptr, output_cap_bytes, count) }) else {
            return INVALID_BUFFER;
        };
        noise::sample(
            data,
            output,
            [x, y, z],
            y_scale,
            y_limit,
            use_origin != 0,
            weighted != 0,
        )
    })
}

// ============================= RUST #3: TERRAIN (XHFP S2 + DIRECT SORT A1 + RUNS) =============================

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_finalizeXhfTerrainQuads(
    _env: Env,
    _class: Object,
    buf_ptr: i64,
    buf_cap_bytes: i32,
    start_byte: i32,
    quad_count: i32,
) -> i32 {
    guarded(|| {
        if buf_ptr == 0 || start_byte < 0 || quad_count < 0 {
            return INVALID_BUFFER;
        }
        if quad_count == 0 {
            return OK;
        }
        let q = quad_count as usize;
        let Some(quad_bytes) = q.checked_mul(terrain::XHFP_QUAD_BYTES) else {
            return INVALID_BUFFER;
        };
        let Some(end_byte) = (start_byte as usize).checked_add(quad_bytes) else {
            return INVALID_BUFFER;
        };
        if buf_cap_bytes >= 0 && (buf_cap_bytes as usize) < end_byte {
            return INVALID_BUFFER;
        }
        if end_byte > isize::MAX as usize {
            return INVALID_BUFFER;
        }
        let start_ptr = unsafe { (buf_ptr as usize as *mut u8).add(start_byte as usize) };
        unsafe { terrain::finalize_xhfp_quads(start_ptr, q) }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_sortQuadsDirect(
    _env: Env,
    _class: Object,
    vert_ptr: i64,
    vert_start_byte: i32,
    vertex_stride: i32,
    quad_count: i32,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_centers_ptr: i64,
    out_index_ptr: i64,
    out_index_cap_bytes: i32,
    index_u32: u8,
) -> i32 {
    guarded(|| {
        if vert_ptr == 0
            || vert_start_byte < 0
            || vertex_stride < 12
            || quad_count <= 0
            || out_index_ptr == 0
            || out_index_cap_bytes < 0
        {
            return INVALID_BUFFER;
        }
        let u32_mode = index_u32 != 0;
        let q = quad_count as usize;
        let elem_bytes = if u32_mode { 4usize } else { 2usize };
        let Some(needed_idx_bytes) = q.checked_mul(6).and_then(|v| v.checked_mul(elem_bytes)) else {
            return INVALID_BUFFER;
        };
        let Some(idx_ptr) = checked_byte_ptr(out_index_ptr, out_index_cap_bytes, needed_idx_bytes) else {
            return INVALID_BUFFER;
        };
        let v_start = unsafe { (vert_ptr as usize as *const u8).add(vert_start_byte as usize) };
        let centers = if out_centers_ptr == 0 {
            ptr::null_mut()
        } else {
            out_centers_ptr as usize as *mut f32
        };
        unsafe {
            terrain::sort_quads_direct(
                v_start,
                vertex_stride as usize,
                q,
                cam_x,
                cam_y,
                cam_z,
                sort_mode,
                centers,
                idx_ptr,
                u32_mode,
            )
        }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_sortQuadCentersDirect(
    _env: Env,
    _class: Object,
    centers_ptr: i64,
    quad_count: i32,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_index_ptr: i64,
    out_index_cap_bytes: i32,
    index_u32: u8,
) -> i32 {
    guarded(|| {
        if centers_ptr == 0 || quad_count <= 0 || out_index_ptr == 0 || out_index_cap_bytes < 0 {
            return INVALID_BUFFER;
        }
        let u32_mode = index_u32 != 0;
        let q = quad_count as usize;
        let elem_bytes = if u32_mode { 4usize } else { 2usize };
        let Some(needed_idx_bytes) = q.checked_mul(6).and_then(|v| v.checked_mul(elem_bytes)) else {
            return INVALID_BUFFER;
        };
        let Some(idx_ptr) = checked_byte_ptr(out_index_ptr, out_index_cap_bytes, needed_idx_bytes) else {
            return INVALID_BUFFER;
        };
        unsafe {
            terrain::sort_quad_centers_direct(
                centers_ptr as usize as *const f32,
                q,
                cam_x,
                cam_y,
                cam_z,
                sort_mode,
                idx_ptr,
                u32_mode,
            )
        }
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_unpackSectionRunsRaw(
    _env: Env,
    _class: Object,
    input_ptr: i64,
    input_cap_bytes: i32,
    output_ptr: i64,
    output_cap_bytes: i32,
    bits: i32,
) -> i32 {
    guarded(|| {
        if !(4..=8).contains(&bits) {
            return INVALID_BUFFER;
        }
        let bits = bits as usize;
        let words = terrain::SECTION_SIZE.div_ceil(64 / bits);
        let Some(input) = (unsafe { checked_slice::<u64>(input_ptr, input_cap_bytes, words) }) else {
            return INVALID_BUFFER;
        };
        let Some(output) = (unsafe {
            checked_slice_mut::<u32>(output_ptr, output_cap_bytes, 1 + terrain::MAX_SECTION_RUNS)
        }) else {
            return INVALID_BUFFER;
        };
        terrain::unpack_runs(input, output, bits)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_unpackSectionDenseRaw(
    _env: Env,
    _class: Object,
    input_ptr: i64,
    input_cap_bytes: i32,
    output_ptr: i64,
    output_cap_bytes: i32,
    bits: i32,
) -> i32 {
    guarded(|| {
        if !(4..=8).contains(&bits) {
            return INVALID_BUFFER;
        }
        let bits = bits as usize;
        let words = terrain::SECTION_SIZE.div_ceil(64 / bits);
        let Some(input) = (unsafe { checked_slice::<u64>(input_ptr, input_cap_bytes, words) }) else {
            return INVALID_BUFFER;
        };
        let Some(output) = (unsafe {
            checked_slice_mut::<u8>(output_ptr, output_cap_bytes, terrain::SECTION_SIZE)
        }) else {
            return INVALID_BUFFER;
        };
        terrain::unpack_dense(input, output, bits);
        OK
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_sortQuadsRaw(
    _env: Env,
    _class: Object,
    workspace_ptr: i64,
    workspace_cap_bytes: i32,
    count: i32,
    primitive: u8,
) -> i32 {
    guarded(|| {
        if !(2..=65_536).contains(&count) {
            return INVALID_BUFFER;
        }
        let count = count as usize;
        let Some(workspace) = (unsafe {
            checked_slice_mut::<u32>(workspace_ptr, workspace_cap_bytes, count * 4)
        }) else {
            return INVALID_BUFFER;
        };
        let (distances, work) = workspace.split_at_mut(count);
        let (indices, work) = work.split_at_mut(count);
        let (scratch, keys) = work.split_at_mut(count);
        terrain::sort(distances, indices, scratch, keys, primitive != 0)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_io_github_stannummc_stannum_natives_NativeKernels_fillWeatherColumnsRaw(
    _env: Env,
    _class: Object,
    output_ptr: i64,
    output_cap_bytes: i32,
    min_x: i32,
    min_z: i32,
    snow: u8,
) -> i32 {
    guarded(|| {
        if snow != 0 {
            let len = weather::COLUMNS * weather::SNOW_VALUES;
            let Some(out) = (unsafe { checked_slice_mut::<f64>(output_ptr, output_cap_bytes, len) }) else {
                return INVALID_BUFFER;
            };
            weather::fill_snow(min_x, min_z, out);
        } else {
            let len = weather::COLUMNS;
            let Some(out) = (unsafe { checked_slice_mut::<f32>(output_ptr, output_cap_bytes, len) }) else {
                return INVALID_BUFFER;
            };
            weather::fill_rain(min_x, min_z, out);
        }
        OK
    })
}

#[cfg(test)]
mod tests {
    use super::{ABI_VERSION, PANIC, SKIP, cpu_features, guarded};

    #[test]
    fn reports_panics_without_unwinding_through_jni() {
        assert_eq!(guarded(|| panic!("test native panic")), PANIC);
        assert_eq!(guarded(|| SKIP), SKIP);
        assert_eq!(ABI_VERSION, 8);
        let _ = cpu_features();
    }
}
