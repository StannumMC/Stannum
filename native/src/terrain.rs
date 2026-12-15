use crate::entity::{
    exact_f64_rsqrt8_avx2, exact_f64_sqrt8_avx2, pack_snorm8_avx2, rsqrt_exact, snorm_pack,
};
use crate::{INVALID_BUFFER, OK, SKIP, has_avx2_fma};
use std::cell::RefCell;
use std::ptr;

pub const SECTION_SIZE: usize = 4096;
pub const MAX_SECTION_RUNS: usize = 512;

pub const XHFP_VERTEX_STRIDE: usize = 40;
pub const XHFP_QUAD_BYTES: usize = XHFP_VERTEX_STRIDE * 4; // 160 bytes
const XHFP_POS_SCALE: f32 = 1.0 / 2048.0; // 4.8828125E-4f
const XHFP_POS_OFFSET: f32 = 8.0;
const XHFP_UV_SCALE: f32 = 1.0 / 32768.0; // 3.0517578E-5f

pub const SORT_MODE_DISTANCE_SQ: i32 = 0;
pub const SORT_MODE_ORTHO_Z: i32 = 1;
pub const MAX_DIRECT_QUADS_U16: usize = 16_384;
pub const MAX_DIRECT_QUADS_U32: usize = 262_144;

struct SortScratch {
    keys: Vec<u32>,
    a: Vec<u32>,
    b: Vec<u32>,
}

impl SortScratch {
    fn new() -> Self {
        Self {
            keys: Vec::new(),
            a: Vec::new(),
            b: Vec::new(),
        }
    }

    fn ensure(&mut self, n: usize) {
        if self.keys.len() < n {
            self.keys.resize(n, 0);
        }
        if self.a.len() < n {
            self.a.resize(n, 0);
        }
        if self.b.len() < n {
            self.b.resize(n, 0);
        }
    }
}

thread_local! {
    static DIRECT_SORT_SCRATCH: RefCell<SortScratch> = RefCell::new(SortScratch::new());
}

// ============================= S2: XHFPTerrainVertex AVX2 8-QUAD FINALIZER =============================

/// Finalizes `quad_count` 40-byte XHFP terrain quads in-place starting at `buf`.
/// Reads quantized u16 pos (+0,+2,+4), UV (+12,+14), and flip flag bit 0 at vertex 3's +28 (`quad_base + 148`).
/// Leaves +20 (`midTexCoord`) untouched. Writes NormI8 tangent (+24) and normal (+28) to all 4 vertices.
pub unsafe fn finalize_xhfp_quads(buf: *mut u8, quad_count: usize) -> i32 {
    if buf.is_null() {
        return INVALID_BUFFER;
    }
    if quad_count == 0 {
        return OK;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        unsafe { finalize_xhfp_quads_avx2(buf, quad_count) };
        return OK;
    }
    unsafe { finalize_xhfp_quads_scalar(buf, quad_count) };
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn finalize_xhfp_quads_avx2(buf: *mut u8, quad_count: usize) {
    use std::arch::x86_64::*;

    let pos_scale = _mm256_set1_ps(XHFP_POS_SCALE);
    let pos_off = _mm256_set1_ps(XHFP_POS_OFFSET);
    let uv_scale = _mm256_set1_ps(XHFP_UV_SCALE);
    let zero = _mm256_setzero_ps();
    let one = _mm256_set1_ps(1.0);
    let neg_one = _mm256_set1_ps(-1.0);

    let mut q = 0usize;
    while q + 8 <= quad_count {
        let mut x0i = [0i32; 8];
        let mut y0i = [0i32; 8];
        let mut z0i = [0i32; 8];
        let mut x1i = [0i32; 8];
        let mut y1i = [0i32; 8];
        let mut z1i = [0i32; 8];
        let mut x2i = [0i32; 8];
        let mut y2i = [0i32; 8];
        let mut z2i = [0i32; 8];
        let mut x3i = [0i32; 8];
        let mut y3i = [0i32; 8];
        let mut z3i = [0i32; 8];
        let mut u0i = [0i32; 8];
        let mut v0i = [0i32; 8];
        let mut u1i = [0i32; 8];
        let mut v1i = [0i32; 8];
        let mut u2i = [0i32; 8];
        let mut v2i = [0i32; 8];
        let mut flip_mask = [0i32; 8];

        for lane in 0..8 {
            let qb = buf.add((q + lane) * XHFP_QUAD_BYTES);
            let p0 = qb;
            let p1 = qb.add(40);
            let p2 = qb.add(80);
            let p3 = qb.add(120);

            x0i[lane] = read_u16(p0, 0) as i32;
            y0i[lane] = read_u16(p0, 2) as i32;
            z0i[lane] = read_u16(p0, 4) as i32;
            u0i[lane] = read_u16(p0, 12) as i32;
            v0i[lane] = read_u16(p0, 14) as i32;

            x1i[lane] = read_u16(p1, 0) as i32;
            y1i[lane] = read_u16(p1, 2) as i32;
            z1i[lane] = read_u16(p1, 4) as i32;
            u1i[lane] = read_u16(p1, 12) as i32;
            v1i[lane] = read_u16(p1, 14) as i32;

            x2i[lane] = read_u16(p2, 0) as i32;
            y2i[lane] = read_u16(p2, 2) as i32;
            z2i[lane] = read_u16(p2, 4) as i32;
            u2i[lane] = read_u16(p2, 12) as i32;
            v2i[lane] = read_u16(p2, 14) as i32;

            x3i[lane] = read_u16(p3, 0) as i32;
            y3i[lane] = read_u16(p3, 2) as i32;
            z3i[lane] = read_u16(p3, 4) as i32;

            let flag = read_u32(p3, 28) & 1;
            flip_mask[lane] = if flag != 0 { i32::MIN } else { 0 };
        }

        let decode_pos = |arr: &[i32; 8]| {
            _mm256_sub_ps(
                _mm256_mul_ps(_mm256_cvtepi32_ps(_mm256_loadu_si256(arr.as_ptr().cast())), pos_scale),
                pos_off,
            )
        };
        let decode_uv = |arr: &[i32; 8]| {
            _mm256_mul_ps(_mm256_cvtepi32_ps(_mm256_loadu_si256(arr.as_ptr().cast())), uv_scale)
        };

        let ax = decode_pos(&x0i);
        let ay = decode_pos(&y0i);
        let az = decode_pos(&z0i);
        let bx = decode_pos(&x1i);
        let by = decode_pos(&y1i);
        let bz = decode_pos(&z1i);
        let cx = decode_pos(&x2i);
        let cy = decode_pos(&y2i);
        let cz = decode_pos(&z2i);
        let dx = decode_pos(&x3i);
        let dy = decode_pos(&y3i);
        let dz = decode_pos(&z3i);

        let u0 = decode_uv(&u0i);
        let v0 = decode_uv(&v0i);
        let u1 = decode_uv(&u1i);
        let v1 = decode_uv(&v1i);
        let u2 = decode_uv(&u2i);
        let v2 = decode_uv(&v2i);

        // Face normal: cross(c - a, d - b); flipped swaps (0,1,2,3)->(3,2,1,0) which negates cross!
        let d1x = _mm256_sub_ps(cx, ax);
        let d1y = _mm256_sub_ps(cy, ay);
        let d1z = _mm256_sub_ps(cz, az);
        let d2x = _mm256_sub_ps(dx, bx);
        let d2y = _mm256_sub_ps(dy, by);
        let d2z = _mm256_sub_ps(dz, bz);

        let sign_xor = _mm256_castsi256_ps(_mm256_loadu_si256(flip_mask.as_ptr().cast()));
        let nx_raw = _mm256_xor_ps(
            _mm256_sub_ps(_mm256_mul_ps(d1y, d2z), _mm256_mul_ps(d1z, d2y)),
            sign_xor,
        );
        let ny_raw = _mm256_xor_ps(
            _mm256_sub_ps(_mm256_mul_ps(d1z, d2x), _mm256_mul_ps(d1x, d2z)),
            sign_xor,
        );
        let nz_raw = _mm256_xor_ps(
            _mm256_sub_ps(_mm256_mul_ps(d1x, d2y), _mm256_mul_ps(d1y, d2x)),
            sign_xor,
        );

        let n_len_sq = _mm256_add_ps(
            _mm256_add_ps(_mm256_mul_ps(nx_raw, nx_raw), _mm256_mul_ps(ny_raw, ny_raw)),
            _mm256_mul_ps(nz_raw, nz_raw),
        );
        let n_len = exact_f64_sqrt8_avx2(n_len_sq);
        let n_nonzero = _mm256_cmp_ps(n_len, zero, _CMP_NEQ_OQ);
        let nx = _mm256_blendv_ps(nx_raw, _mm256_div_ps(nx_raw, n_len), n_nonzero);
        let ny = _mm256_blendv_ps(ny_raw, _mm256_div_ps(ny_raw, n_len), n_nonzero);
        let nz = _mm256_blendv_ps(nz_raw, _mm256_div_ps(nz_raw, n_len), n_nonzero);

        let packed_normals = pack_snorm8_avx2(nx, ny, nz, zero);

        // Tangent using (possibly flipped) normal and unflipped vertices 0, 1, 2
        let e1x = _mm256_sub_ps(bx, ax);
        let e1y = _mm256_sub_ps(by, ay);
        let e1z = _mm256_sub_ps(bz, az);
        let e2x = d1x;
        let e2y = d1y;
        let e2z = d1z;

        let du1 = _mm256_sub_ps(u1, u0);
        let dv1 = _mm256_sub_ps(v1, v0);
        let du2 = _mm256_sub_ps(u2, u0);
        let dv2 = _mm256_sub_ps(v2, v0);

        let denom = _mm256_sub_ps(_mm256_mul_ps(du1, dv2), _mm256_mul_ps(du2, dv1));
        let denom_zero = _mm256_cmp_ps(denom, zero, _CMP_EQ_OQ);
        let fac = _mm256_blendv_ps(_mm256_div_ps(one, denom), one, denom_zero);

        let tx_raw = _mm256_mul_ps(fac, _mm256_sub_ps(_mm256_mul_ps(dv2, e1x), _mm256_mul_ps(dv1, e2x)));
        let ty_raw = _mm256_mul_ps(fac, _mm256_sub_ps(_mm256_mul_ps(dv2, e1y), _mm256_mul_ps(dv1, e2y)));
        let tz_raw = _mm256_mul_ps(fac, _mm256_sub_ps(_mm256_mul_ps(dv2, e1z), _mm256_mul_ps(dv1, e2z)));
        let t_dot = _mm256_add_ps(
            _mm256_add_ps(_mm256_mul_ps(tx_raw, tx_raw), _mm256_mul_ps(ty_raw, ty_raw)),
            _mm256_mul_ps(tz_raw, tz_raw),
        );
        let t_inv = exact_f64_rsqrt8_avx2(t_dot);
        let tx = _mm256_mul_ps(tx_raw, t_inv);
        let ty = _mm256_mul_ps(ty_raw, t_inv);
        let tz = _mm256_mul_ps(tz_raw, t_inv);

        let neg_du2 = _mm256_sub_ps(zero, du2);
        let btx_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1x), _mm256_mul_ps(du1, e2x)));
        let bty_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1y), _mm256_mul_ps(du1, e2y)));
        let btz_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1z), _mm256_mul_ps(du1, e2z)));
        let b_dot = _mm256_add_ps(
            _mm256_add_ps(_mm256_mul_ps(btx_raw, btx_raw), _mm256_mul_ps(bty_raw, bty_raw)),
            _mm256_mul_ps(btz_raw, btz_raw),
        );
        let b_inv = exact_f64_rsqrt8_avx2(b_dot);
        let btx = _mm256_mul_ps(btx_raw, b_inv);
        let bty = _mm256_mul_ps(bty_raw, b_inv);
        let btz = _mm256_mul_ps(btz_raw, b_inv);

        let pbx = _mm256_sub_ps(_mm256_mul_ps(ty, nz), _mm256_mul_ps(tz, ny));
        let pby = _mm256_sub_ps(_mm256_mul_ps(tz, nx), _mm256_mul_ps(tx, nz));
        let pbz = _mm256_sub_ps(_mm256_mul_ps(tx, ny), _mm256_mul_ps(ty, nx));
        let hand_dot = _mm256_add_ps(
            _mm256_add_ps(_mm256_mul_ps(btx, pbx), _mm256_mul_ps(bty, pby)),
            _mm256_mul_ps(btz, pbz),
        );
        let is_neg = _mm256_cmp_ps(hand_dot, zero, _CMP_LT_OQ);
        let sign = _mm256_blendv_ps(one, neg_one, is_neg);
        let packed_tangents = pack_snorm8_avx2(tx, ty, tz, sign);

        // Combine adjacent tangent (+24) and normal (+28) into 1 single u64 store per vertex!
        for lane in 0..8 {
            let tn = (u64::from(packed_tangents[lane])) | (u64::from(packed_normals[lane]) << 32);
            let qb = buf.add((q + lane) * XHFP_QUAD_BYTES);
            ptr::write_unaligned(qb.add(24).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(64).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(104).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(144).cast::<u64>(), tn.to_le());
        }
        q += 8;
    }

    if q < quad_count {
        finalize_xhfp_quads_scalar(buf.add(q * XHFP_QUAD_BYTES), quad_count - q);
    }
}

unsafe fn finalize_xhfp_quads_scalar(buf: *mut u8, quad_count: usize) {
    let decode_pos = |v: u16| (v as f32) * XHFP_POS_SCALE - XHFP_POS_OFFSET;
    let decode_uv = |v: u16| (v as f32) * XHFP_UV_SCALE;

    for q in 0..quad_count {
        unsafe {
            let qb = buf.add(q * XHFP_QUAD_BYTES);
            let p0 = qb;
            let p1 = qb.add(40);
            let p2 = qb.add(80);
            let p3 = qb.add(120);

            let a = [decode_pos(read_u16(p0, 0)), decode_pos(read_u16(p0, 2)), decode_pos(read_u16(p0, 4))];
            let b = [decode_pos(read_u16(p1, 0)), decode_pos(read_u16(p1, 2)), decode_pos(read_u16(p1, 4))];
            let c = [decode_pos(read_u16(p2, 0)), decode_pos(read_u16(p2, 2)), decode_pos(read_u16(p2, 4))];
            let d = [decode_pos(read_u16(p3, 0)), decode_pos(read_u16(p3, 2)), decode_pos(read_u16(p3, 4))];

            let u0 = decode_uv(read_u16(p0, 12));
            let v0 = decode_uv(read_u16(p0, 14));
            let u1 = decode_uv(read_u16(p1, 12));
            let v1 = decode_uv(read_u16(p1, 14));
            let u2 = decode_uv(read_u16(p2, 12));
            let v2 = decode_uv(read_u16(p2, 14));

            let flipped = (read_u32(p3, 28) & 1) != 0;
            let (d1, d2) = if flipped {
                (
                    [b[0] - d[0], b[1] - d[1], b[2] - d[2]],
                    [a[0] - c[0], a[1] - c[1], a[2] - c[2]],
                )
            } else {
                (
                    [c[0] - a[0], c[1] - a[1], c[2] - a[2]],
                    [d[0] - b[0], d[1] - b[1], d[2] - b[2]],
                )
            };

            let mut normal = [
                d1[1] * d2[2] - d1[2] * d2[1],
                d1[2] * d2[0] - d1[0] * d2[2],
                d1[0] * d2[1] - d1[1] * d2[0],
            ];
            let len = f64::from(normal[0] * normal[0] + normal[1] * normal[1] + normal[2] * normal[2]).sqrt() as f32;
            if len != 0.0 {
                normal[0] /= len;
                normal[1] /= len;
                normal[2] /= len;
            }
            let packed_normal = snorm_pack(normal, 0.0);

            let e1 = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
            let e2 = [c[0] - a[0], c[1] - a[1], c[2] - a[2]];
            let du1 = u1 - u0;
            let dv1 = v1 - v0;
            let du2 = u2 - u0;
            let dv2 = v2 - v0;
            let denom = du1 * dv2 - du2 * dv1;
            let fac = if denom == 0.0 { 1.0 } else { 1.0 / denom };

            let mut t = [
                fac * (dv2 * e1[0] - dv1 * e2[0]),
                fac * (dv2 * e1[1] - dv1 * e2[1]),
                fac * (dv2 * e1[2] - dv1 * e2[2]),
            ];
            let tinv = rsqrt_exact(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
            t[0] *= tinv;
            t[1] *= tinv;
            t[2] *= tinv;

            let mut bt = [
                fac * (-du2 * e1[0] + du1 * e2[0]),
                fac * (-du2 * e1[1] + du1 * e2[1]),
                fac * (-du2 * e1[2] + du1 * e2[2]),
            ];
            let binv = rsqrt_exact(bt[0] * bt[0] + bt[1] * bt[1] + bt[2] * bt[2]);
            bt[0] *= binv;
            bt[1] *= binv;
            bt[2] *= binv;

            let pb = [
                t[1] * normal[2] - t[2] * normal[1],
                t[2] * normal[0] - t[0] * normal[2],
                t[0] * normal[1] - t[1] * normal[0],
            ];
            let dot = bt[0] * pb[0] + bt[1] * pb[1] + bt[2] * pb[2];
            let sign = if dot < 0.0 { -1.0 } else { 1.0 };
            let packed_tangent = snorm_pack(t, sign);

            let tn = (u64::from(packed_tangent)) | (u64::from(packed_normal) << 32);
            ptr::write_unaligned(qb.add(24).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(64).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(104).cast::<u64>(), tn.to_le());
            ptr::write_unaligned(qb.add(144).cast::<u64>(), tn.to_le());
        }
    }
}

#[inline(always)]
unsafe fn read_u16(ptr: *const u8, offset: usize) -> u16 {
    u16::from_le(unsafe { ptr::read_unaligned(ptr.add(offset).cast::<u16>()) })
}

#[inline(always)]
unsafe fn read_u32(ptr: *const u8, offset: usize) -> u32 {
    u32::from_le(unsafe { ptr::read_unaligned(ptr.add(offset).cast::<u32>()) })
}

#[inline(always)]
unsafe fn read_f32(ptr: *const u8, offset: usize) -> f32 {
    f32::from_bits(unsafe { read_u32(ptr, offset) })
}

// ============================= A1: ZERO-COPY FUSED QUAD SORT + DIRECT INDEX EMISSION =============================

#[inline(always)]
fn float_to_desc_key(v: f32) -> u32 {
    let bits = if v.is_nan() {
        f32::NAN.to_bits()
    } else {
        v.to_bits()
    };
    if bits >> 31 == 0 {
        bits ^ 0x7fff_ffff
    } else {
        bits
    }
}

/// Fuses vertex quad center extraction -> AVX2 dist² -> radix sort -> direct u16/u32 index emission.
pub unsafe fn sort_quads_direct(
    vert_ptr: *const u8,
    vertex_stride: usize,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_centers: *mut f32,
    out_index: *mut u8,
    index_u32: bool,
) -> i32 {
    if vert_ptr.is_null()
        || out_index.is_null()
        || vertex_stride < 12
        || (sort_mode != SORT_MODE_DISTANCE_SQ && sort_mode != SORT_MODE_ORTHO_Z)
    {
        return INVALID_BUFFER;
    }
    let max_quads = if index_u32 { MAX_DIRECT_QUADS_U32 } else { MAX_DIRECT_QUADS_U16 };
    if quad_count == 0 || quad_count > max_quads {
        return INVALID_BUFFER;
    }
    if quad_count == 1 {
        if !out_centers.is_null() {
            let v2 = unsafe { vert_ptr.add(vertex_stride * 2) };
            unsafe {
                ptr::write_unaligned(out_centers, (read_f32(vert_ptr, 0) + read_f32(v2, 0)) * 0.5);
                ptr::write_unaligned(out_centers.add(1), (read_f32(vert_ptr, 4) + read_f32(v2, 4)) * 0.5);
                ptr::write_unaligned(out_centers.add(2), (read_f32(vert_ptr, 8) + read_f32(v2, 8)) * 0.5);
            }
        }
        unsafe { emit_sorted_indices(&[0], out_index, index_u32) };
        return OK;
    }

    DIRECT_SORT_SCRATCH.with(|cell| {
        let mut scratch = cell.borrow_mut();
        scratch.ensure(quad_count);
        let keys = &mut scratch.keys[..quad_count];
        let mut heads = [[0usize; 256]; 4];
        let already_sorted = unsafe {
            fill_keys_from_vertices(
                vert_ptr,
                vertex_stride,
                quad_count,
                cam_x,
                cam_y,
                cam_z,
                sort_mode,
                out_centers,
                keys,
                &mut heads,
            )
        };
        if already_sorted {
            unsafe { emit_sequential_indices(quad_count, out_index, index_u32) };
            return OK;
        }
        let SortScratch { keys, a, b } = &mut *scratch;
        let sorted = radix_sort_implicit(&keys[..quad_count], &mut a[..quad_count], &mut b[..quad_count], &mut heads);
        unsafe { emit_sorted_indices(sorted, out_index, index_u32) };
        OK
    })
}

/// Fuses off-heap precomputed centers -> AVX2 dist² -> radix sort -> direct u16/u32 index emission.
pub unsafe fn sort_quad_centers_direct(
    centers_ptr: *const f32,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_index: *mut u8,
    index_u32: bool,
) -> i32 {
    if centers_ptr.is_null()
        || out_index.is_null()
        || (sort_mode != SORT_MODE_DISTANCE_SQ && sort_mode != SORT_MODE_ORTHO_Z)
    {
        return INVALID_BUFFER;
    }
    let max_quads = if index_u32 { MAX_DIRECT_QUADS_U32 } else { MAX_DIRECT_QUADS_U16 };
    if quad_count == 0 || quad_count > max_quads {
        return INVALID_BUFFER;
    }
    if quad_count == 1 {
        unsafe { emit_sorted_indices(&[0], out_index, index_u32) };
        return OK;
    }

    DIRECT_SORT_SCRATCH.with(|cell| {
        let mut scratch = cell.borrow_mut();
        scratch.ensure(quad_count);
        let keys = &mut scratch.keys[..quad_count];
        let mut heads = [[0usize; 256]; 4];
        let already_sorted = unsafe {
            fill_keys_from_centers(
                centers_ptr,
                quad_count,
                cam_x,
                cam_y,
                cam_z,
                sort_mode,
                keys,
                &mut heads,
            )
        };
        if already_sorted {
            unsafe { emit_sequential_indices(quad_count, out_index, index_u32) };
            return OK;
        }
        let SortScratch { keys, a, b } = &mut *scratch;
        let sorted = radix_sort_implicit(&keys[..quad_count], &mut a[..quad_count], &mut b[..quad_count], &mut heads);
        unsafe { emit_sorted_indices(sorted, out_index, index_u32) };
        OK
    })
}

unsafe fn fill_keys_from_vertices(
    vert_ptr: *const u8,
    vertex_stride: usize,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_centers: *mut f32,
    keys: &mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> bool {
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            fill_keys_from_vertices_avx2(
                vert_ptr,
                vertex_stride,
                quad_count,
                cam_x,
                cam_y,
                cam_z,
                sort_mode,
                out_centers,
                keys,
                heads,
            )
        };
    }
    unsafe {
        fill_keys_from_vertices_scalar(
            vert_ptr,
            vertex_stride,
            quad_count,
            cam_x,
            cam_y,
            cam_z,
            sort_mode,
            out_centers,
            keys,
            heads,
        )
    }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
unsafe fn fill_keys_from_vertices_avx2(
    vert_ptr: *const u8,
    vertex_stride: usize,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_centers: *mut f32,
    keys: &mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> bool {
    use std::arch::x86_64::*;

    let half = _mm256_set1_ps(0.5);
    let vcam_x = _mm256_set1_ps(cam_x);
    let vcam_y = _mm256_set1_ps(cam_y);
    let vcam_z = _mm256_set1_ps(cam_z);
    let zero = _mm256_setzero_ps();
    let quad_stride = vertex_stride * 4;
    let v2_off = vertex_stride * 2;

    let mut previous = 0u32;
    let mut already_sorted = true;
    let mut q = 0usize;

    while q + 8 <= quad_count {
        let mut x0 = [0.0f32; 8];
        let mut y0 = [0.0f32; 8];
        let mut z0 = [0.0f32; 8];
        let mut x2 = [0.0f32; 8];
        let mut y2 = [0.0f32; 8];
        let mut z2 = [0.0f32; 8];
        for lane in 0..8 {
            let p0 = vert_ptr.add((q + lane) * quad_stride);
            let p2 = p0.add(v2_off);
            x0[lane] = read_f32(p0, 0);
            y0[lane] = read_f32(p0, 4);
            z0[lane] = read_f32(p0, 8);
            x2[lane] = read_f32(p2, 0);
            y2[lane] = read_f32(p2, 4);
            z2[lane] = read_f32(p2, 8);
        }
        let cx = _mm256_mul_ps(_mm256_add_ps(_mm256_loadu_ps(x0.as_ptr()), _mm256_loadu_ps(x2.as_ptr())), half);
        let cy = _mm256_mul_ps(_mm256_add_ps(_mm256_loadu_ps(y0.as_ptr()), _mm256_loadu_ps(y2.as_ptr())), half);
        let cz = _mm256_mul_ps(_mm256_add_ps(_mm256_loadu_ps(z0.as_ptr()), _mm256_loadu_ps(z2.as_ptr())), half);

        if !out_centers.is_null() {
            let mut cxa = [0.0f32; 8];
            let mut cya = [0.0f32; 8];
            let mut cza = [0.0f32; 8];
            _mm256_storeu_ps(cxa.as_mut_ptr(), cx);
            _mm256_storeu_ps(cya.as_mut_ptr(), cy);
            _mm256_storeu_ps(cza.as_mut_ptr(), cz);
            for lane in 0..8 {
                let cptr = out_centers.add((q + lane) * 3);
                ptr::write_unaligned(cptr, cxa[lane]);
                ptr::write_unaligned(cptr.add(1), cya[lane]);
                ptr::write_unaligned(cptr.add(2), cza[lane]);
            }
        }

        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let dx = _mm256_sub_ps(cx, vcam_x);
            let dy = _mm256_sub_ps(cy, vcam_y);
            let dz = _mm256_sub_ps(cz, vcam_z);
            _mm256_add_ps(
                _mm256_add_ps(_mm256_mul_ps(dx, dx), _mm256_mul_ps(dy, dy)),
                _mm256_mul_ps(dz, dz),
            )
        } else {
            _mm256_sub_ps(zero, cz)
        };

        let mut d_arr = [0.0f32; 8];
        _mm256_storeu_ps(d_arr.as_mut_ptr(), dist);
        for lane in 0..8 {
            let key = float_to_desc_key(d_arr[lane]);
            keys[q + lane] = key;
            already_sorted &= previous <= key;
            previous = key;
            heads[0][(key & 0xFF) as usize] += 1;
            heads[1][((key >> 8) & 0xFF) as usize] += 1;
            heads[2][((key >> 16) & 0xFF) as usize] += 1;
            heads[3][(key >> 24) as usize] += 1;
        }
        q += 8;
    }

    while q < quad_count {
        let p0 = vert_ptr.add(q * quad_stride);
        let p2 = p0.add(v2_off);
        let cx = (read_f32(p0, 0) + read_f32(p2, 0)) * 0.5;
        let cy = (read_f32(p0, 4) + read_f32(p2, 4)) * 0.5;
        let cz = (read_f32(p0, 8) + read_f32(p2, 8)) * 0.5;
        if !out_centers.is_null() {
            let cptr = out_centers.add(q * 3);
            ptr::write_unaligned(cptr, cx);
            ptr::write_unaligned(cptr.add(1), cy);
            ptr::write_unaligned(cptr.add(2), cz);
        }
        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let (dx, dy, dz) = (cx - cam_x, cy - cam_y, cz - cam_z);
            dx * dx + dy * dy + dz * dz
        } else {
            -cz
        };
        let key = float_to_desc_key(dist);
        keys[q] = key;
        already_sorted &= previous <= key;
        previous = key;
        heads[0][(key & 0xFF) as usize] += 1;
        heads[1][((key >> 8) & 0xFF) as usize] += 1;
        heads[2][((key >> 16) & 0xFF) as usize] += 1;
        heads[3][(key >> 24) as usize] += 1;
        q += 1;
    }
    already_sorted
}

unsafe fn fill_keys_from_vertices_scalar(
    vert_ptr: *const u8,
    vertex_stride: usize,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    out_centers: *mut f32,
    keys: &mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> bool {
    let quad_stride = vertex_stride * 4;
    let v2_off = vertex_stride * 2;
    let mut previous = 0u32;
    let mut already_sorted = true;
    for q in 0..quad_count {
        let p0 = unsafe { vert_ptr.add(q * quad_stride) };
        let p2 = unsafe { p0.add(v2_off) };
        let cx = unsafe { (read_f32(p0, 0) + read_f32(p2, 0)) * 0.5 };
        let cy = unsafe { (read_f32(p0, 4) + read_f32(p2, 4)) * 0.5 };
        let cz = unsafe { (read_f32(p0, 8) + read_f32(p2, 8)) * 0.5 };
        if !out_centers.is_null() {
            unsafe {
                let cptr = out_centers.add(q * 3);
                ptr::write_unaligned(cptr, cx);
                ptr::write_unaligned(cptr.add(1), cy);
                ptr::write_unaligned(cptr.add(2), cz);
            }
        }
        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let (dx, dy, dz) = (cx - cam_x, cy - cam_y, cz - cam_z);
            dx * dx + dy * dy + dz * dz
        } else {
            -cz
        };
        let key = float_to_desc_key(dist);
        keys[q] = key;
        already_sorted &= previous <= key;
        previous = key;
        heads[0][(key & 0xFF) as usize] += 1;
        heads[1][((key >> 8) & 0xFF) as usize] += 1;
        heads[2][((key >> 16) & 0xFF) as usize] += 1;
        heads[3][(key >> 24) as usize] += 1;
    }
    already_sorted
}

unsafe fn fill_keys_from_centers(
    centers_ptr: *const f32,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    keys: &mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> bool {
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            fill_keys_from_centers_avx2(centers_ptr, quad_count, cam_x, cam_y, cam_z, sort_mode, keys, heads)
        };
    }
    let mut previous = 0u32;
    let mut already_sorted = true;
    for q in 0..quad_count {
        let base = unsafe { centers_ptr.add(q * 3) };
        let cx = unsafe { ptr::read_unaligned(base) };
        let cy = unsafe { ptr::read_unaligned(base.add(1)) };
        let cz = unsafe { ptr::read_unaligned(base.add(2)) };
        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let (dx, dy, dz) = (cx - cam_x, cy - cam_y, cz - cam_z);
            dx * dx + dy * dy + dz * dz
        } else {
            -cz
        };
        let key = float_to_desc_key(dist);
        keys[q] = key;
        already_sorted &= previous <= key;
        previous = key;
        heads[0][(key & 0xFF) as usize] += 1;
        heads[1][((key >> 8) & 0xFF) as usize] += 1;
        heads[2][((key >> 16) & 0xFF) as usize] += 1;
        heads[3][(key >> 24) as usize] += 1;
    }
    already_sorted
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
unsafe fn fill_keys_from_centers_avx2(
    centers_ptr: *const f32,
    quad_count: usize,
    cam_x: f32,
    cam_y: f32,
    cam_z: f32,
    sort_mode: i32,
    keys: &mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> bool {
    use std::arch::x86_64::*;

    let vcam_x = _mm256_set1_ps(cam_x);
    let vcam_y = _mm256_set1_ps(cam_y);
    let vcam_z = _mm256_set1_ps(cam_z);
    let zero = _mm256_setzero_ps();

    let mut previous = 0u32;
    let mut already_sorted = true;
    let mut q = 0usize;

    while q + 8 <= quad_count {
        let mut cxa = [0.0f32; 8];
        let mut cya = [0.0f32; 8];
        let mut cza = [0.0f32; 8];
        for lane in 0..8 {
            let p = centers_ptr.add((q + lane) * 3);
            cxa[lane] = ptr::read_unaligned(p);
            cya[lane] = ptr::read_unaligned(p.add(1));
            cza[lane] = ptr::read_unaligned(p.add(2));
        }
        let cx = _mm256_loadu_ps(cxa.as_ptr());
        let cy = _mm256_loadu_ps(cya.as_ptr());
        let cz = _mm256_loadu_ps(cza.as_ptr());
        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let dx = _mm256_sub_ps(cx, vcam_x);
            let dy = _mm256_sub_ps(cy, vcam_y);
            let dz = _mm256_sub_ps(cz, vcam_z);
            _mm256_add_ps(
                _mm256_add_ps(_mm256_mul_ps(dx, dx), _mm256_mul_ps(dy, dy)),
                _mm256_mul_ps(dz, dz),
            )
        } else {
            _mm256_sub_ps(zero, cz)
        };
        let mut d_arr = [0.0f32; 8];
        _mm256_storeu_ps(d_arr.as_mut_ptr(), dist);
        for lane in 0..8 {
            let key = float_to_desc_key(d_arr[lane]);
            keys[q + lane] = key;
            already_sorted &= previous <= key;
            previous = key;
            heads[0][(key & 0xFF) as usize] += 1;
            heads[1][((key >> 8) & 0xFF) as usize] += 1;
            heads[2][((key >> 16) & 0xFF) as usize] += 1;
            heads[3][(key >> 24) as usize] += 1;
        }
        q += 8;
    }

    while q < quad_count {
        let p = centers_ptr.add(q * 3);
        let cx = ptr::read_unaligned(p);
        let cy = ptr::read_unaligned(p.add(1));
        let cz = ptr::read_unaligned(p.add(2));
        let dist = if sort_mode == SORT_MODE_DISTANCE_SQ {
            let (dx, dy, dz) = (cx - cam_x, cy - cam_y, cz - cam_z);
            dx * dx + dy * dy + dz * dz
        } else {
            -cz
        };
        let key = float_to_desc_key(dist);
        keys[q] = key;
        already_sorted &= previous <= key;
        previous = key;
        heads[0][(key & 0xFF) as usize] += 1;
        heads[1][((key >> 8) & 0xFF) as usize] += 1;
        heads[2][((key >> 16) & 0xFF) as usize] += 1;
        heads[3][(key >> 24) as usize] += 1;
        q += 1;
    }
    already_sorted
}

fn radix_sort_implicit<'a>(
    keys: &[u32],
    buf_a: &'a mut [u32],
    buf_b: &'a mut [u32],
    heads: &mut [[usize; 256]; 4],
) -> &'a [u32] {
    let n = keys.len();
    let mut initialized = false;
    let mut in_a = true;

    for (pass, bucket) in heads.iter_mut().enumerate() {
        if bucket.contains(&n) {
            continue;
        }
        let mut offset = 0usize;
        for count in bucket.iter_mut() {
            let size = *count;
            *count = offset;
            offset += size;
        }
        let shift = pass * 8;
        if !initialized {
            for (idx, &k) in keys.iter().enumerate() {
                let b = ((k >> shift) & 0xFF) as usize;
                let dst = bucket[b];
                buf_a[dst] = idx as u32;
                bucket[b] = dst + 1;
            }
            initialized = true;
            in_a = true;
        } else if in_a {
            for &idx in buf_a.iter() {
                let b = ((keys[idx as usize] >> shift) & 0xFF) as usize;
                let dst = bucket[b];
                buf_b[dst] = idx;
                bucket[b] = dst + 1;
            }
            in_a = false;
        } else {
            for &idx in buf_b.iter() {
                let b = ((keys[idx as usize] >> shift) & 0xFF) as usize;
                let dst = bucket[b];
                buf_a[dst] = idx;
                bucket[b] = dst + 1;
            }
            in_a = true;
        }
    }

    if !initialized {
        for (i, slot) in buf_a.iter_mut().enumerate() {
            *slot = i as u32;
        }
        return buf_a;
    }
    if in_a { buf_a } else { buf_b }
}

#[inline]
unsafe fn emit_sorted_indices(sorted: &[u32], out_index: *mut u8, index_u32: bool) {
    if index_u32 {
        let mut dst = out_index.cast::<u32>();
        for &q in sorted {
            let base = q * 4;
            let tri: [u32; 6] = [
                base.to_le(),
                (base + 1).to_le(),
                (base + 2).to_le(),
                (base + 2).to_le(),
                (base + 3).to_le(),
                base.to_le(),
            ];
            unsafe {
                ptr::copy_nonoverlapping(tri.as_ptr(), dst, 6);
                dst = dst.add(6);
            }
        }
    } else {
        let mut dst = out_index.cast::<u16>();
        for &q in sorted {
            let base = (q * 4) as u16;
            let tri: [u16; 6] = [
                base.to_le(),
                (base + 1).to_le(),
                (base + 2).to_le(),
                (base + 2).to_le(),
                (base + 3).to_le(),
                base.to_le(),
            ];
            unsafe {
                ptr::copy_nonoverlapping(tri.as_ptr(), dst, 6);
                dst = dst.add(6);
            }
        }
    }
}

#[inline]
unsafe fn emit_sequential_indices(quad_count: usize, out_index: *mut u8, index_u32: bool) {
    if index_u32 {
        let mut dst = out_index.cast::<u32>();
        for q in 0..quad_count as u32 {
            let base = q * 4;
            let tri: [u32; 6] = [
                base.to_le(),
                (base + 1).to_le(),
                (base + 2).to_le(),
                (base + 2).to_le(),
                (base + 3).to_le(),
                base.to_le(),
            ];
            unsafe {
                ptr::copy_nonoverlapping(tri.as_ptr(), dst, 6);
                dst = dst.add(6);
            }
        }
    } else {
        let mut dst = out_index.cast::<u16>();
        for q in 0..quad_count as u16 {
            let base = q * 4;
            let tri: [u16; 6] = [
                base.to_le(),
                (base + 1).to_le(),
                (base + 2).to_le(),
                (base + 2).to_le(),
                (base + 3).to_le(),
                base.to_le(),
            ];
            unsafe {
                ptr::copy_nonoverlapping(tri.as_ptr(), dst, 6);
                dst = dst.add(6);
            }
        }
    }
}

// ============================= EXISTING SECTION UNPACK & LEGACY SORT =============================

pub fn unpack_runs(words: &[u64], result: &mut [u32], bits: usize) -> i32 {
    let entries = 64 / bits;
    let mask = (1_u64 << bits) - 1;
    let used = u64::MAX >> (64 - bits * entries);
    let repeat = used / mask;
    let mut count = 0;
    let mut end = 0;
    for &word in words {
        let entries = entries.min(SECTION_SIZE - end);
        let first = word & mask;
        if word & used == first * repeat {
            end += entries;
            if !append_run(result, &mut count, first as u32, end) {
                return SKIP;
            }
        } else {
            let mut remaining = word;
            for _ in 0..entries {
                end += 1;
                if !append_run(result, &mut count, (remaining & mask) as u32, end) {
                    return SKIP;
                }
                remaining >>= bits;
            }
        }
    }
    result[0] = count as u32;
    OK
}

#[inline]
fn append_run(result: &mut [u32], count: &mut usize, palette_id: u32, end: usize) -> bool {
    if *count == 0 || result[*count] & 255 != palette_id {
        if *count == MAX_SECTION_RUNS {
            return false;
        }
        *count += 1;
    }
    result[*count] = ((end as u32) << 8) | palette_id;
    true
}

pub fn unpack_dense(words: &[u64], result: &mut [u8], bits: usize) {
    match bits {
        4 => unpack_entries::<4>(words, result),
        5 => unpack_entries::<5>(words, result),
        6 => unpack_entries::<6>(words, result),
        7 => unpack_entries::<7>(words, result),
        8 => unpack_entries::<8>(words, result),
        _ => unreachable!(),
    }
}

fn unpack_entries<const BITS: usize>(words: &[u64], result: &mut [u8]) {
    const WORD_BITS: usize = u64::BITS as usize;
    let per_word = WORD_BITS / BITS;
    let mask = (1_u64 << BITS) - 1;
    for (&word, entries) in words.iter().zip(result.chunks_mut(per_word)) {
        let mut value = word;
        for id in entries {
            *id = (value & mask) as u8;
            value >>= BITS;
        }
    }
}

pub fn sort(
    distances: &[u32],
    indices: &mut [u32],
    scratch: &mut [u32],
    keys: &mut [u32],
    primitive: bool,
) -> i32 {
    let mut heads = [[0_usize; 256]; 4];
    for (key, &bits) in keys.iter_mut().zip(distances) {
        let bits = if f32::from_bits(bits).is_nan() {
            if primitive {
                return SKIP;
            }
            f32::NAN.to_bits()
        } else if primitive && bits == 0x8000_0000 {
            0
        } else {
            bits
        };
        *key = if bits >> 31 == 0 {
            bits ^ 0x7fff_ffff
        } else {
            bits
        };
    }

    let mut previous = 0;
    let mut already_sorted = true;
    for &index in indices.iter() {
        let Some(&key) = keys.get(index as usize) else {
            return SKIP;
        };
        already_sorted &= previous <= key;
        previous = key;
        for (bucket, byte) in heads.iter_mut().zip(key.to_le_bytes()) {
            bucket[usize::from(byte)] += 1;
        }
    }
    if already_sorted {
        return OK;
    }

    let mut source = indices;
    let mut destination = scratch;
    let mut odd = false;
    for (pass, bucket) in heads.iter_mut().enumerate() {
        if bucket.contains(&source.len()) {
            continue;
        }
        let mut offset = 0;
        for count in bucket.iter_mut() {
            let size = *count;
            *count = offset;
            offset += size;
        }
        for &index in source.iter() {
            let key = (keys[index as usize] >> (8 * pass)) as u8;
            let head = &mut bucket[usize::from(key)];
            destination[*head] = index;
            *head += 1;
        }
        std::mem::swap(&mut source, &mut destination);
        odd = !odd;
    }
    if odd {
        destination.copy_from_slice(source);
    }
    OK
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn avx2_xhfp_matches_scalar_flipped_and_normal() {
        let quads = 19usize;
        let mut buf_scalar = vec![0u8; quads * XHFP_QUAD_BYTES];
        let mut s = 0x1234_5678_9ABC_DEF0u64;
        let mut next_u16 = || {
            s = s.wrapping_mul(6364136223846793005).wrapping_add(1);
            (s >> 40) as u16
        };
        for q in 0..quads {
            let qb = q * XHFP_QUAD_BYTES;
            for v in 0..4 {
                let vb = qb + v * XHFP_VERTEX_STRIDE;
                buf_scalar[vb..vb + 2].copy_from_slice(&next_u16().to_le_bytes());
                buf_scalar[vb + 2..vb + 4].copy_from_slice(&next_u16().to_le_bytes());
                buf_scalar[vb + 4..vb + 6].copy_from_slice(&next_u16().to_le_bytes());
                buf_scalar[vb + 12..vb + 14].copy_from_slice(&next_u16().to_le_bytes());
                buf_scalar[vb + 14..vb + 16].copy_from_slice(&next_u16().to_le_bytes());
                // Sentinel midTexCoord at +20..24 must remain untouched!
                buf_scalar[vb + 20..vb + 24].copy_from_slice(&0xDEAD_BEEFu32.to_le_bytes());
            }
            let flip: u32 = if q % 3 == 0 { 1 } else { 0 };
            buf_scalar[qb + 148..qb + 152].copy_from_slice(&flip.to_le_bytes());
        }
        let mut buf_avx2 = buf_scalar.clone();
        unsafe {
            finalize_xhfp_quads_scalar(buf_scalar.as_mut_ptr(), quads);
            #[cfg(target_arch = "x86_64")]
            if has_avx2_fma() {
                finalize_xhfp_quads_avx2(buf_avx2.as_mut_ptr(), quads);
                assert_eq!(buf_scalar, buf_avx2, "XHFP AVX2 vs scalar mismatch");
            }
        }
        for q in 0..quads {
            for v in 0..4 {
                let off = q * XHFP_QUAD_BYTES + v * XHFP_VERTEX_STRIDE + 20;
                assert_eq!(
                    u32::from_le_bytes(buf_scalar[off..off + 4].try_into().unwrap()),
                    0xDEAD_BEEF
                );
            }
        }
    }

    #[test]
    fn direct_quad_sort_matches_reference() {
        let quads = 257usize;
        let stride = 32usize;
        let mut verts = vec![0u8; quads * 4 * stride];
        let mut centers_ref = vec![[0.0f32; 3]; quads];
        for q in 0..quads {
            let x0 = ((q * 17) % 53) as f32 - 20.0;
            let y0 = ((q * 31) % 41) as f32 - 15.0;
            let z0 = ((q * 13) % 67) as f32 - 30.0;
            let x2 = x0 + 1.0;
            let y2 = y0 + 2.0;
            let z2 = z0 - 1.5;
            centers_ref[q] = [(x0 + x2) * 0.5, (y0 + y2) * 0.5, (z0 + z2) * 0.5];
            let p0 = q * 4 * stride;
            let p2 = (q * 4 + 2) * stride;
            verts[p0..p0 + 4].copy_from_slice(&x0.to_le_bytes());
            verts[p0 + 4..p0 + 8].copy_from_slice(&y0.to_le_bytes());
            verts[p0 + 8..p0 + 12].copy_from_slice(&z0.to_le_bytes());
            verts[p2..p2 + 4].copy_from_slice(&x2.to_le_bytes());
            verts[p2 + 4..p2 + 8].copy_from_slice(&y2.to_le_bytes());
            verts[p2 + 8..p2 + 12].copy_from_slice(&z2.to_le_bytes());
        }
        let (cx, cy, cz) = (3.5f32, -2.0f32, 4.25f32);
        let mut expected: Vec<usize> = (0..quads).collect();
        expected.sort_by(|&a, &b| {
            let da = (centers_ref[a][0] - cx).powi(2) + (centers_ref[a][1] - cy).powi(2) + (centers_ref[a][2] - cz).powi(2);
            let db = (centers_ref[b][0] - cx).powi(2) + (centers_ref[b][1] - cy).powi(2) + (centers_ref[b][2] - cz).powi(2);
            db.total_cmp(&da)
        });
        let mut out_centers = vec![0.0f32; quads * 3];
        let mut out_idx = vec![0u8; quads * 6 * 2];
        let status = unsafe {
            sort_quads_direct(
                verts.as_ptr(),
                stride,
                quads,
                cx,
                cy,
                cz,
                SORT_MODE_DISTANCE_SQ,
                out_centers.as_mut_ptr(),
                out_idx.as_mut_ptr(),
                false,
            )
        };
        assert_eq!(status, OK);
        for (rank, &eq) in expected.iter().enumerate() {
            let base = (eq * 4) as u16;
            let want = [base, base + 1, base + 2, base + 2, base + 3, base];
            for k in 0..6 {
                let off = (rank * 6 + k) * 2;
                let got = u16::from_le_bytes(out_idx[off..off + 2].try_into().unwrap());
                assert_eq!(got, want[k], "rank {rank} k {k}");
            }
        }
        // Verify sort_quad_centers_direct produces identical indices
        let mut out_idx2 = vec![0u8; quads * 6 * 2];
        let status2 = unsafe {
            sort_quad_centers_direct(
                out_centers.as_ptr(),
                quads,
                cx,
                cy,
                cz,
                SORT_MODE_DISTANCE_SQ,
                out_idx2.as_mut_ptr(),
                false,
            )
        };
        assert_eq!(status2, OK);
        assert_eq!(out_idx, out_idx2);
    }
}
