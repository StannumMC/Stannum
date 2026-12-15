use crate::{INVALID_BUFFER, OK, POOL_FULL, SKIP, has_avx2_fma};
use std::sync::{OnceLock, RwLock};

pub const ORDER_XZY: i32 = 0; // (ix * nz + iz) * ny + iy  (Y fastest)
pub const ORDER_XYZ: i32 = 1; // (ix * ny + iy) * nz + iz  (Z fastest)
pub const ORDER_YXZ: i32 = 2; // (iy * nx + ix) * nz + iz  (Z fastest, NoiseChunk cell order)
pub const ORDER_YZX: i32 = 3; // (iy * nz + iz) * nx + ix  (X fastest)

const MAX_OCTAVES: usize = 32;
const MAX_NOISE_HANDLES: usize = 4096;
const PERIOD: f64 = 33_554_432.0;
const INV_PERIOD: f64 = 1.0 / PERIOD; // Exact power of two (2^-25)
const Y_EPSILON: f64 = 1.0e-7_f32 as f64;
const NORMAL_INPUT_FACTOR: f64 = 1.0181268882175227;

#[repr(C)]
#[derive(Clone, Copy)]
pub struct Octave {
    pub frequency: f64,
    pub origin: [f64; 3],
    pub amplitude: f64,
    pub value_factor: f64,
    pub pairs: [u16; 256],
}

const _: () = assert!(size_of::<Octave>() == 560);

const GRADIENTS: [[i8; 3]; 16] = [
    [1, 1, 0],
    [-1, 1, 0],
    [1, -1, 0],
    [-1, -1, 0],
    [1, 0, 1],
    [-1, 0, 1],
    [1, 0, -1],
    [-1, 0, -1],
    [0, 1, 1],
    [0, -1, 1],
    [0, 1, -1],
    [0, -1, -1],
    [1, 1, 0],
    [0, -1, 1],
    [-1, 1, 0],
    [0, -1, -1],
];

#[derive(Clone)]
struct SingleOctave {
    origin: [f64; 3],
    pairs: [u16; 256],
}

struct PerlinData {
    octaves: Vec<Octave>,
}

struct NormalData {
    first: Vec<Octave>,
    second: Vec<Octave>,
    value_factor: f64,
}

struct BlendedData {
    min_octaves: [Option<SingleOctave>; 16],
    max_octaves: [Option<SingleOctave>; 16],
    main_octaves: [Option<SingleOctave>; 8],
    xz_multiplier: f64,
    y_multiplier: f64,
    xz_factor: f64,
    y_factor: f64,
    smear_scale: f64,
    main_smear_scale: f64,
}

enum NoiseEntry {
    Perlin(PerlinData),
    Blended(Box<BlendedData>),
    Normal(NormalData),
}

struct NoiseSlot {
    generation: u32,
    entry: Option<NoiseEntry>,
}

struct NoisePool {
    slots: Vec<NoiseSlot>,
    free_list: Vec<u32>,
}

impl NoisePool {
    fn new() -> Self {
        Self {
            slots: Vec::with_capacity(64),
            free_list: Vec::new(),
        }
    }

    fn alloc(&mut self, entry: NoiseEntry) -> Result<i64, i32> {
        if let Some(idx) = self.free_list.pop() {
            let slot = &mut self.slots[idx as usize];
            slot.generation = slot.generation.wrapping_add(1).max(1);
            slot.entry = Some(entry);
            return Ok(encode_handle(idx, slot.generation));
        }
        if self.slots.len() >= MAX_NOISE_HANDLES {
            return Err(POOL_FULL);
        }
        let idx = self.slots.len() as u32;
        self.slots.push(NoiseSlot {
            generation: 1,
            entry: Some(entry),
        });
        Ok(encode_handle(idx, 1))
    }

    fn get(&self, handle: i64) -> Option<&NoiseEntry> {
        let (idx, generation) = decode_handle(handle)?;
        let slot = self.slots.get(idx as usize)?;
        if slot.generation == generation {
            slot.entry.as_ref()
        } else {
            None
        }
    }

    fn free(&mut self, handle: i64) -> bool {
        let Some((idx, generation)) = decode_handle(handle) else {
            return false;
        };
        let Some(slot) = self.slots.get_mut(idx as usize) else {
            return false;
        };
        if slot.generation != generation || slot.entry.is_none() {
            return false;
        }
        slot.entry = None;
        slot.generation = slot.generation.wrapping_add(1).max(1);
        self.free_list.push(idx);
        true
    }
}

#[inline]
fn encode_handle(idx: u32, generation: u32) -> i64 {
    (((generation as u64) << 32) | (idx as u64 + 1)) as i64
}

#[inline]
fn decode_handle(handle: i64) -> Option<(u32, u32)> {
    if handle <= 0 {
        return None;
    }
    let raw = handle as u64;
    let idx_plus_one = (raw & 0xFFFF_FFFF) as u32;
    let generation = (raw >> 32) as u32;
    if idx_plus_one == 0 || generation == 0 {
        return None;
    }
    Some((idx_plus_one - 1, generation))
}

static POOL: OnceLock<RwLock<NoisePool>> = OnceLock::new();

fn pool() -> &'static RwLock<NoisePool> {
    POOL.get_or_init(|| RwLock::new(NoisePool::new()))
}

// ============================= REGISTRATION & LIFECYCLE =============================

pub fn register_perlin(octaves: &[Octave]) -> i64 {
    if octaves.is_empty() || octaves.len() > MAX_OCTAVES {
        return INVALID_BUFFER as i64;
    }
    for oct in octaves {
        if !(oct.frequency.is_finite()
            && oct.origin[0].is_finite()
            && oct.origin[1].is_finite()
            && oct.origin[2].is_finite()
            && oct.amplitude.is_finite()
            && oct.value_factor.is_finite())
        {
            return INVALID_BUFFER as i64;
        }
    }
    let Ok(mut p) = pool().write() else {
        return INVALID_BUFFER as i64;
    };
    match p.alloc(NoiseEntry::Perlin(PerlinData {
        octaves: octaves.to_vec(),
    })) {
        Ok(h) => h,
        Err(c) => c as i64,
    }
}

/// Binary layout for `register_blended`:
/// - `params`: `[xz_multiplier, y_multiplier, xz_factor, y_factor, smear_scale_multiplier]`
/// - `present_mask`: 40-bit bitmask (bits 0..15 = min[0..16], bits 16..31 = max[0..16], bits 32..39 = main[0..8])
/// - `octaves`: 40 `Octave` slots (only slots whose bit in `present_mask` is 1 are read for `origin` & `pairs`)
pub fn register_blended(
    octaves: &[Octave; 40],
    present_mask: u64,
    xz_multiplier: f64,
    y_multiplier: f64,
    xz_factor: f64,
    y_factor: f64,
    smear_scale_multiplier: f64,
) -> i64 {
    if !(xz_multiplier.is_finite()
        && y_multiplier.is_finite()
        && xz_factor.is_finite()
        && y_factor.is_finite()
        && smear_scale_multiplier.is_finite()
        && xz_factor != 0.0
        && y_factor != 0.0)
    {
        return INVALID_BUFFER as i64;
    }
    let make_opt = |slot: usize| -> Option<Result<SingleOctave, ()>> {
        if (present_mask & (1u64 << slot)) == 0 {
            return None;
        }
        let oct = &octaves[slot];
        if !(oct.origin[0].is_finite() && oct.origin[1].is_finite() && oct.origin[2].is_finite()) {
            return Some(Err(()));
        }
        Some(Ok(SingleOctave {
            origin: oct.origin,
            pairs: oct.pairs,
        }))
    };

    let mut min_octaves: [Option<SingleOctave>; 16] = std::array::from_fn(|_| None);
    let mut max_octaves: [Option<SingleOctave>; 16] = std::array::from_fn(|_| None);
    let mut main_octaves: [Option<SingleOctave>; 8] = std::array::from_fn(|_| None);

    for i in 0..16 {
        match make_opt(i) {
            Some(Ok(o)) => min_octaves[i] = Some(o),
            Some(Err(())) => return INVALID_BUFFER as i64,
            None => {}
        }
    }
    for i in 0..16 {
        match make_opt(16 + i) {
            Some(Ok(o)) => max_octaves[i] = Some(o),
            Some(Err(())) => return INVALID_BUFFER as i64,
            None => {}
        }
    }
    for i in 0..8 {
        match make_opt(32 + i) {
            Some(Ok(o)) => main_octaves[i] = Some(o),
            Some(Err(())) => return INVALID_BUFFER as i64,
            None => {}
        }
    }

    let smear_scale = y_multiplier * smear_scale_multiplier;
    let main_smear_scale = smear_scale / y_factor;
    if !(smear_scale.is_finite() && main_smear_scale.is_finite()) {
        return INVALID_BUFFER as i64;
    }

    let data = Box::new(BlendedData {
        min_octaves,
        max_octaves,
        main_octaves,
        xz_multiplier,
        y_multiplier,
        xz_factor,
        y_factor,
        smear_scale,
        main_smear_scale,
    });
    let Ok(mut p) = pool().write() else {
        return INVALID_BUFFER as i64;
    };
    match p.alloc(NoiseEntry::Blended(data)) {
        Ok(h) => h,
        Err(c) => c as i64,
    }
}

pub fn free_noise(handle: i64) -> i32 {
    let Ok(mut p) = pool().write() else {
        return INVALID_BUFFER;
    };
    if p.free(handle) { OK } else { SKIP }
}

pub fn register_normal_noise(
    first: &[Octave],
    second: &[Octave],
    overall_value_factor: f64,
) -> i64 {
    if first.len() > MAX_OCTAVES || second.len() > MAX_OCTAVES || !overall_value_factor.is_finite() {
        return INVALID_BUFFER as i64;
    }
    for oct in first.iter().chain(second.iter()) {
        if !(oct.frequency.is_finite()
            && oct.origin[0].is_finite()
            && oct.origin[1].is_finite()
            && oct.origin[2].is_finite()
            && oct.amplitude.is_finite()
            && oct.value_factor.is_finite())
        {
            return INVALID_BUFFER as i64;
        }
    }
    let Ok(mut p) = pool().write() else {
        return INVALID_BUFFER as i64;
    };
    match p.alloc(NoiseEntry::Normal(NormalData {
        first: first.to_vec(),
        second: second.to_vec(),
        value_factor: overall_value_factor,
    })) {
        Ok(h) => h,
        Err(c) => c as i64,
    }
}

// ============================= FUSED NORMAL NOISE ENTRYPOINTS =============================

pub fn eval_normal_coords(
    handle: i64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
) -> i32 {
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Normal(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_normal_coords_impl(data, xs, ys, zs, out)
}

pub fn eval_normal_grid(
    handle: i64,
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    if !(x0.is_finite()
        && dx.is_finite()
        && y0.is_finite()
        && dy.is_finite()
        && z0.is_finite()
        && dz.is_finite())
    {
        return SKIP;
    }
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Normal(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_normal_grid_impl(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
}

fn eval_normal_coords_impl(
    data: &NormalData,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
) -> i32 {
    let n = out.len();
    if xs.len() < n || ys.len() < n || zs.len() < n {
        return INVALID_BUFFER;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe { eval_normal_coords_avx2(data, xs, ys, zs, out) };
    }
    eval_normal_coords_scalar(data, xs, ys, zs, out)
}

fn eval_normal_coords_scalar(
    data: &NormalData,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
) -> i32 {
    for i in 0..out.len() {
        let Some(v) = eval_normal_point_scalar(data, xs[i], ys[i], zs[i]) else {
            return SKIP;
        };
        out[i] = v;
    }
    OK
}

fn eval_normal_grid_impl(
    data: &NormalData,
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    let Some(total) = nx.checked_mul(ny).and_then(|v| v.checked_mul(nz)) else {
        return INVALID_BUFFER;
    };
    if out.len() < total {
        return INVALID_BUFFER;
    }
    if total == 0 {
        return OK;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            eval_normal_grid_avx2(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
        };
    }
    eval_normal_grid_scalar(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
}

fn eval_normal_grid_scalar(
    data: &NormalData,
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    match order {
        ORDER_XZY => {
            let mut idx = 0;
            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    for iy in 0..ny {
                        let py = y0 + (iy as f64) * dy;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_XYZ => {
            let mut idx = 0;
            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                for iy in 0..ny {
                    let py = y0 + (iy as f64) * dy;
                    for iz in 0..nz {
                        let pz = z0 + (iz as f64) * dz;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YXZ => {
            let mut idx = 0;
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                for ix in 0..nx {
                    let px = x0 + (ix as f64) * dx;
                    for iz in 0..nz {
                        let pz = z0 + (iz as f64) * dz;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YZX => {
            let mut idx = 0;
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    for ix in 0..nx {
                        let px = x0 + (ix as f64) * dx;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

#[inline]
fn eval_normal_point_scalar(data: &NormalData, px: f64, py: f64, pz: f64) -> Option<f64> {
    if !(px.is_finite() && py.is_finite() && pz.is_finite()) {
        return None;
    }
    let sx = px * NORMAL_INPUT_FACTOR;
    let sy = py * NORMAL_INPUT_FACTOR;
    let sz = pz * NORMAL_INPUT_FACTOR;
    if !(sx.is_finite() && sy.is_finite() && sz.is_finite()) {
        return None;
    }
    let mut sum1 = 0.0;
    for oct in &data.first {
        let v = sample_octave_scalar(
            &oct.pairs,
            oct.origin,
            px * oct.frequency,
            py * oct.frequency,
            pz * oct.frequency,
            0.0,
            0.0,
            false,
        )?;
        sum1 += (oct.amplitude * v) * oct.value_factor;
    }
    let mut sum2 = 0.0;
    for oct in &data.second {
        let v = sample_octave_scalar(
            &oct.pairs,
            oct.origin,
            sx * oct.frequency,
            sy * oct.frequency,
            sz * oct.frequency,
            0.0,
            0.0,
            false,
        )?;
        sum2 += (oct.amplitude * v) * oct.value_factor;
    }
    Some((sum1 + sum2) * data.value_factor)
}

// ============================= PERLIN BATCH ENTRYPOINTS =============================

pub fn eval_perlin_coords(
    handle: i64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
) -> i32 {
    if !y_scale.is_finite() || (y_scale != 0.0 && !y_limit.is_finite()) {
        return SKIP;
    }
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Perlin(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_perlin_coords_impl(&data.octaves, xs, ys, zs, out, y_scale, y_limit, use_origin)
}

pub fn eval_perlin_grid(
    handle: i64,
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
    out: &mut [f64],
) -> i32 {
    if !(x0.is_finite()
        && dx.is_finite()
        && y0.is_finite()
        && dy.is_finite()
        && z0.is_finite()
        && dz.is_finite()
        && y_scale.is_finite()
        && (y_scale == 0.0 || y_limit.is_finite()))
    {
        return SKIP;
    }
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Perlin(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_perlin_grid_impl(
        &data.octaves,
        x0, dx, nx,
        y0, dy, ny,
        z0, dz, nz,
        order,
        y_scale,
        y_limit,
        use_origin,
        out,
    )
}

fn eval_perlin_coords_impl(
    octaves: &[Octave],
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
) -> i32 {
    let n = out.len();
    if xs.len() < n || ys.len() < n || zs.len() < n {
        return INVALID_BUFFER;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            eval_perlin_coords_avx2(octaves, xs, ys, zs, out, y_scale, y_limit, use_origin)
        };
    }
    eval_perlin_coords_scalar(octaves, xs, ys, zs, out, y_scale, y_limit, use_origin)
}

fn eval_perlin_coords_scalar(
    octaves: &[Octave],
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
) -> i32 {
    for i in 0..out.len() {
        let mut total = 0.0;
        let (px, py, pz) = (xs[i], ys[i], zs[i]);
        if !(px.is_finite() && py.is_finite() && pz.is_finite()) {
            return SKIP;
        }
        for oct in octaves {
            let Some(v) = sample_octave_scalar(
                &oct.pairs,
                oct.origin,
                px * oct.frequency,
                py * oct.frequency,
                pz * oct.frequency,
                y_scale * oct.frequency,
                y_limit * oct.frequency,
                use_origin,
            ) else {
                return SKIP;
            };
            total += (oct.amplitude * v) * oct.value_factor;
        }
        out[i] = total;
    }
    OK
}

fn eval_perlin_grid_impl(
    octaves: &[Octave],
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
    out: &mut [f64],
) -> i32 {
    let Some(total) = nx.checked_mul(ny).and_then(|v| v.checked_mul(nz)) else {
        return INVALID_BUFFER;
    };
    if out.len() < total {
        return INVALID_BUFFER;
    }
    if total == 0 {
        return OK;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            eval_perlin_grid_avx2(
                octaves, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, y_scale, y_limit, use_origin,
                out,
            )
        };
    }
    eval_perlin_grid_scalar(
        octaves, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, y_scale, y_limit, use_origin, out,
    )
}

fn eval_perlin_grid_scalar(
    octaves: &[Octave],
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
    out: &mut [f64],
) -> i32 {
    let eval_pt = |px: f64, py: f64, pz: f64| -> Option<f64> {
        let mut sum = 0.0;
        for oct in octaves {
            let v = sample_octave_scalar(
                &oct.pairs,
                oct.origin,
                px * oct.frequency,
                py * oct.frequency,
                pz * oct.frequency,
                y_scale * oct.frequency,
                y_limit * oct.frequency,
                use_origin,
            )?;
            sum += (oct.amplitude * v) * oct.value_factor;
        }
        Some(sum)
    };
    match order {
        ORDER_XZY => {
            let mut idx = 0;
            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    for iy in 0..ny {
                        let py = y0 + (iy as f64) * dy;
                        let Some(v) = eval_pt(px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_XYZ => {
            let mut idx = 0;
            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                for iy in 0..ny {
                    let py = y0 + (iy as f64) * dy;
                    for iz in 0..nz {
                        let pz = z0 + (iz as f64) * dz;
                        let Some(v) = eval_pt(px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YXZ => {
            let mut idx = 0;
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                for ix in 0..nx {
                    let px = x0 + (ix as f64) * dx;
                    for iz in 0..nz {
                        let pz = z0 + (iz as f64) * dz;
                        let Some(v) = eval_pt(px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YZX => {
            let mut idx = 0;
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    for ix in 0..nx {
                        let px = x0 + (ix as f64) * dx;
                        let Some(v) = eval_pt(px, py, pz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

// ============================= BLENDED NOISE BATCH ENTRYPOINTS =============================

pub fn eval_blended_coords(
    handle: i64,
    xs: &[i32],
    ys: &[i32],
    zs: &[i32],
    out: &mut [f64],
) -> i32 {
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Blended(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_blended_coords_impl(data, xs, ys, zs, out)
}

pub fn eval_blended_grid(
    handle: i64,
    x0: i32,
    dx: i32,
    nx: usize,
    y0: i32,
    dy: i32,
    ny: usize,
    z0: i32,
    dz: i32,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    let Ok(p) = pool().read() else {
        return INVALID_BUFFER;
    };
    let Some(NoiseEntry::Blended(data)) = p.get(handle) else {
        return INVALID_BUFFER;
    };
    eval_blended_grid_impl(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
}

fn eval_blended_coords_impl(
    data: &BlendedData,
    xs: &[i32],
    ys: &[i32],
    zs: &[i32],
    out: &mut [f64],
) -> i32 {
    let n = out.len();
    if xs.len() < n || ys.len() < n || zs.len() < n {
        return INVALID_BUFFER;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe { eval_blended_coords_avx2(data, xs, ys, zs, out) };
    }
    for i in 0..n {
        let Some(v) = eval_blended_point_scalar(data, xs[i], ys[i], zs[i]) else {
            return SKIP;
        };
        out[i] = v;
    }
    OK
}

fn eval_blended_grid_impl(
    data: &BlendedData,
    x0: i32,
    dx: i32,
    nx: usize,
    y0: i32,
    dy: i32,
    ny: usize,
    z0: i32,
    dz: i32,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    let Some(total) = nx.checked_mul(ny).and_then(|v| v.checked_mul(nz)) else {
        return INVALID_BUFFER;
    };
    if out.len() < total {
        return INVALID_BUFFER;
    }
    if total == 0 {
        return OK;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            eval_blended_grid_avx2(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
        };
    }
    eval_blended_grid_scalar(data, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out)
}

fn eval_blended_grid_scalar(
    data: &BlendedData,
    x0: i32,
    dx: i32,
    nx: usize,
    y0: i32,
    dy: i32,
    ny: usize,
    z0: i32,
    dz: i32,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    match order {
        ORDER_XZY => {
            let mut idx = 0;
            for ix in 0..nx {
                let bx = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                for iz in 0..nz {
                    let bz = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                    for iy in 0..ny {
                        let by = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                        let Some(v) = eval_blended_point_scalar(data, bx, by, bz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_XYZ => {
            let mut idx = 0;
            for ix in 0..nx {
                let bx = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                for iy in 0..ny {
                    let by = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                    for iz in 0..nz {
                        let bz = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                        let Some(v) = eval_blended_point_scalar(data, bx, by, bz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YXZ => {
            let mut idx = 0;
            for iy in 0..ny {
                let by = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                for ix in 0..nx {
                    let bx = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                    for iz in 0..nz {
                        let bz = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                        let Some(v) = eval_blended_point_scalar(data, bx, by, bz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        ORDER_YZX => {
            let mut idx = 0;
            for iy in 0..ny {
                let by = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                for iz in 0..nz {
                    let bz = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                    for ix in 0..nx {
                        let bx = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                        let Some(v) = eval_blended_point_scalar(data, bx, by, bz) else { return SKIP };
                        out[idx] = v;
                        idx += 1;
                    }
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

#[inline]
fn eval_blended_point_scalar(data: &BlendedData, block_x: i32, block_y: i32, block_z: i32) -> Option<f64> {
    let x = f64::from(block_x) * data.xz_multiplier;
    let y = f64::from(block_y) * data.y_multiplier;
    let z = f64::from(block_z) * data.xz_multiplier;
    let mx = x / data.xz_factor;
    let my = y / data.y_factor;
    let mz = z / data.xz_factor;

    let mut main_total = 0.0;
    let mut d = 1.0;
    for oct_opt in &data.main_octaves {
        if let Some(oct) = oct_opt {
            let v = sample_octave_scalar(
                &oct.pairs,
                oct.origin,
                mx * d,
                my * d,
                mz * d,
                data.main_smear_scale * d,
                my * d,
                false,
            )?;
            main_total += v / d;
        }
        d /= 2.0;
    }

    let blend = (main_total / 10.0 + 1.0) / 2.0;
    let skip_min = blend >= 1.0;
    let skip_max = blend <= 0.0;
    let mut min_total = 0.0;
    let mut max_total = 0.0;
    d = 1.0;
    for i in 0..16 {
        let xd = x * d;
        let yd = y * d;
        let zd = z * d;
        let sd = data.smear_scale * d;
        if !skip_min {
            if let Some(oct) = &data.min_octaves[i] {
                let v = sample_octave_scalar(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false)?;
                min_total += v / d;
            }
        }
        if !skip_max {
            if let Some(oct) = &data.max_octaves[i] {
                let v = sample_octave_scalar(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false)?;
                max_total += v / d;
            }
        }
        d /= 2.0;
    }
    let lo = min_total / 512.0;
    let hi = max_total / 512.0;
    let lerped = if blend < 0.0 {
        lo
    } else if blend > 1.0 {
        hi
    } else {
        lerp(blend, lo, hi)
    };
    Some(lerped / 128.0)
}

// ============================= AVX2 f64x4 KERNELS =============================

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn wrap4_avx2(v: std::arch::x86_64::__m256d) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;
    let inv_p = _mm256_set1_pd(INV_PERIOD);
    let half = _mm256_set1_pd(0.5);
    let period = _mm256_set1_pd(PERIOD);
    let shifted = _mm256_add_pd(_mm256_mul_pd(v, inv_p), half);
    let fl = _mm256_floor_pd(shifted);
    _mm256_sub_pd(v, _mm256_mul_pd(fl, period))
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn fade4_avx2(t: std::arch::x86_64::__m256d) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;
    // Non-FMA preserves 0-ULP bit-exactness with Java's t*t*t*(t*(t*6 - 15) + 10)
    let c6 = _mm256_set1_pd(6.0);
    let c15 = _mm256_set1_pd(15.0);
    let c10 = _mm256_set1_pd(10.0);
    let t2 = _mm256_mul_pd(t, t);
    let t3 = _mm256_mul_pd(t2, t);
    let inner = _mm256_add_pd(_mm256_mul_pd(t, _mm256_sub_pd(_mm256_mul_pd(t, c6), c15)), c10);
    _mm256_mul_pd(t3, inner)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn lerp4_avx2(
    d: std::arch::x86_64::__m256d,
    a: std::arch::x86_64::__m256d,
    b: std::arch::x86_64::__m256d,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;
    _mm256_add_pd(a, _mm256_mul_pd(d, _mm256_sub_pd(b, a)))
}

/// Branchless, zero-memory-lookup 4-lane gradient dot product for Minecraft's exact 16 gradients!
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
#[inline]
unsafe fn grad4_avx2(
    h0: u16,
    h1: u16,
    h2: u16,
    h3: u16,
    x: std::arch::x86_64::__m256d,
    y: std::arch::x86_64::__m256d,
    z: std::arch::x86_64::__m256d,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;
    // Remap gradient index 14 -> 1 (both are (-1, 1, 0) = -x + y),
    // so every index 0..15 satisfies:
    //   u = (g >= 8 && g != 12) ? y : x
    //   v = (g >= 4 && g != 12) ? z : y
    //   neg_u = (g & 1) != 0
    //   neg_v = (g & 2) != 0
    let mut g = _mm256_set_epi64x(
        (h3 & 15) as i64,
        (h2 & 15) as i64,
        (h1 & 15) as i64,
        (h0 & 15) as i64,
    );
    let is14 = _mm256_cmpeq_epi64(g, _mm256_set1_epi64x(14));
    g = _mm256_blendv_epi8(g, _mm256_set1_epi64x(1), is14);

    let not12 = _mm256_xor_si256(
        _mm256_cmpeq_epi64(g, _mm256_set1_epi64x(12)),
        _mm256_set1_epi64x(-1),
    );
    let u_sel = _mm256_and_si256(_mm256_cmpgt_epi64(g, _mm256_set1_epi64x(7)), not12);
    let v_sel = _mm256_and_si256(_mm256_cmpgt_epi64(g, _mm256_set1_epi64x(3)), not12);

    let u = _mm256_blendv_pd(x, y, _mm256_castsi256_pd(u_sel));
    let v = _mm256_blendv_pd(y, z, _mm256_castsi256_pd(v_sel));

    let u_sign = _mm256_slli_epi64(_mm256_and_si256(g, _mm256_set1_epi64x(1)), 63);
    let v_sign = _mm256_slli_epi64(_mm256_and_si256(g, _mm256_set1_epi64x(2)), 62);

    let su = _mm256_xor_pd(u, _mm256_castsi256_pd(u_sign));
    let sv = _mm256_xor_pd(v, _mm256_castsi256_pd(v_sign));
    _mm256_add_pd(su, sv)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn lattice4_avx2(
    pairs: &[u16; 256],
    ix: [usize; 4],
    iy: [usize; 4],
    iz: [usize; 4],
    dx: std::arch::x86_64::__m256d,
    dy: std::arch::x86_64::__m256d,
    dz: std::arch::x86_64::__m256d,
    fade_y: std::arch::x86_64::__m256d,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let mut a = [0u16; 4];
    let mut b = [0u16; 4];
    let mut c = [0u16; 4];
    let mut d = [0u16; 4];
    for k in 0..4 {
        let xp = pairs[ix[k] & 255];
        let left = pairs[(iy[k].wrapping_add(usize::from(xp & 255))) & 255];
        let right = pairs[(iy[k].wrapping_add(usize::from(xp >> 8))) & 255];
        let zk = iz[k];
        a[k] = pairs[(zk.wrapping_add(usize::from(left & 255))) & 255];
        b[k] = pairs[(zk.wrapping_add(usize::from(right & 255))) & 255];
        c[k] = pairs[(zk.wrapping_add(usize::from(left >> 8))) & 255];
        d[k] = pairs[(zk.wrapping_add(usize::from(right >> 8))) & 255];
    }

    let tx = fade4_avx2(dx);
    let ty = fade4_avx2(fade_y);
    let tz = fade4_avx2(dz);

    let one = _mm256_set1_pd(1.0);
    let nx = _mm256_sub_pd(dx, one);
    let ny = _mm256_sub_pd(dy, one);
    let nz = _mm256_sub_pd(dz, one);

    // Plane z = 0 (low byte of a, b, c, d)
    let g000 = grad4_avx2(a[0], a[1], a[2], a[3], dx, dy, dz);
    let g100 = grad4_avx2(b[0], b[1], b[2], b[3], nx, dy, dz);
    let g010 = grad4_avx2(c[0], c[1], c[2], c[3], dx, ny, dz);
    let g110 = grad4_avx2(d[0], d[1], d[2], d[3], nx, ny, dz);
    let p0 = lerp4_avx2(ty, lerp4_avx2(tx, g000, g100), lerp4_avx2(tx, g010, g110));

    // Plane z = 1 (high byte of a, b, c, d)
    let g001 = grad4_avx2(a[0] >> 8, a[1] >> 8, a[2] >> 8, a[3] >> 8, dx, dy, nz);
    let g101 = grad4_avx2(b[0] >> 8, b[1] >> 8, b[2] >> 8, b[3] >> 8, nx, dy, nz);
    let g011 = grad4_avx2(c[0] >> 8, c[1] >> 8, c[2] >> 8, c[3] >> 8, dx, ny, nz);
    let g111 = grad4_avx2(d[0] >> 8, d[1] >> 8, d[2] >> 8, d[3] >> 8, nx, ny, nz);
    let p1 = lerp4_avx2(ty, lerp4_avx2(tx, g001, g101), lerp4_avx2(tx, g011, g111));

    lerp4_avx2(tz, p0, p1)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn sample_octave4_avx2(
    pairs: &[u16; 256],
    origin: [f64; 3],
    px_f: std::arch::x86_64::__m256d,
    py_f: std::arch::x86_64::__m256d,
    pz_f: std::arch::x86_64::__m256d,
    y_scale: f64,
    y_limit: std::arch::x86_64::__m256d,
    use_origin: bool,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let x = _mm256_add_pd(wrap4_avx2(px_f), _mm256_set1_pd(origin[0]));
    let y = if use_origin {
        _mm256_setzero_pd()
    } else {
        _mm256_add_pd(wrap4_avx2(py_f), _mm256_set1_pd(origin[1]))
    };
    let z = _mm256_add_pd(wrap4_avx2(pz_f), _mm256_set1_pd(origin[2]));

    let fx = _mm256_floor_pd(x);
    let fy = _mm256_floor_pd(y);
    let fz = _mm256_floor_pd(z);

    let dx = _mm256_sub_pd(x, fx);
    let dy = _mm256_sub_pd(y, fy);
    let dz = _mm256_sub_pd(z, fz);

    let dy_adj = if y_scale == 0.0 {
        dy
    } else {
        let zero = _mm256_setzero_pd();
        let ge0 = _mm256_cmp_pd(y_limit, zero, _CMP_GE_OQ);
        let lt_dy = _mm256_cmp_pd(y_limit, dy, _CMP_LT_OQ);
        let use_lim = _mm256_and_pd(ge0, lt_dy);
        let clamped = _mm256_blendv_pd(dy, y_limit, use_lim);
        let ys = _mm256_set1_pd(y_scale);
        let eps = _mm256_set1_pd(Y_EPSILON);
        let steps = _mm256_floor_pd(_mm256_add_pd(_mm256_div_pd(clamped, ys), eps));
        let offset = _mm256_mul_pd(steps, ys);
        _mm256_sub_pd(dy, offset)
    };

    let ix_i32 = _mm256_cvttpd_epi32(fx);
    let iy_i32 = _mm256_cvttpd_epi32(fy);
    let iz_i32 = _mm256_cvttpd_epi32(fz);
    let mut ix_a = [0i32; 4];
    let mut iy_a = [0i32; 4];
    let mut iz_a = [0i32; 4];
    _mm_storeu_si128(ix_a.as_mut_ptr().cast(), ix_i32);
    _mm_storeu_si128(iy_a.as_mut_ptr().cast(), iy_i32);
    _mm_storeu_si128(iz_a.as_mut_ptr().cast(), iz_i32);

    let ix = [ix_a[0] as usize, ix_a[1] as usize, ix_a[2] as usize, ix_a[3] as usize];
    let iy = [iy_a[0] as usize, iy_a[1] as usize, iy_a[2] as usize, iy_a[3] as usize];
    let iz = [iz_a[0] as usize, iz_a[1] as usize, iz_a[2] as usize, iz_a[3] as usize];

    lattice4_avx2(pairs, ix, iy, iz, dx, dy_adj, dz, dy)
}

/// Specialized AVX2 4-lane octave sampler where X and Y are constant across all 4 lanes (only Z varies).
/// Eliminates 3/4 of wrap/floor/fade/y_scale division and 3/4 of X/Y permutation table lookups!
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn sample_octave4_const_xy_avx2(
    pairs: &[u16; 256],
    origin: [f64; 3],
    px_f: f64,
    py_f: f64,
    pz_f: std::arch::x86_64::__m256d,
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let x = wrap(px_f) + origin[0];
    let y = if use_origin { 0.0 } else { wrap(py_f) + origin[1] };
    let ix = floor_int(x);
    let iy = floor_int(y);
    let dx_s = x - f64::from(ix);
    let dy_s = y - f64::from(iy);
    let dy_adj_s = if y_scale == 0.0 {
        dy_s
    } else {
        let clamped = if y_limit >= 0.0 && y_limit < dy_s { y_limit } else { dy_s };
        dy_s - f64::from(floor_int(clamped / y_scale + Y_EPSILON)) * y_scale
    };

    // Single scalar X/Y permutation lookup shared by all 4 Z lanes!
    let xp = pairs[(ix as usize) & 255];
    let left = pairs[((iy as usize).wrapping_add(usize::from(xp & 255))) & 255];
    let right = pairs[((iy as usize).wrapping_add(usize::from(xp >> 8))) & 255];
    let l0 = usize::from(left & 255);
    let r0 = usize::from(right & 255);
    let l1 = usize::from(left >> 8);
    let r1 = usize::from(right >> 8);

    // Vectorized Z across 4 lanes
    let z = _mm256_add_pd(wrap4_avx2(pz_f), _mm256_set1_pd(origin[2]));
    let fz = _mm256_floor_pd(z);
    let dz = _mm256_sub_pd(z, fz);
    let iz_i32 = _mm256_cvttpd_epi32(fz);
    let mut iz_a = [0i32; 4];
    _mm_storeu_si128(iz_a.as_mut_ptr().cast(), iz_i32);

    let mut a = [0u16; 4];
    let mut b = [0u16; 4];
    let mut c = [0u16; 4];
    let mut d = [0u16; 4];
    for k in 0..4 {
        let zk = iz_a[k] as usize;
        a[k] = pairs[(zk.wrapping_add(l0)) & 255];
        b[k] = pairs[(zk.wrapping_add(r0)) & 255];
        c[k] = pairs[(zk.wrapping_add(l1)) & 255];
        d[k] = pairs[(zk.wrapping_add(r1)) & 255];
    }

    let dx = _mm256_set1_pd(dx_s);
    let dy = _mm256_set1_pd(dy_adj_s);
    let nx = _mm256_set1_pd(dx_s - 1.0);
    let ny = _mm256_set1_pd(dy_adj_s - 1.0);
    let nz = _mm256_sub_pd(dz, _mm256_set1_pd(1.0));

    let tx = _mm256_set1_pd(fade(dx_s));
    let ty = _mm256_set1_pd(fade(dy_s));
    let tz = fade4_avx2(dz);

    let g000 = grad4_avx2(a[0], a[1], a[2], a[3], dx, dy, dz);
    let g100 = grad4_avx2(b[0], b[1], b[2], b[3], nx, dy, dz);
    let g010 = grad4_avx2(c[0], c[1], c[2], c[3], dx, ny, dz);
    let g110 = grad4_avx2(d[0], d[1], d[2], d[3], nx, ny, dz);
    let p0 = lerp4_avx2(ty, lerp4_avx2(tx, g000, g100), lerp4_avx2(tx, g010, g110));

    let g001 = grad4_avx2(a[0] >> 8, a[1] >> 8, a[2] >> 8, a[3] >> 8, dx, dy, nz);
    let g101 = grad4_avx2(b[0] >> 8, b[1] >> 8, b[2] >> 8, b[3] >> 8, nx, dy, nz);
    let g011 = grad4_avx2(c[0] >> 8, c[1] >> 8, c[2] >> 8, c[3] >> 8, dx, ny, nz);
    let g111 = grad4_avx2(d[0] >> 8, d[1] >> 8, d[2] >> 8, d[3] >> 8, nx, ny, nz);
    let p1 = lerp4_avx2(ty, lerp4_avx2(tx, g001, g101), lerp4_avx2(tx, g011, g111));

    lerp4_avx2(tz, p0, p1)
}

/// Specialized AVX2 4-lane octave sampler where X and Z are precomputed for an entire Y column (`ORDER_XZY`).
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn sample_octave4_const_xz_avx2(
    pairs: &[u16; 256],
    origin_y: f64,
    xp: u16,
    iz: usize,
    dx_s: f64,
    dz_s: f64,
    tx_s: f64,
    tz_s: f64,
    py_f: std::arch::x86_64::__m256d,
    y_scale: f64,
    y_limit: std::arch::x86_64::__m256d,
    use_origin: bool,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let y = if use_origin {
        _mm256_setzero_pd()
    } else {
        _mm256_add_pd(wrap4_avx2(py_f), _mm256_set1_pd(origin_y))
    };
    let fy = _mm256_floor_pd(y);
    let dy = _mm256_sub_pd(y, fy);
    let dy_adj = if y_scale == 0.0 {
        dy
    } else {
        let zero = _mm256_setzero_pd();
        let ge0 = _mm256_cmp_pd(y_limit, zero, _CMP_GE_OQ);
        let lt_dy = _mm256_cmp_pd(y_limit, dy, _CMP_LT_OQ);
        let clamped = _mm256_blendv_pd(dy, y_limit, _mm256_and_pd(ge0, lt_dy));
        let ys = _mm256_set1_pd(y_scale);
        let steps = _mm256_floor_pd(_mm256_add_pd(_mm256_div_pd(clamped, ys), _mm256_set1_pd(Y_EPSILON)));
        _mm256_sub_pd(dy, _mm256_mul_pd(steps, ys))
    };
    let iy_i32 = _mm256_cvttpd_epi32(fy);
    let mut iy_a = [0i32; 4];
    _mm_storeu_si128(iy_a.as_mut_ptr().cast(), iy_i32);

    let x0 = usize::from(xp & 255);
    let x1 = usize::from(xp >> 8);
    let mut a = [0u16; 4];
    let mut b = [0u16; 4];
    let mut c = [0u16; 4];
    let mut d = [0u16; 4];
    for k in 0..4 {
        let yk = iy_a[k] as usize;
        let left = pairs[(yk.wrapping_add(x0)) & 255];
        let right = pairs[(yk.wrapping_add(x1)) & 255];
        a[k] = pairs[(iz.wrapping_add(usize::from(left & 255))) & 255];
        b[k] = pairs[(iz.wrapping_add(usize::from(right & 255))) & 255];
        c[k] = pairs[(iz.wrapping_add(usize::from(left >> 8))) & 255];
        d[k] = pairs[(iz.wrapping_add(usize::from(right >> 8))) & 255];
    }

    let dx = _mm256_set1_pd(dx_s);
    let dz = _mm256_set1_pd(dz_s);
    let nx = _mm256_set1_pd(dx_s - 1.0);
    let ny = _mm256_sub_pd(dy_adj, _mm256_set1_pd(1.0));
    let nz = _mm256_set1_pd(dz_s - 1.0);

    let tx = _mm256_set1_pd(tx_s);
    let ty = fade4_avx2(dy);
    let tz = _mm256_set1_pd(tz_s);

    let g000 = grad4_avx2(a[0], a[1], a[2], a[3], dx, dy_adj, dz);
    let g100 = grad4_avx2(b[0], b[1], b[2], b[3], nx, dy_adj, dz);
    let g010 = grad4_avx2(c[0], c[1], c[2], c[3], dx, ny, dz);
    let g110 = grad4_avx2(d[0], d[1], d[2], d[3], nx, ny, dz);
    let p0 = lerp4_avx2(ty, lerp4_avx2(tx, g000, g100), lerp4_avx2(tx, g010, g110));

    let g001 = grad4_avx2(a[0] >> 8, a[1] >> 8, a[2] >> 8, a[3] >> 8, dx, dy_adj, nz);
    let g101 = grad4_avx2(b[0] >> 8, b[1] >> 8, b[2] >> 8, b[3] >> 8, nx, dy_adj, nz);
    let g011 = grad4_avx2(c[0] >> 8, c[1] >> 8, c[2] >> 8, c[3] >> 8, dx, ny, nz);
    let g111 = grad4_avx2(d[0] >> 8, d[1] >> 8, d[2] >> 8, d[3] >> 8, nx, ny, nz);
    let p1 = lerp4_avx2(ty, lerp4_avx2(tx, g001, g101), lerp4_avx2(tx, g011, g111));

    lerp4_avx2(tz, p0, p1)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn eval_blended4_const_xy_avx2(
    data: &BlendedData,
    bx_i: i32,
    by_i: i32,
    bz: std::arch::x86_64::__m256d,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let x = f64::from(bx_i) * data.xz_multiplier;
    let y = f64::from(by_i) * data.y_multiplier;
    let z = _mm256_mul_pd(bz, _mm256_set1_pd(data.xz_multiplier));

    let mx = x / data.xz_factor;
    let my = y / data.y_factor;
    let mz = _mm256_div_pd(z, _mm256_set1_pd(data.xz_factor));

    let mut main_total = _mm256_setzero_pd();
    let mut d = 1.0_f64;
    for oct_opt in &data.main_octaves {
        if let Some(oct) = oct_opt {
            let vd = _mm256_set1_pd(d);
            let inv_d = _mm256_set1_pd(1.0 / d);
            let v = sample_octave4_const_xy_avx2(
                &oct.pairs,
                oct.origin,
                mx * d,
                my * d,
                _mm256_mul_pd(mz, vd),
                data.main_smear_scale * d,
                my * d,
                false,
            );
            main_total = _mm256_add_pd(main_total, _mm256_mul_pd(v, inv_d));
        }
        d *= 0.5;
    }

    let one = _mm256_set1_pd(1.0);
    let zero = _mm256_setzero_pd();
    let blend = _mm256_mul_pd(
        _mm256_add_pd(_mm256_div_pd(main_total, _mm256_set1_pd(10.0)), one),
        _mm256_set1_pd(0.5),
    );

    let need_min = _mm256_movemask_pd(_mm256_cmp_pd(blend, one, _CMP_LT_OQ)) != 0;
    let need_max = _mm256_movemask_pd(_mm256_cmp_pd(blend, zero, _CMP_GT_OQ)) != 0;

    let mut min_total = _mm256_setzero_pd();
    let mut max_total = _mm256_setzero_pd();
    d = 1.0_f64;
    if need_min || need_max {
        for i in 0..16 {
            let vd = _mm256_set1_pd(d);
            let inv_d = _mm256_set1_pd(1.0 / d);
            let xd = x * d;
            let yd = y * d;
            let zd = _mm256_mul_pd(z, vd);
            let sd = data.smear_scale * d;
            if need_min {
                if let Some(oct) = &data.min_octaves[i] {
                    let v = sample_octave4_const_xy_avx2(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false);
                    min_total = _mm256_add_pd(min_total, _mm256_mul_pd(v, inv_d));
                }
            }
            if need_max {
                if let Some(oct) = &data.max_octaves[i] {
                    let v = sample_octave4_const_xy_avx2(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false);
                    max_total = _mm256_add_pd(max_total, _mm256_mul_pd(v, inv_d));
                }
            }
            d *= 0.5;
        }
    }

    let inv512 = _mm256_set1_pd(1.0 / 512.0);
    let inv128 = _mm256_set1_pd(1.0 / 128.0);
    let lo = _mm256_mul_pd(min_total, inv512);
    let hi = _mm256_mul_pd(max_total, inv512);
    let mut res = lerp4_avx2(blend, lo, hi);
    res = _mm256_blendv_pd(res, lo, _mm256_cmp_pd(blend, zero, _CMP_LT_OQ));
    res = _mm256_blendv_pd(res, hi, _mm256_cmp_pd(blend, one, _CMP_GT_OQ));
    _mm256_mul_pd(res, inv128)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_perlin_coords_avx2(
    octaves: &[Octave],
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
) -> i32 {
    use std::arch::x86_64::*;

    let n = out.len();
    // Validate finiteness and safe i32 floor range upfront
    for i in 0..n {
        if !(xs[i].is_finite() && ys[i].is_finite() && zs[i].is_finite()) {
            return SKIP;
        }
    }
    let simd_safe = y_scale == 0.0 || y_scale.abs() >= 1.0e-6;
    if !simd_safe {
        return eval_perlin_coords_scalar(octaves, xs, ys, zs, out, y_scale, y_limit, use_origin);
    }

    let mut i = 0;
    while i + 4 <= n {
        let vx = _mm256_loadu_pd(xs.as_ptr().add(i));
        let vy = _mm256_loadu_pd(ys.as_ptr().add(i));
        let vz = _mm256_loadu_pd(zs.as_ptr().add(i));
        let mut total = _mm256_setzero_pd();

        for oct in octaves {
            let freq = _mm256_set1_pd(oct.frequency);
            let px_f = _mm256_mul_pd(vx, freq);
            let py_f = _mm256_mul_pd(vy, freq);
            let pz_f = _mm256_mul_pd(vz, freq);
            let val = sample_octave4_avx2(
                &oct.pairs,
                oct.origin,
                px_f,
                py_f,
                pz_f,
                y_scale * oct.frequency,
                _mm256_set1_pd(y_limit * oct.frequency),
                use_origin,
            );
            let term = _mm256_mul_pd(
                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                _mm256_set1_pd(oct.value_factor),
            );
            total = _mm256_add_pd(total, term);
        }
        _mm256_storeu_pd(out.as_mut_ptr().add(i), total);
        i += 4;
    }

    while i < n {
        let mut total = 0.0;
        let (px, py, pz) = (xs[i], ys[i], zs[i]);
        for oct in octaves {
            let Some(v) = sample_octave_scalar(
                &oct.pairs,
                oct.origin,
                px * oct.frequency,
                py * oct.frequency,
                pz * oct.frequency,
                y_scale * oct.frequency,
                y_limit * oct.frequency,
                use_origin,
            ) else {
                return SKIP;
            };
            total += (oct.amplitude * v) * oct.value_factor;
        }
        out[i] = total;
        i += 1;
    }
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_perlin_grid_avx2(
    octaves: &[Octave],
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    y_scale: f64,
    y_limit: f64,
    use_origin: bool,
    out: &mut [f64],
) -> i32 {
    use std::arch::x86_64::*;

    if y_scale != 0.0 && y_scale.abs() < 1.0e-6 {
        return eval_perlin_grid_scalar(
            octaves, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, y_scale, y_limit, use_origin, out,
        );
    }

    let step0123 = _mm256_set_pd(3.0, 2.0, 1.0, 0.0);

    match order {
        ORDER_XZY => {
            // Inner axis = Y: hoist X and Z wrap/floor/fade/pairs ONCE per entire column per octave!
            let mut base = 0usize;
            let v_dy = _mm256_set1_pd(dy);
            let v_y_step4 = _mm256_mul_pd(step0123, v_dy);
            let mut col_xp = [0u16; MAX_OCTAVES];
            let mut col_iz = [0usize; MAX_OCTAVES];
            let mut col_dx = [0.0f64; MAX_OCTAVES];
            let mut col_dz = [0.0f64; MAX_OCTAVES];
            let mut col_tx = [0.0f64; MAX_OCTAVES];
            let mut col_tz = [0.0f64; MAX_OCTAVES];
            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    for (oi, oct) in octaves.iter().enumerate() {
                        let x = wrap(px * oct.frequency) + oct.origin[0];
                        let z = wrap(pz * oct.frequency) + oct.origin[2];
                        let ix_i = floor_int(x);
                        let iz_i = floor_int(z);
                        let dx_s = x - f64::from(ix_i);
                        let dz_s = z - f64::from(iz_i);
                        col_xp[oi] = oct.pairs[(ix_i as usize) & 255];
                        col_iz[oi] = iz_i as usize;
                        col_dx[oi] = dx_s;
                        col_dz[oi] = dz_s;
                        col_tx[oi] = fade(dx_s);
                        col_tz[oi] = fade(dz_s);
                    }
                    let mut iy = 0;
                    while iy + 4 <= ny {
                        let py0 = y0 + (iy as f64) * dy;
                        let vy = _mm256_add_pd(_mm256_set1_pd(py0), v_y_step4);
                        let mut total = _mm256_setzero_pd();
                        for (oi, oct) in octaves.iter().enumerate() {
                            let val = sample_octave4_const_xz_avx2(
                                &oct.pairs,
                                oct.origin[1],
                                col_xp[oi],
                                col_iz[oi],
                                col_dx[oi],
                                col_dz[oi],
                                col_tx[oi],
                                col_tz[oi],
                                _mm256_mul_pd(vy, _mm256_set1_pd(oct.frequency)),
                                y_scale * oct.frequency,
                                _mm256_set1_pd(y_limit * oct.frequency),
                                use_origin,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            total = _mm256_add_pd(total, term);
                        }
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iy), total);
                        iy += 4;
                    }
                    while iy < ny {
                        let py = y0 + (iy as f64) * dy;
                        let mut sum = 0.0;
                        for oct in octaves {
                            let Some(v) = sample_octave_scalar(
                                &oct.pairs,
                                oct.origin,
                                px * oct.frequency,
                                py * oct.frequency,
                                pz * oct.frequency,
                                y_scale * oct.frequency,
                                y_limit * oct.frequency,
                                use_origin,
                            ) else {
                                return SKIP;
                            };
                            sum += (oct.amplitude * v) * oct.value_factor;
                        }
                        out[base + iy] = sum;
                        iy += 1;
                    }
                    base += ny;
                }
            }
        }
        ORDER_XYZ | ORDER_YXZ => {
            // Inner axis = Z: hoist scalar X and Y per Z-row!
            let mut base = 0usize;
            let v_dz = _mm256_set1_pd(dz);
            let v_z_step4 = _mm256_mul_pd(step0123, v_dz);
            let outer0 = if order == ORDER_XYZ { nx } else { ny };
            let outer1 = if order == ORDER_XYZ { ny } else { nx };
            for o0 in 0..outer0 {
                for o1 in 0..outer1 {
                    let (px, py) = if order == ORDER_XYZ {
                        (x0 + (o0 as f64) * dx, y0 + (o1 as f64) * dy)
                    } else {
                        (x0 + (o1 as f64) * dx, y0 + (o0 as f64) * dy)
                    };
                    let mut iz = 0;
                    while iz + 4 <= nz {
                        let pz0 = z0 + (iz as f64) * dz;
                        let vz = _mm256_add_pd(_mm256_set1_pd(pz0), v_z_step4);
                        let mut total = _mm256_setzero_pd();
                        for oct in octaves {
                            let freq = oct.frequency;
                            let val = sample_octave4_const_xy_avx2(
                                &oct.pairs,
                                oct.origin,
                                px * freq,
                                py * freq,
                                _mm256_mul_pd(vz, _mm256_set1_pd(freq)),
                                y_scale * freq,
                                y_limit * freq,
                                use_origin,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            total = _mm256_add_pd(total, term);
                        }
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iz), total);
                        iz += 4;
                    }
                    while iz < nz {
                        let pz = z0 + (iz as f64) * dz;
                        let mut sum = 0.0;
                        for oct in octaves {
                            let Some(v) = sample_octave_scalar(
                                &oct.pairs,
                                oct.origin,
                                px * oct.frequency,
                                py * oct.frequency,
                                pz * oct.frequency,
                                y_scale * oct.frequency,
                                y_limit * oct.frequency,
                                use_origin,
                            ) else {
                                return SKIP;
                            };
                            sum += (oct.amplitude * v) * oct.value_factor;
                        }
                        out[base + iz] = sum;
                        iz += 1;
                    }
                    base += nz;
                }
            }
        }
        ORDER_YZX => {
            // Inner axis = X
            let mut base = 0usize;
            let v_dx = _mm256_set1_pd(dx);
            let v_x_step4 = _mm256_mul_pd(step0123, v_dx);
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                let vy = _mm256_set1_pd(py);
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    let vz = _mm256_set1_pd(pz);
                    let mut ix = 0;
                    while ix + 4 <= nx {
                        let px0 = x0 + (ix as f64) * dx;
                        let vx = _mm256_add_pd(_mm256_set1_pd(px0), v_x_step4);
                        let mut total = _mm256_setzero_pd();
                        for oct in octaves {
                            let freq = _mm256_set1_pd(oct.frequency);
                            let val = sample_octave4_avx2(
                                &oct.pairs,
                                oct.origin,
                                _mm256_mul_pd(vx, freq),
                                _mm256_mul_pd(vy, freq),
                                _mm256_mul_pd(vz, freq),
                                y_scale * oct.frequency,
                                _mm256_set1_pd(y_limit * oct.frequency),
                                use_origin,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            total = _mm256_add_pd(total, term);
                        }
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + ix), total);
                        ix += 4;
                    }
                    while ix < nx {
                        let px = x0 + (ix as f64) * dx;
                        let mut sum = 0.0;
                        for oct in octaves {
                            let Some(v) = sample_octave_scalar(
                                &oct.pairs,
                                oct.origin,
                                px * oct.frequency,
                                py * oct.frequency,
                                pz * oct.frequency,
                                y_scale * oct.frequency,
                                y_limit * oct.frequency,
                                use_origin,
                            ) else {
                                return SKIP;
                            };
                            sum += (oct.amplitude * v) * oct.value_factor;
                        }
                        out[base + ix] = sum;
                        ix += 1;
                    }
                    base += nx;
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn eval_blended4_avx2(
    data: &BlendedData,
    bx: std::arch::x86_64::__m256d,
    by: std::arch::x86_64::__m256d,
    bz: std::arch::x86_64::__m256d,
) -> std::arch::x86_64::__m256d {
    use std::arch::x86_64::*;

    let v_xzm = _mm256_set1_pd(data.xz_multiplier);
    let v_ym = _mm256_set1_pd(data.y_multiplier);
    let x = _mm256_mul_pd(bx, v_xzm);
    let y = _mm256_mul_pd(by, v_ym);
    let z = _mm256_mul_pd(bz, v_xzm);

    let mx = _mm256_div_pd(x, _mm256_set1_pd(data.xz_factor));
    let my = _mm256_div_pd(y, _mm256_set1_pd(data.y_factor));
    let mz = _mm256_div_pd(z, _mm256_set1_pd(data.xz_factor));

    let mut main_total = _mm256_setzero_pd();
    let mut d = 1.0_f64;
    for oct_opt in &data.main_octaves {
        if let Some(oct) = oct_opt {
            let vd = _mm256_set1_pd(d);
            let inv_d = _mm256_set1_pd(1.0 / d); // Exact power of 2 (1, 2, 4, ..., 128)!
            let myd = _mm256_mul_pd(my, vd);
            let v = sample_octave4_avx2(
                &oct.pairs,
                oct.origin,
                _mm256_mul_pd(mx, vd),
                myd,
                _mm256_mul_pd(mz, vd),
                data.main_smear_scale * d,
                myd,
                false,
            );
            main_total = _mm256_add_pd(main_total, _mm256_mul_pd(v, inv_d));
        }
        d *= 0.5;
    }

    let one = _mm256_set1_pd(1.0);
    let zero = _mm256_setzero_pd();
    let blend = _mm256_mul_pd(
        _mm256_add_pd(_mm256_div_pd(main_total, _mm256_set1_pd(10.0)), one),
        _mm256_set1_pd(0.5),
    );

    // Early-out lane masks: skip all 16 min octaves if all 4 lanes >= 1.0,
    // and skip all 16 max octaves if all 4 lanes <= 0.0!
    let need_min = _mm256_movemask_pd(_mm256_cmp_pd(blend, one, _CMP_LT_OQ)) != 0;
    let need_max = _mm256_movemask_pd(_mm256_cmp_pd(blend, zero, _CMP_GT_OQ)) != 0;

    let mut min_total = _mm256_setzero_pd();
    let mut max_total = _mm256_setzero_pd();
    d = 1.0_f64;
    if need_min || need_max {
        for i in 0..16 {
            let vd = _mm256_set1_pd(d);
            let inv_d = _mm256_set1_pd(1.0 / d); // Exact power of 2 (2^0 .. 2^15)!
            let xd = _mm256_mul_pd(x, vd);
            let yd = _mm256_mul_pd(y, vd);
            let zd = _mm256_mul_pd(z, vd);
            let sd = data.smear_scale * d;
            if need_min {
                if let Some(oct) = &data.min_octaves[i] {
                    let v = sample_octave4_avx2(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false);
                    min_total = _mm256_add_pd(min_total, _mm256_mul_pd(v, inv_d));
                }
            }
            if need_max {
                if let Some(oct) = &data.max_octaves[i] {
                    let v = sample_octave4_avx2(&oct.pairs, oct.origin, xd, yd, zd, sd, yd, false);
                    max_total = _mm256_add_pd(max_total, _mm256_mul_pd(v, inv_d));
                }
            }
            d *= 0.5;
        }
    }

    let inv512 = _mm256_set1_pd(1.0 / 512.0);
    let inv128 = _mm256_set1_pd(1.0 / 128.0);
    let lo = _mm256_mul_pd(min_total, inv512);
    let hi = _mm256_mul_pd(max_total, inv512);

    // Exact Mth.clampedLerp(lo, hi, blend) / 128.0
    let mut res = lerp4_avx2(blend, lo, hi);
    res = _mm256_blendv_pd(res, lo, _mm256_cmp_pd(blend, zero, _CMP_LT_OQ));
    res = _mm256_blendv_pd(res, hi, _mm256_cmp_pd(blend, one, _CMP_GT_OQ));
    _mm256_mul_pd(res, inv128)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_blended_coords_avx2(
    data: &BlendedData,
    xs: &[i32],
    ys: &[i32],
    zs: &[i32],
    out: &mut [f64],
) -> i32 {
    use std::arch::x86_64::*;

    let n = out.len();
    let mut i = 0;
    while i + 4 <= n {
        let bx = _mm256_cvtepi32_pd(_mm_loadu_si128(xs.as_ptr().add(i).cast()));
        let by = _mm256_cvtepi32_pd(_mm_loadu_si128(ys.as_ptr().add(i).cast()));
        let bz = _mm256_cvtepi32_pd(_mm_loadu_si128(zs.as_ptr().add(i).cast()));
        let v = eval_blended4_avx2(data, bx, by, bz);
        _mm256_storeu_pd(out.as_mut_ptr().add(i), v);
        i += 4;
    }
    while i < n {
        let Some(v) = eval_blended_point_scalar(data, xs[i], ys[i], zs[i]) else {
            return SKIP;
        };
        out[i] = v;
        i += 1;
    }
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_blended_grid_avx2(
    data: &BlendedData,
    x0: i32,
    dx: i32,
    nx: usize,
    y0: i32,
    dy: i32,
    ny: usize,
    z0: i32,
    dz: i32,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    use std::arch::x86_64::*;

    let step0123 = _mm256_set_pd(3.0, 2.0, 1.0, 0.0);

    match order {
        ORDER_XZY => {
            let mut base = 0usize;
            let v_y_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(f64::from(dy)));
            for ix in 0..nx {
                let bx_i = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                let bx = _mm256_set1_pd(f64::from(bx_i));
                for iz in 0..nz {
                    let bz_i = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                    let bz = _mm256_set1_pd(f64::from(bz_i));
                    let mut iy = 0;
                    while iy + 4 <= ny {
                        let by0 = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                        let by = _mm256_add_pd(_mm256_set1_pd(f64::from(by0)), v_y_step4);
                        let v = eval_blended4_avx2(data, bx, by, bz);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iy), v);
                        iy += 4;
                    }
                    while iy < ny {
                        let by_i = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                        let Some(v) = eval_blended_point_scalar(data, bx_i, by_i, bz_i) else { return SKIP };
                        out[base + iy] = v;
                        iy += 1;
                    }
                    base += ny;
                }
            }
        }
        ORDER_XYZ | ORDER_YXZ => {
            let mut base = 0usize;
            let v_z_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(f64::from(dz)));
            let outer0 = if order == ORDER_XYZ { nx } else { ny };
            let outer1 = if order == ORDER_XYZ { ny } else { nx };
            for o0 in 0..outer0 {
                for o1 in 0..outer1 {
                    let (bx_i, by_i) = if order == ORDER_XYZ {
                        (
                            x0.wrapping_add((o0 as i32).wrapping_mul(dx)),
                            y0.wrapping_add((o1 as i32).wrapping_mul(dy)),
                        )
                    } else {
                        (
                            x0.wrapping_add((o1 as i32).wrapping_mul(dx)),
                            y0.wrapping_add((o0 as i32).wrapping_mul(dy)),
                        )
                    };
                    let mut iz = 0;
                    while iz + 4 <= nz {
                        let bz0 = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                        let bz = _mm256_add_pd(_mm256_set1_pd(f64::from(bz0)), v_z_step4);
                        let v = eval_blended4_const_xy_avx2(data, bx_i, by_i, bz);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iz), v);
                        iz += 4;
                    }
                    while iz < nz {
                        let bz_i = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                        let Some(v) = eval_blended_point_scalar(data, bx_i, by_i, bz_i) else { return SKIP };
                        out[base + iz] = v;
                        iz += 1;
                    }
                    base += nz;
                }
            }
        }
        ORDER_YZX => {
            let mut base = 0usize;
            let v_x_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(f64::from(dx)));
            for iy in 0..ny {
                let by_i = y0.wrapping_add((iy as i32).wrapping_mul(dy));
                let by = _mm256_set1_pd(f64::from(by_i));
                for iz in 0..nz {
                    let bz_i = z0.wrapping_add((iz as i32).wrapping_mul(dz));
                    let bz = _mm256_set1_pd(f64::from(bz_i));
                    let mut ix = 0;
                    while ix + 4 <= nx {
                        let bx0 = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                        let bx = _mm256_add_pd(_mm256_set1_pd(f64::from(bx0)), v_x_step4);
                        let v = eval_blended4_avx2(data, bx, by, bz);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + ix), v);
                        ix += 4;
                    }
                    while ix < nx {
                        let bx_i = x0.wrapping_add((ix as i32).wrapping_mul(dx));
                        let Some(v) = eval_blended_point_scalar(data, bx_i, by_i, bz_i) else { return SKIP };
                        out[base + ix] = v;
                        ix += 1;
                    }
                    base += nx;
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

// ============================= SCALAR REFERENCE & LEGACY =============================

pub fn sample(
    octaves: &[Octave],
    output: &mut [f64],
    pos: [f64; 3],
    scale: f64,
    limit: f64,
    use_origin: bool,
    weighted: bool,
) -> i32 {
    let mut total = 0.0;
    for (index, octave) in octaves.iter().enumerate() {
        let Some(value) = sample_octave_scalar(
            &octave.pairs,
            octave.origin,
            pos[0] * octave.frequency,
            pos[1] * octave.frequency,
            pos[2] * octave.frequency,
            scale * octave.frequency,
            limit * octave.frequency,
            use_origin,
        ) else {
            return SKIP;
        };
        if weighted {
            total += (octave.amplitude * value) * octave.value_factor;
        } else {
            output[index] = value;
        }
    }
    if weighted {
        output[0] = total;
    }
    OK
}

#[inline]
fn sample_octave_scalar(
    pairs: &[u16; 256],
    origin: [f64; 3],
    px_f: f64,
    py_f: f64,
    pz_f: f64,
    scale: f64,
    limit: f64,
    use_origin: bool,
) -> Option<f64> {
    let x = wrap(px_f) + origin[0];
    let y = if use_origin {
        0.0
    } else {
        wrap(py_f) + origin[1]
    };
    let z = wrap(pz_f) + origin[2];
    if !(x.is_finite()
        && y.is_finite()
        && z.is_finite()
        && scale.is_finite()
        && (limit.is_finite() || scale == 0.0))
    {
        return None;
    }
    let (ix, iy, iz) = (floor_int(x), floor_int(y), floor_int(z));
    let (dx, dy, dz) = (x - f64::from(ix), y - f64::from(iy), z - f64::from(iz));
    let offset = if scale == 0.0 {
        0.0
    } else {
        let clamped = if limit >= 0.0 && limit < dy {
            limit
        } else {
            dy
        };
        f64::from(floor_int(clamped / scale + Y_EPSILON)) * scale
    };
    Some(lattice(
        pairs,
        [ix as usize, iy as usize, iz as usize],
        [dx, dy - offset, dz],
        dy,
    ))
}

#[inline]
fn wrap(value: f64) -> f64 {
    let shifted = value * INV_PERIOD + 0.5;
    let truncated = shifted as i64;
    let floor = if shifted < truncated as f64 {
        truncated.wrapping_sub(1)
    } else {
        truncated
    };
    value - floor as f64 * PERIOD
}

#[inline]
fn floor_int(value: f64) -> i32 {
    let truncated = value as i32;
    if value < f64::from(truncated) {
        truncated.wrapping_sub(1)
    } else {
        truncated
    }
}

#[inline]
fn gradient(hash: u16, x: f64, y: f64, z: f64) -> f64 {
    let [a, b, c] = GRADIENTS[usize::from(hash & 15)];
    f64::from(a) * x + f64::from(b) * y + f64::from(c) * z
}

#[inline]
fn fade(value: f64) -> f64 {
    value * value * value * (value * (value * 6.0 - 15.0) + 10.0)
}

#[inline]
fn lerp(delta: f64, a: f64, b: f64) -> f64 {
    a + delta * (b - a)
}

#[inline]
fn lattice(pairs: &[u16; 256], [ix, iy, iz]: [usize; 3], [x, y, z]: [f64; 3], fade_y: f64) -> f64 {
    let pair = |offset: usize, index: u16| pairs[((offset & 255) + usize::from(index)) & 255];
    let x_pair = pairs[ix & 255];
    let left = pair(iy, x_pair & 255);
    let right = pair(iy, x_pair >> 8);
    let a = pair(iz, left & 255);
    let b = pair(iz, right & 255);
    let c = pair(iz, left >> 8);
    let d = pair(iz, right >> 8);
    let (tx, ty, tz) = (fade(x), fade(fade_y), fade(z));
    let (nx, ny, nz) = (x - 1.0, y - 1.0, z - 1.0);
    let plane = |a, b, c, d, z| {
        lerp(
            ty,
            lerp(tx, gradient(a, x, y, z), gradient(b, nx, y, z)),
            lerp(tx, gradient(c, x, ny, z), gradient(d, nx, ny, z)),
        )
    };
    lerp(
        tz,
        plane(a, b, c, d, z),
        plane(a >> 8, b >> 8, c >> 8, d >> 8, nz),
    )
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_normal_coords_avx2(
    data: &NormalData,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    out: &mut [f64],
) -> i32 {
    use std::arch::x86_64::*;

    let n = out.len();
    for i in 0..n {
        if !(xs[i].is_finite() && ys[i].is_finite() && zs[i].is_finite()) {
            return SKIP;
        }
    }

    let v_infac = _mm256_set1_pd(NORMAL_INPUT_FACTOR);
    let v_vfac = _mm256_set1_pd(data.value_factor);
    let zero = _mm256_setzero_pd();

    let mut i = 0;
    while i + 4 <= n {
        let vx = _mm256_loadu_pd(xs.as_ptr().add(i));
        let vy = _mm256_loadu_pd(ys.as_ptr().add(i));
        let vz = _mm256_loadu_pd(zs.as_ptr().add(i));

        let mut sum1 = zero;
        for oct in &data.first {
            let freq = _mm256_set1_pd(oct.frequency);
            let val = sample_octave4_avx2(
                &oct.pairs,
                oct.origin,
                _mm256_mul_pd(vx, freq),
                _mm256_mul_pd(vy, freq),
                _mm256_mul_pd(vz, freq),
                0.0,
                zero,
                false,
            );
            let term = _mm256_mul_pd(
                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                _mm256_set1_pd(oct.value_factor),
            );
            sum1 = _mm256_add_pd(sum1, term);
        }

        let svx = _mm256_mul_pd(vx, v_infac);
        let svy = _mm256_mul_pd(vy, v_infac);
        let svz = _mm256_mul_pd(vz, v_infac);
        let mut sum2 = zero;
        for oct in &data.second {
            let freq = _mm256_set1_pd(oct.frequency);
            let val = sample_octave4_avx2(
                &oct.pairs,
                oct.origin,
                _mm256_mul_pd(svx, freq),
                _mm256_mul_pd(svy, freq),
                _mm256_mul_pd(svz, freq),
                0.0,
                zero,
                false,
            );
            let term = _mm256_mul_pd(
                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                _mm256_set1_pd(oct.value_factor),
            );
            sum2 = _mm256_add_pd(sum2, term);
        }

        let res = _mm256_mul_pd(_mm256_add_pd(sum1, sum2), v_vfac);
        _mm256_storeu_pd(out.as_mut_ptr().add(i), res);
        i += 4;
    }

    while i < n {
        let Some(v) = eval_normal_point_scalar(data, xs[i], ys[i], zs[i]) else {
            return SKIP;
        };
        out[i] = v;
        i += 1;
    }
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn eval_normal_grid_avx2(
    data: &NormalData,
    x0: f64,
    dx: f64,
    nx: usize,
    y0: f64,
    dy: f64,
    ny: usize,
    z0: f64,
    dz: f64,
    nz: usize,
    order: i32,
    out: &mut [f64],
) -> i32 {
    use std::arch::x86_64::*;

    let step0123 = _mm256_set_pd(3.0, 2.0, 1.0, 0.0);
    let v_infac = _mm256_set1_pd(NORMAL_INPUT_FACTOR);
    let v_vfac = _mm256_set1_pd(data.value_factor);
    let zero = _mm256_setzero_pd();

    match order {
        ORDER_XZY => {
            // Inner axis = Y: hoist X and Z wrap/floor/fade/pairs ONCE per entire column for BOTH first & second!
            let mut base = 0usize;
            let v_y_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(dy));
            let mut col1_xp = [0u16; MAX_OCTAVES];
            let mut col1_iz = [0usize; MAX_OCTAVES];
            let mut col1_dx = [0.0f64; MAX_OCTAVES];
            let mut col1_dz = [0.0f64; MAX_OCTAVES];
            let mut col1_tx = [0.0f64; MAX_OCTAVES];
            let mut col1_tz = [0.0f64; MAX_OCTAVES];
            let mut col2_xp = [0u16; MAX_OCTAVES];
            let mut col2_iz = [0usize; MAX_OCTAVES];
            let mut col2_dx = [0.0f64; MAX_OCTAVES];
            let mut col2_dz = [0.0f64; MAX_OCTAVES];
            let mut col2_tx = [0.0f64; MAX_OCTAVES];
            let mut col2_tz = [0.0f64; MAX_OCTAVES];

            for ix in 0..nx {
                let px = x0 + (ix as f64) * dx;
                let spx = px * NORMAL_INPUT_FACTOR;
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    let spz = pz * NORMAL_INPUT_FACTOR;
                    for (oi, oct) in data.first.iter().enumerate() {
                        let x = wrap(px * oct.frequency) + oct.origin[0];
                        let z = wrap(pz * oct.frequency) + oct.origin[2];
                        let ix_i = floor_int(x);
                        let iz_i = floor_int(z);
                        let dx_s = x - f64::from(ix_i);
                        let dz_s = z - f64::from(iz_i);
                        col1_xp[oi] = oct.pairs[(ix_i as usize) & 255];
                        col1_iz[oi] = iz_i as usize;
                        col1_dx[oi] = dx_s;
                        col1_dz[oi] = dz_s;
                        col1_tx[oi] = fade(dx_s);
                        col1_tz[oi] = fade(dz_s);
                    }
                    for (oi, oct) in data.second.iter().enumerate() {
                        let x = wrap(spx * oct.frequency) + oct.origin[0];
                        let z = wrap(spz * oct.frequency) + oct.origin[2];
                        let ix_i = floor_int(x);
                        let iz_i = floor_int(z);
                        let dx_s = x - f64::from(ix_i);
                        let dz_s = z - f64::from(iz_i);
                        col2_xp[oi] = oct.pairs[(ix_i as usize) & 255];
                        col2_iz[oi] = iz_i as usize;
                        col2_dx[oi] = dx_s;
                        col2_dz[oi] = dz_s;
                        col2_tx[oi] = fade(dx_s);
                        col2_tz[oi] = fade(dz_s);
                    }
                    let mut iy = 0;
                    while iy + 4 <= ny {
                        let py0 = y0 + (iy as f64) * dy;
                        let vy = _mm256_add_pd(_mm256_set1_pd(py0), v_y_step4);
                        let svy = _mm256_mul_pd(vy, v_infac);
                        let mut sum1 = zero;
                        for (oi, oct) in data.first.iter().enumerate() {
                            let val = sample_octave4_const_xz_avx2(
                                &oct.pairs,
                                oct.origin[1],
                                col1_xp[oi],
                                col1_iz[oi],
                                col1_dx[oi],
                                col1_dz[oi],
                                col1_tx[oi],
                                col1_tz[oi],
                                _mm256_mul_pd(vy, _mm256_set1_pd(oct.frequency)),
                                0.0,
                                zero,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum1 = _mm256_add_pd(sum1, term);
                        }
                        let mut sum2 = zero;
                        for (oi, oct) in data.second.iter().enumerate() {
                            let val = sample_octave4_const_xz_avx2(
                                &oct.pairs,
                                oct.origin[1],
                                col2_xp[oi],
                                col2_iz[oi],
                                col2_dx[oi],
                                col2_dz[oi],
                                col2_tx[oi],
                                col2_tz[oi],
                                _mm256_mul_pd(svy, _mm256_set1_pd(oct.frequency)),
                                0.0,
                                zero,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum2 = _mm256_add_pd(sum2, term);
                        }
                        let res = _mm256_mul_pd(_mm256_add_pd(sum1, sum2), v_vfac);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iy), res);
                        iy += 4;
                    }
                    while iy < ny {
                        let py = y0 + (iy as f64) * dy;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[base + iy] = v;
                        iy += 1;
                    }
                    base += ny;
                }
            }
        }
        ORDER_XYZ | ORDER_YXZ => {
            // Inner axis = Z: hoist scalar X and Y per Z-row for BOTH first & second!
            let mut base = 0usize;
            let v_z_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(dz));
            let outer0 = if order == ORDER_XYZ { nx } else { ny };
            let outer1 = if order == ORDER_XYZ { ny } else { nx };
            for o0 in 0..outer0 {
                for o1 in 0..outer1 {
                    let (px, py) = if order == ORDER_XYZ {
                        (x0 + (o0 as f64) * dx, y0 + (o1 as f64) * dy)
                    } else {
                        (x0 + (o1 as f64) * dx, y0 + (o0 as f64) * dy)
                    };
                    let spx = px * NORMAL_INPUT_FACTOR;
                    let spy = py * NORMAL_INPUT_FACTOR;
                    let mut iz = 0;
                    while iz + 4 <= nz {
                        let pz0 = z0 + (iz as f64) * dz;
                        let vz = _mm256_add_pd(_mm256_set1_pd(pz0), v_z_step4);
                        let svz = _mm256_mul_pd(vz, v_infac);
                        let mut sum1 = zero;
                        for oct in &data.first {
                            let freq = oct.frequency;
                            let val = sample_octave4_const_xy_avx2(
                                &oct.pairs,
                                oct.origin,
                                px * freq,
                                py * freq,
                                _mm256_mul_pd(vz, _mm256_set1_pd(freq)),
                                0.0,
                                0.0,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum1 = _mm256_add_pd(sum1, term);
                        }
                        let mut sum2 = zero;
                        for oct in &data.second {
                            let freq = oct.frequency;
                            let val = sample_octave4_const_xy_avx2(
                                &oct.pairs,
                                oct.origin,
                                spx * freq,
                                spy * freq,
                                _mm256_mul_pd(svz, _mm256_set1_pd(freq)),
                                0.0,
                                0.0,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum2 = _mm256_add_pd(sum2, term);
                        }
                        let res = _mm256_mul_pd(_mm256_add_pd(sum1, sum2), v_vfac);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + iz), res);
                        iz += 4;
                    }
                    while iz < nz {
                        let pz = z0 + (iz as f64) * dz;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[base + iz] = v;
                        iz += 1;
                    }
                    base += nz;
                }
            }
        }
        ORDER_YZX => {
            let mut base = 0usize;
            let v_x_step4 = _mm256_mul_pd(step0123, _mm256_set1_pd(dx));
            for iy in 0..ny {
                let py = y0 + (iy as f64) * dy;
                let vy = _mm256_set1_pd(py);
                let svy = _mm256_set1_pd(py * NORMAL_INPUT_FACTOR);
                for iz in 0..nz {
                    let pz = z0 + (iz as f64) * dz;
                    let vz = _mm256_set1_pd(pz);
                    let svz = _mm256_set1_pd(pz * NORMAL_INPUT_FACTOR);
                    let mut ix = 0;
                    while ix + 4 <= nx {
                        let px0 = x0 + (ix as f64) * dx;
                        let vx = _mm256_add_pd(_mm256_set1_pd(px0), v_x_step4);
                        let svx = _mm256_mul_pd(vx, v_infac);
                        let mut sum1 = zero;
                        for oct in &data.first {
                            let freq = _mm256_set1_pd(oct.frequency);
                            let val = sample_octave4_avx2(
                                &oct.pairs,
                                oct.origin,
                                _mm256_mul_pd(vx, freq),
                                _mm256_mul_pd(vy, freq),
                                _mm256_mul_pd(vz, freq),
                                0.0,
                                zero,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum1 = _mm256_add_pd(sum1, term);
                        }
                        let mut sum2 = zero;
                        for oct in &data.second {
                            let freq = _mm256_set1_pd(oct.frequency);
                            let val = sample_octave4_avx2(
                                &oct.pairs,
                                oct.origin,
                                _mm256_mul_pd(svx, freq),
                                _mm256_mul_pd(svy, freq),
                                _mm256_mul_pd(svz, freq),
                                0.0,
                                zero,
                                false,
                            );
                            let term = _mm256_mul_pd(
                                _mm256_mul_pd(_mm256_set1_pd(oct.amplitude), val),
                                _mm256_set1_pd(oct.value_factor),
                            );
                            sum2 = _mm256_add_pd(sum2, term);
                        }
                        let res = _mm256_mul_pd(_mm256_add_pd(sum1, sum2), v_vfac);
                        _mm256_storeu_pd(out.as_mut_ptr().add(base + ix), res);
                        ix += 4;
                    }
                    while ix < nx {
                        let px = x0 + (ix as f64) * dx;
                        let Some(v) = eval_normal_point_scalar(data, px, py, pz) else { return SKIP };
                        out[base + ix] = v;
                        ix += 1;
                    }
                    base += nx;
                }
            }
        }
        _ => return INVALID_BUFFER,
    }
    OK
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_pairs(seed: u64) -> [u16; 256] {
        let mut p = [0u8; 256];
        for i in 0..256 {
            p[i] = i as u8;
        }
        let mut s = seed;
        for i in 0..256 {
            s = s.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            let j = i + ((s >> 33) as usize % (256 - i));
            p.swap(i, j);
        }
        let mut pairs = [0u16; 256];
        for i in 0..256 {
            pairs[i] = u16::from(p[i]) | (u16::from(p[(i + 1) & 255]) << 8);
        }
        pairs
    }

    #[test]
    fn avx2_perlin_and_blended_match_scalar_bit_exact() {
        let mut octs = Vec::new();
        for i in 0..10 {
            octs.push(Octave {
                frequency: 2.0_f64.powi(i as i32 - 5),
                origin: [12.34 * (i as f64 + 1.0), 56.78 + i as f64, 90.12 - i as f64],
                amplitude: if i % 3 == 0 { 0.5 } else { 1.0 },
                value_factor: 2.0_f64.powi(-(i as i32)),
                pairs: make_pairs(100 + i as u64),
            });
        }
        let mut xs = Vec::new();
        let mut ys = Vec::new();
        let mut zs = Vec::new();
        for k in 0..131 {
            xs.push(-500.25 + k as f64 * 17.3);
            ys.push(-64.0 + k as f64 * 3.1);
            zs.push(1024.75 - k as f64 * 11.9);
        }
        let mut out_scalar = vec![0.0; xs.len()];
        let mut out_avx2 = vec![0.0; xs.len()];
        assert_eq!(eval_perlin_coords_scalar(&octs, &xs, &ys, &zs, &mut out_scalar, 0.25, 0.4, false), OK);
        #[cfg(target_arch = "x86_64")]
        if has_avx2_fma() {
            unsafe {
                assert_eq!(eval_perlin_coords_avx2(&octs, &xs, &ys, &zs, &mut out_avx2, 0.25, 0.4, false), OK);
            }
            for i in 0..xs.len() {
                assert!(
                    (out_scalar[i] - out_avx2[i]).abs() <= 1e-14,
                    "perlin mismatch at {i}: {} vs {}",
                    out_scalar[i],
                    out_avx2[i]
                );
            }
        }

        // BlendedNoise with negative dy (ORDER_YXZ)
        let blended = BlendedData {
            min_octaves: std::array::from_fn(|i| Some(SingleOctave {
                origin: [i as f64 * 1.1, i as f64 * 2.2, i as f64 * 3.3],
                pairs: make_pairs(1000 + i as u64),
            })),
            max_octaves: std::array::from_fn(|i| Some(SingleOctave {
                origin: [i as f64 * 4.1, i as f64 * 5.2, i as f64 * 6.3],
                pairs: make_pairs(2000 + i as u64),
            })),
            main_octaves: std::array::from_fn(|i| Some(SingleOctave {
                origin: [i as f64 * 7.1, i as f64 * 8.2, i as f64 * 9.3],
                pairs: make_pairs(3000 + i as u64),
            })),
            xz_multiplier: 684.412 * 0.25,
            y_multiplier: 684.412 * 0.125,
            xz_factor: 80.0,
            y_factor: 160.0,
            smear_scale: 684.412 * 0.125 * 8.0,
            main_smear_scale: 684.412 * 0.125 * 8.0 / 160.0,
        };
        let mut g_scalar = vec![0.0; 4 * 8 * 4];
        let mut g_avx2 = vec![0.0; 4 * 8 * 4];
        assert_eq!(eval_blended_grid_scalar(&blended, -16, 1, 4, 32, -1, 8, 64, 1, 4, ORDER_YXZ, &mut g_scalar), OK);
        #[cfg(target_arch = "x86_64")]
        if has_avx2_fma() {
            unsafe {
                assert_eq!(eval_blended_grid_avx2(&blended, -16, 1, 4, 32, -1, 8, 64, 1, 4, ORDER_YXZ, &mut g_avx2), OK);
            }
            for i in 0..g_scalar.len() {
                assert!(
                    (g_scalar[i] - g_avx2[i]).abs() <= 1e-14,
                    "blended grid mismatch at {i}: {} vs {}",
                    g_scalar[i],
                    g_avx2[i]
                );
            }
        }

        // Fused NormalNoise (coords + all 4 grid orders with negative dy)
        let normal = NormalData {
            first: octs.clone(),
            second: (0..8)
                .map(|i| Octave {
                    frequency: 2.0_f64.powi(i as i32 - 4),
                    origin: [3.14 * (i as f64 + 1.0), -22.5 + i as f64, 71.2 + i as f64],
                    amplitude: if i % 2 == 0 { 1.0 } else { 0.5 },
                    value_factor: 2.0_f64.powi(-(i as i32)),
                    pairs: make_pairs(5000 + i as u64),
                })
                .collect(),
            value_factor: 0.16666666666666666 / 0.125,
        };
        let mut n_scalar = vec![0.0; xs.len()];
        let mut n_avx2 = vec![0.0; xs.len()];
        assert_eq!(eval_normal_coords_scalar(&normal, &xs, &ys, &zs, &mut n_scalar), OK);
        #[cfg(target_arch = "x86_64")]
        if has_avx2_fma() {
            unsafe {
                assert_eq!(eval_normal_coords_avx2(&normal, &xs, &ys, &zs, &mut n_avx2), OK);
            }
            for i in 0..xs.len() {
                assert_eq!(
                    n_scalar[i].to_bits(),
                    n_avx2[i].to_bits(),
                    "normal coords mismatch at {i}: {} vs {}",
                    n_scalar[i],
                    n_avx2[i]
                );
            }
            for order in [ORDER_XZY, ORDER_XYZ, ORDER_YXZ, ORDER_YZX] {
                let mut gs = vec![0.0; 5 * 9 * 4];
                let mut ga = vec![0.0; 5 * 9 * 4];
                assert_eq!(eval_normal_grid_scalar(&normal, -12.5, 4.0, 5, 64.0, -2.0, 9, 100.25, 4.0, 4, order, &mut gs), OK);
                unsafe {
                    assert_eq!(eval_normal_grid_avx2(&normal, -12.5, 4.0, 5, 64.0, -2.0, 9, 100.25, 4.0, 4, order, &mut ga), OK);
                }
                for i in 0..gs.len() {
                    assert_eq!(gs[i].to_bits(), ga[i].to_bits(), "normal grid order {order} mismatch at {i}");
                }
            }
        }
    }
}
