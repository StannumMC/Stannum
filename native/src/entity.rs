use crate::{INVALID_BUFFER, OK, POOL_FULL, SKIP, SKIP_BATCH, has_avx2_fma};
use std::ptr;
use std::sync::{OnceLock, RwLock};

pub const STRIDE_56: usize = 56;
pub const STRIDE_36: usize = 36;
pub const STRIDE_20: usize = 20;
pub const DRAW_CMD_BYTES: usize = 128;

pub const FORMAT_IRIS_56: i32 = 0;
pub const FORMAT_IRIS_56_FOIL_20: i32 = 1;
pub const FORMAT_VANILLA_36: i32 = 2;
pub const FORMAT_VANILLA_36_FOIL_20: i32 = 3;
pub const FLAG_JOML_FMA: i32 = 1 << 8;

const BLOB_MAGIC: u32 = 0x474D_514C; // 'LQMG'
const BLOB_VERSION: u32 = 1;
const CHUNK_SHARED_CUBE: u32 = 1;
const CHUNK_EXPANDED_QUADS: u32 = 2;

const MAX_ARENA_HANDLES: usize = 65_536;
const DEFAULT_MAX_ARENA_BYTES: usize = 64 * 1024 * 1024;
const CORNERS_LEGACY: usize = 9;
const FACE_FLOATS_LEGACY: usize = 12;
const FIXED_FLOATS_LEGACY: usize = 1 + CORNERS_LEGACY * 3;

#[derive(Clone, Copy)]
pub struct Layout {
    pub color: u32,
    pub overlay: u32,
    pub light: u32,
    pub entity_ids: u32,
    pub item: i16,
}

#[repr(C, align(32))]
#[derive(Clone)]
struct BakedSharedCube {
    cx: [f32; 8],
    cy: [f32; 8],
    cz: [f32; 8],
    idx0: [i32; 8],
    idx1: [i32; 8],
    idx2: [i32; 8],
    idx3: [i32; 8],
    nx: [f32; 8],
    ny: [f32; 8],
    nz: [f32; 8],
    u0: [f32; 8],
    v0: [f32; 8],
    u1: [f32; 8],
    v1: [f32; 8],
    u2: [f32; 8],
    v2: [f32; 8],
    u3: [f32; 8],
    v3: [f32; 8],
    mid_u: [f32; 8],
    mid_v: [f32; 8],
    du1: [f32; 8],
    dv1: [f32; 8],
    du2: [f32; 8],
    dv2: [f32; 8],
    uv_factor: [f32; 8],
    c8: [f32; 3],
    corner_count: u8,
    face_count: u8,
}

#[repr(C, align(32))]
#[derive(Clone)]
struct BakedExpandedBlock {
    x0: [f32; 8],
    y0: [f32; 8],
    z0: [f32; 8],
    x1: [f32; 8],
    y1: [f32; 8],
    z1: [f32; 8],
    x2: [f32; 8],
    y2: [f32; 8],
    z2: [f32; 8],
    x3: [f32; 8],
    y3: [f32; 8],
    z3: [f32; 8],
    nx: [f32; 8],
    ny: [f32; 8],
    nz: [f32; 8],
    u0: [f32; 8],
    v0: [f32; 8],
    u1: [f32; 8],
    v1: [f32; 8],
    u2: [f32; 8],
    v2: [f32; 8],
    u3: [f32; 8],
    v3: [f32; 8],
    mid_u: [f32; 8],
    mid_v: [f32; 8],
    du1: [f32; 8],
    dv1: [f32; 8],
    du2: [f32; 8],
    dv2: [f32; 8],
    uv_factor: [f32; 8],
    quad_count: u8,
}

enum BakedChunk {
    Shared(BakedSharedCube),
    Expanded(BakedExpandedBlock),
}

struct BakedGeometry {
    chunks: Vec<BakedChunk>,
    total_vertices: usize,
    approx_bytes: usize,
}

struct ArenaSlot {
    generation: u32,
    entry: Option<BakedGeometry>,
}

struct ArenaTable {
    slots: Vec<ArenaSlot>,
    free_list: Vec<u32>,
    total_bytes: usize,
    max_bytes: usize,
}

impl ArenaTable {
    fn new() -> Self {
        Self {
            slots: Vec::with_capacity(256),
            free_list: Vec::new(),
            total_bytes: 0,
            max_bytes: DEFAULT_MAX_ARENA_BYTES,
        }
    }

    fn alloc(&mut self, geom: BakedGeometry) -> Result<i64, i32> {
        if self.total_bytes.saturating_add(geom.approx_bytes) > self.max_bytes {
            return Err(POOL_FULL);
        }
        let approx_bytes = geom.approx_bytes;
        if let Some(idx) = self.free_list.pop() {
            let slot = &mut self.slots[idx as usize];
            slot.generation = slot.generation.wrapping_add(1).max(1);
            slot.entry = Some(geom);
            self.total_bytes += approx_bytes;
            return Ok(encode_handle(idx, slot.generation));
        }
        if self.slots.len() >= MAX_ARENA_HANDLES {
            return Err(POOL_FULL);
        }
        let idx = self.slots.len() as u32;
        self.slots.push(ArenaSlot {
            generation: 1,
            entry: Some(geom),
        });
        self.total_bytes += approx_bytes;
        Ok(encode_handle(idx, 1))
    }

    fn get(&self, handle: i64) -> Option<&BakedGeometry> {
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
        if let Some(geom) = slot.entry.take() {
            self.total_bytes = self.total_bytes.saturating_sub(geom.approx_bytes);
        }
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

static ARENA: OnceLock<RwLock<ArenaTable>> = OnceLock::new();

fn arena() -> &'static RwLock<ArenaTable> {
    ARENA.get_or_init(|| RwLock::new(ArenaTable::new()))
}

struct BlobCursor<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> BlobCursor<'a> {
    fn new(data: &'a [u8]) -> Self {
        Self { data, pos: 0 }
    }

    fn read_u32(&mut self) -> Option<u32> {
        let end = self.pos.checked_add(4)?;
        let bytes: [u8; 4] = self.data.get(self.pos..end)?.try_into().ok()?;
        self.pos = end;
        Some(u32::from_le_bytes(bytes))
    }

    fn read_f32(&mut self) -> Option<f32> {
        Some(f32::from_bits(self.read_u32()?))
    }
}

fn parse_blob(blob: &[u8]) -> Option<BakedGeometry> {
    let mut cur = BlobCursor::new(blob);
    let magic = cur.read_u32()?;
    let version = cur.read_u32()?;
    let chunk_count = cur.read_u32()? as usize;
    let declared_vertices = cur.read_u32()? as usize;
    if magic != BLOB_MAGIC || version != BLOB_VERSION || chunk_count == 0 || chunk_count > 65_536 {
        return None;
    }
    let mut chunks = Vec::with_capacity(chunk_count);
    let mut total_vertices = 0usize;
    let mut approx_bytes = size_of::<BakedGeometry>();

    for _ in 0..chunk_count {
        let kind = cur.read_u32()?;
        match kind {
            CHUNK_SHARED_CUBE => {
                let corner_count = cur.read_u32()? as usize;
                let face_count = cur.read_u32()? as usize;
                if !(1..=9).contains(&corner_count) || !(1..=6).contains(&face_count) {
                    return None;
                }
                let mut cube = BakedSharedCube {
                    cx: [0.0; 8],
                    cy: [0.0; 8],
                    cz: [0.0; 8],
                    c8: [0.0; 3],
                    corner_count: corner_count as u8,
                    face_count: face_count as u8,
                    idx0: [0; 8],
                    idx1: [0; 8],
                    idx2: [0; 8],
                    idx3: [0; 8],
                    nx: [0.0; 8],
                    ny: [0.0; 8],
                    nz: [0.0; 8],
                    u0: [0.0; 8],
                    v0: [0.0; 8],
                    u1: [0.0; 8],
                    v1: [0.0; 8],
                    u2: [0.0; 8],
                    v2: [0.0; 8],
                    u3: [0.0; 8],
                    v3: [0.0; 8],
                    mid_u: [0.0; 8],
                    mid_v: [0.0; 8],
                    du1: [0.0; 8],
                    dv1: [0.0; 8],
                    du2: [0.0; 8],
                    dv2: [0.0; 8],
                    uv_factor: [1.0; 8],
                };
                for c in 0..corner_count {
                    let x = cur.read_f32()?;
                    let y = cur.read_f32()?;
                    let z = cur.read_f32()?;
                    if !(x.is_finite() && y.is_finite() && z.is_finite()) {
                        return None;
                    }
                    if c < 8 {
                        cube.cx[c] = x;
                        cube.cy[c] = y;
                        cube.cz[c] = z;
                    } else {
                        cube.c8 = [x, y, z];
                    }
                }
                for f in 0..face_count {
                    let nx = cur.read_f32()?;
                    let ny = cur.read_f32()?;
                    let nz = cur.read_f32()?;
                    let packed = cur.read_u32()?;
                    let u0 = cur.read_f32()?;
                    let v0 = cur.read_f32()?;
                    let u1 = cur.read_f32()?;
                    let v1 = cur.read_f32()?;
                    let u2 = cur.read_f32()?;
                    let v2 = cur.read_f32()?;
                    let u3 = cur.read_f32()?;
                    let v3 = cur.read_f32()?;
                    if !(nx.is_finite()
                        && ny.is_finite()
                        && nz.is_finite()
                        && u0.is_finite()
                        && v0.is_finite()
                        && u1.is_finite()
                        && v1.is_finite()
                        && u2.is_finite()
                        && v2.is_finite()
                        && u3.is_finite()
                        && v3.is_finite())
                    {
                        return None;
                    }
                    let c0 = (packed & 15) as usize;
                    let c1 = ((packed >> 4) & 15) as usize;
                    let c2 = ((packed >> 8) & 15) as usize;
                    let c3 = ((packed >> 12) & 15) as usize;
                    if c0 >= corner_count
                        || c1 >= corner_count
                        || c2 >= corner_count
                        || c3 >= corner_count
                    {
                        return None;
                    }
                    cube.idx0[f] = c0 as i32;
                    cube.idx1[f] = c1 as i32;
                    cube.idx2[f] = c2 as i32;
                    cube.idx3[f] = c3 as i32;
                    cube.nx[f] = nx;
                    cube.ny[f] = ny;
                    cube.nz[f] = nz;
                    cube.u0[f] = u0;
                    cube.v0[f] = v0;
                    cube.u1[f] = u1;
                    cube.v1[f] = v1;
                    cube.u2[f] = u2;
                    cube.v2[f] = v2;
                    cube.u3[f] = u3;
                    cube.v3[f] = v3;
                    cube.mid_u[f] = ((((0.0_f32 + u0) + u1) + u2) + u3) / 4.0;
                    cube.mid_v[f] = ((((0.0_f32 + v0) + v1) + v2) + v3) / 4.0;
                    let du1 = u1 - u0;
                    let dv1 = v1 - v0;
                    let du2 = u2 - u0;
                    let dv2 = v2 - v0;
                    let denom = du1 * dv2 - du2 * dv1;
                    cube.du1[f] = du1;
                    cube.dv1[f] = dv1;
                    cube.du2[f] = du2;
                    cube.dv2[f] = dv2;
                    cube.uv_factor[f] = if denom == 0.0 { 1.0 } else { 1.0 / denom };
                }
                total_vertices = total_vertices.checked_add(face_count * 4)?;
                approx_bytes += size_of::<BakedChunk>();
                chunks.push(BakedChunk::Shared(cube));
            }
            CHUNK_EXPANDED_QUADS => {
                let quad_count = cur.read_u32()? as usize;
                if quad_count == 0 || quad_count > 16_384 {
                    return None;
                }
                let mut remaining = quad_count;
                while remaining > 0 {
                    let take = remaining.min(8);
                    let mut block = BakedExpandedBlock {
                        quad_count: take as u8,
                        x0: [0.0; 8],
                        y0: [0.0; 8],
                        z0: [0.0; 8],
                        x1: [0.0; 8],
                        y1: [0.0; 8],
                        z1: [0.0; 8],
                        x2: [0.0; 8],
                        y2: [0.0; 8],
                        z2: [0.0; 8],
                        x3: [0.0; 8],
                        y3: [0.0; 8],
                        z3: [0.0; 8],
                        nx: [0.0; 8],
                        ny: [0.0; 8],
                        nz: [0.0; 8],
                        u0: [0.0; 8],
                        v0: [0.0; 8],
                        u1: [0.0; 8],
                        v1: [0.0; 8],
                        u2: [0.0; 8],
                        v2: [0.0; 8],
                        u3: [0.0; 8],
                        v3: [0.0; 8],
                        mid_u: [0.0; 8],
                        mid_v: [0.0; 8],
                        du1: [0.0; 8],
                        dv1: [0.0; 8],
                        du2: [0.0; 8],
                        dv2: [0.0; 8],
                        uv_factor: [1.0; 8],
                    };
                    for q in 0..take {
                        let nx = cur.read_f32()?;
                        let ny = cur.read_f32()?;
                        let nz = cur.read_f32()?;
                        let x0 = cur.read_f32()?;
                        let y0 = cur.read_f32()?;
                        let z0 = cur.read_f32()?;
                        let u0 = cur.read_f32()?;
                        let v0 = cur.read_f32()?;
                        let x1 = cur.read_f32()?;
                        let y1 = cur.read_f32()?;
                        let z1 = cur.read_f32()?;
                        let u1 = cur.read_f32()?;
                        let v1 = cur.read_f32()?;
                        let x2 = cur.read_f32()?;
                        let y2 = cur.read_f32()?;
                        let z2 = cur.read_f32()?;
                        let u2 = cur.read_f32()?;
                        let v2 = cur.read_f32()?;
                        let x3 = cur.read_f32()?;
                        let y3 = cur.read_f32()?;
                        let z3 = cur.read_f32()?;
                        let u3 = cur.read_f32()?;
                        let v3 = cur.read_f32()?;
                        let vals = [
                            nx, ny, nz, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2,
                            x3, y3, z3, u3, v3,
                        ];
                        if !vals.iter().all(|v| v.is_finite()) {
                            return None;
                        }
                        block.nx[q] = nx;
                        block.ny[q] = ny;
                        block.nz[q] = nz;
                        block.x0[q] = x0;
                        block.y0[q] = y0;
                        block.z0[q] = z0;
                        block.u0[q] = u0;
                        block.v0[q] = v0;
                        block.x1[q] = x1;
                        block.y1[q] = y1;
                        block.z1[q] = z1;
                        block.u1[q] = u1;
                        block.v1[q] = v1;
                        block.x2[q] = x2;
                        block.y2[q] = y2;
                        block.z2[q] = z2;
                        block.u2[q] = u2;
                        block.v2[q] = v2;
                        block.x3[q] = x3;
                        block.y3[q] = y3;
                        block.z3[q] = z3;
                        block.u3[q] = u3;
                        block.v3[q] = v3;
                        block.mid_u[q] = ((((0.0_f32 + u0) + u1) + u2) + u3) / 4.0;
                        block.mid_v[q] = ((((0.0_f32 + v0) + v1) + v2) + v3) / 4.0;
                        let du1 = u1 - u0;
                        let dv1 = v1 - v0;
                        let du2 = u2 - u0;
                        let dv2 = v2 - v0;
                        let denom = du1 * dv2 - du2 * dv1;
                        block.du1[q] = du1;
                        block.dv1[q] = dv1;
                        block.du2[q] = du2;
                        block.dv2[q] = dv2;
                        block.uv_factor[q] = if denom == 0.0 { 1.0 } else { 1.0 / denom };
                    }
                    total_vertices = total_vertices.checked_add(take * 4)?;
                    approx_bytes += size_of::<BakedChunk>();
                    chunks.push(BakedChunk::Expanded(block));
                    remaining -= take;
                }
            }
            _ => return None,
        }
    }

    if total_vertices == 0 || total_vertices != declared_vertices {
        return None;
    }

    Some(BakedGeometry {
        chunks,
        total_vertices,
        approx_bytes,
    })
}

pub fn alloc_geometry(blob: &[u8]) -> i64 {
    let Some(geom) = parse_blob(blob) else {
        return INVALID_BUFFER as i64;
    };
    let Ok(mut table) = arena().write() else {
        return INVALID_BUFFER as i64;
    };
    match table.alloc(geom) {
        Ok(handle) => handle,
        Err(code) => code as i64,
    }
}

pub fn free_geometry(handle: i64) -> i32 {
    let Ok(mut table) = arena().write() else {
        return INVALID_BUFFER;
    };
    if table.free(handle) { OK } else { SKIP }
}

pub fn geometry_vertices(handle: i64) -> i32 {
    let Ok(table) = arena().read() else {
        return INVALID_BUFFER;
    };
    match table.get(handle) {
        Some(g) => g.total_vertices as i32,
        None => INVALID_BUFFER,
    }
}

pub unsafe fn write_part(
    handle: i64,
    pos_mat: &[f32; 12],
    norm_mat: &[f32; 9],
    out_ptr: *mut u8,
    out_cap_bytes: usize,
    foil_ptr: *mut u8,
    foil_cap_bytes: usize,
    layout: Layout,
    format_flags: i32,
) -> i32 {
    let format = format_flags & 0xFF;
    let fused = (format_flags & FLAG_JOML_FMA) != 0;
    let (stride, wants_foil) = match format {
        FORMAT_IRIS_56 => (STRIDE_56, false),
        FORMAT_IRIS_56_FOIL_20 => (STRIDE_56, true),
        FORMAT_VANILLA_36 => (STRIDE_36, false),
        FORMAT_VANILLA_36_FOIL_20 => (STRIDE_36, true),
        _ => return INVALID_BUFFER,
    };
    if out_ptr.is_null() || (wants_foil && foil_ptr.is_null()) {
        return INVALID_BUFFER;
    }
    if !pos_mat.iter().all(|v| v.is_finite()) {
        return SKIP;
    }
    if (format == FORMAT_VANILLA_36 || format == FORMAT_VANILLA_36_FOIL_20)
        && !norm_mat.iter().all(|v| v.is_finite())
    {
        return SKIP;
    }
    let Ok(table) = arena().read() else {
        return INVALID_BUFFER;
    };
    let Some(geom) = table.get(handle) else {
        return INVALID_BUFFER;
    };
    let out_needed = match geom.total_vertices.checked_mul(stride) {
        Some(n) => n,
        None => return INVALID_BUFFER,
    };
    if out_cap_bytes < out_needed {
        return INVALID_BUFFER;
    }
    if wants_foil {
        let foil_needed = match geom.total_vertices.checked_mul(STRIDE_20) {
            Some(n) => n,
            None => return INVALID_BUFFER,
        };
        if foil_cap_bytes < foil_needed {
            return INVALID_BUFFER;
        }
    }
    let foil = if wants_foil { foil_ptr } else { ptr::null_mut() };
    unsafe { emit_geometry(geom, pos_mat, norm_mat, out_ptr, foil, layout, format, fused) }
}

pub unsafe fn write_batch(
    cmds: &[u8],
    cmd_count: usize,
    out_ptr: *mut u8,
    out_cap_bytes: usize,
    foil_ptr: *mut u8,
    foil_cap_bytes: usize,
    format_flags: i32,
) -> i32 {
    let format = format_flags & 0xFF;
    let fused = (format_flags & FLAG_JOML_FMA) != 0;
    let (stride, wants_foil) = match format {
        FORMAT_IRIS_56 => (STRIDE_56, false),
        FORMAT_IRIS_56_FOIL_20 => (STRIDE_56, true),
        FORMAT_VANILLA_36 => (STRIDE_36, false),
        FORMAT_VANILLA_36_FOIL_20 => (STRIDE_36, true),
        _ => return INVALID_BUFFER,
    };
    if out_ptr.is_null() || (wants_foil && foil_ptr.is_null()) || cmds.len() < cmd_count * DRAW_CMD_BYTES {
        return INVALID_BUFFER;
    }
    let Ok(table) = arena().read() else {
        return INVALID_BUFFER;
    };
    let max_out_verts = out_cap_bytes / stride;
    let max_foil_verts = if wants_foil {
        foil_cap_bytes / STRIDE_20
    } else {
        usize::MAX
    };
    let max_verts = max_out_verts.min(max_foil_verts);

    let mut cursor_verts = 0usize;
    let mut total_written = 0usize;

    for i in 0..cmd_count {
        let base = i * DRAW_CMD_BYTES;
        let cmd = &cmds[base..base + DRAW_CMD_BYTES];
        let handle = i64::from_le_bytes(cmd[0..8].try_into().unwrap());
        let Some(geom) = table.get(handle) else {
            return INVALID_BUFFER;
        };
        let vertex_offset_raw = i32::from_le_bytes(cmd[112..116].try_into().unwrap());
        let start_vert = if vertex_offset_raw < 0 {
            cursor_verts
        } else {
            vertex_offset_raw as usize
        };
        let Some(end_vert) = start_vert.checked_add(geom.total_vertices) else {
            return INVALID_BUFFER;
        };
        if end_vert > max_verts {
            return INVALID_BUFFER;
        }
        let mut pos_mat = [0.0f32; 12];
        for m in 0..12 {
            let off = 8 + m * 4;
            let v = f32::from_le_bytes(cmd[off..off + 4].try_into().unwrap());
            if !v.is_finite() {
                return SKIP_BATCH;
            }
            pos_mat[m] = v;
        }
        let mut norm_mat = [0.0f32; 9];
        if format == FORMAT_VANILLA_36 || format == FORMAT_VANILLA_36_FOIL_20 {
            for m in 0..9 {
                let off = 56 + m * 4;
                let v = f32::from_le_bytes(cmd[off..off + 4].try_into().unwrap());
                if !v.is_finite() {
                    return SKIP_BATCH;
                }
                norm_mat[m] = v;
            }
        }
        let layout = Layout {
            color: u32::from_le_bytes(cmd[92..96].try_into().unwrap()),
            overlay: u32::from_le_bytes(cmd[96..100].try_into().unwrap()),
            light: u32::from_le_bytes(cmd[100..104].try_into().unwrap()),
            entity_ids: u32::from_le_bytes(cmd[104..108].try_into().unwrap()),
            item: i16::from_le_bytes(cmd[108..110].try_into().unwrap()),
        };
        let dst = unsafe { out_ptr.add(start_vert * stride) };
        let foil = if wants_foil {
            unsafe { foil_ptr.add(start_vert * STRIDE_20) }
        } else {
            ptr::null_mut()
        };
        let status =
            unsafe { emit_geometry(geom, &pos_mat, &norm_mat, dst, foil, layout, format, fused) };
        if status != OK {
            return if status == SKIP { SKIP_BATCH } else { status };
        }
        cursor_verts = end_vert;
        total_written += geom.total_vertices;
    }
    total_written as i32
}

#[inline]
unsafe fn emit_geometry(
    geom: &BakedGeometry,
    pos_mat: &[f32; 12],
    norm_mat: &[f32; 9],
    out_ptr: *mut u8,
    foil_ptr: *mut u8,
    layout: Layout,
    format: i32,
    fused: bool,
) -> i32 {
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            if fused {
                emit_geometry_avx2::<true>(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format)
            } else {
                emit_geometry_avx2::<false>(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format)
            }
        };
    }
    unsafe {
        if fused {
            #[cfg(target_arch = "x86_64")]
            if std::arch::is_x86_feature_detected!("fma") {
                return emit_geometry_scalar_fma(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format);
            }
            emit_geometry_scalar::<false>(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format)
        } else {
            emit_geometry_scalar::<false>(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format)
        }
    }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "fma")]
unsafe fn emit_geometry_scalar_fma(
    geom: &BakedGeometry,
    pos_mat: &[f32; 12],
    norm_mat: &[f32; 9],
    out_ptr: *mut u8,
    foil_ptr: *mut u8,
    layout: Layout,
    format: i32,
) -> i32 {
    unsafe { emit_geometry_scalar::<true>(geom, pos_mat, norm_mat, out_ptr, foil_ptr, layout, format) }
}

// ============================= AVX2 + FMA f32x8 KERNEL =============================

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn emit_geometry_avx2<const FUSED: bool>(
    geom: &BakedGeometry,
    pos_mat: &[f32; 12],
    norm_mat: &[f32; 9],
    out_ptr: *mut u8,
    foil_ptr: *mut u8,
    layout: Layout,
    format: i32,
) -> i32 {
    use std::arch::x86_64::*;

    let m00 = _mm256_set1_ps(pos_mat[0]);
    let m10 = _mm256_set1_ps(pos_mat[1]);
    let m20 = _mm256_set1_ps(pos_mat[2]);
    let m30 = _mm256_set1_ps(pos_mat[3]);
    let m01 = _mm256_set1_ps(pos_mat[4]);
    let m11 = _mm256_set1_ps(pos_mat[5]);
    let m21 = _mm256_set1_ps(pos_mat[6]);
    let m31 = _mm256_set1_ps(pos_mat[7]);
    let m02 = _mm256_set1_ps(pos_mat[8]);
    let m12 = _mm256_set1_ps(pos_mat[9]);
    let m22 = _mm256_set1_ps(pos_mat[10]);
    let m32 = _mm256_set1_ps(pos_mat[11]);

    let is_vanilla = format == FORMAT_VANILLA_36 || format == FORMAT_VANILLA_36_FOIL_20;
    let stride = if is_vanilla { STRIDE_36 } else { STRIDE_56 };

    let n00 = _mm256_set1_ps(norm_mat[0]);
    let n10 = _mm256_set1_ps(norm_mat[1]);
    let n20 = _mm256_set1_ps(norm_mat[2]);
    let n01 = _mm256_set1_ps(norm_mat[3]);
    let n11 = _mm256_set1_ps(norm_mat[4]);
    let n21 = _mm256_set1_ps(norm_mat[5]);
    let n02 = _mm256_set1_ps(norm_mat[6]);
    let n12 = _mm256_set1_ps(norm_mat[7]);
    let n22 = _mm256_set1_ps(norm_mat[8]);

    let mut written = 0usize;

    for chunk in &geom.chunks {
        match chunk {
            BakedChunk::Shared(cube) => {
                let vx = _mm256_loadu_ps(cube.cx.as_ptr());
                let vy = _mm256_loadu_ps(cube.cy.as_ptr());
                let vz = _mm256_loadu_ps(cube.cz.as_ptr());

                let (vtx, vty, vtz) = transform8_avx2::<FUSED>(
                    vx, vy, vz, m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                );

                // Gather all 4 corner coordinates for faces 0..face_count.
                let (ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz) = if cube.corner_count <= 8 {
                    let i0 = _mm256_loadu_si256(cube.idx0.as_ptr().cast());
                    let i1 = _mm256_loadu_si256(cube.idx1.as_ptr().cast());
                    let i2 = _mm256_loadu_si256(cube.idx2.as_ptr().cast());
                    let i3 = _mm256_loadu_si256(cube.idx3.as_ptr().cast());
                    (
                        _mm256_permutevar8x32_ps(vtx, i0),
                        _mm256_permutevar8x32_ps(vty, i0),
                        _mm256_permutevar8x32_ps(vtz, i0),
                        _mm256_permutevar8x32_ps(vtx, i1),
                        _mm256_permutevar8x32_ps(vty, i1),
                        _mm256_permutevar8x32_ps(vtz, i1),
                        _mm256_permutevar8x32_ps(vtx, i2),
                        _mm256_permutevar8x32_ps(vty, i2),
                        _mm256_permutevar8x32_ps(vtz, i2),
                        _mm256_permutevar8x32_ps(vtx, i3),
                        _mm256_permutevar8x32_ps(vty, i3),
                        _mm256_permutevar8x32_ps(vtz, i3),
                    )
                } else {
                    let mut tx_arr = [0.0f32; 9];
                    let mut ty_arr = [0.0f32; 9];
                    let mut tz_arr = [0.0f32; 9];
                    _mm256_storeu_ps(tx_arr.as_mut_ptr(), vtx);
                    _mm256_storeu_ps(ty_arr.as_mut_ptr(), vty);
                    _mm256_storeu_ps(tz_arr.as_mut_ptr(), vtz);
                    let c8t = transform_scalar::<FUSED>(pos_mat, &cube.c8);
                    tx_arr[8] = c8t[0];
                    ty_arr[8] = c8t[1];
                    tz_arr[8] = c8t[2];
                    let mut axa = [0.0f32; 8];
                    let mut aya = [0.0f32; 8];
                    let mut aza = [0.0f32; 8];
                    let mut bxa = [0.0f32; 8];
                    let mut bya = [0.0f32; 8];
                    let mut bza = [0.0f32; 8];
                    let mut cxa = [0.0f32; 8];
                    let mut cya = [0.0f32; 8];
                    let mut cza = [0.0f32; 8];
                    let mut dxa = [0.0f32; 8];
                    let mut dya = [0.0f32; 8];
                    let mut dza = [0.0f32; 8];
                    for f in 0..cube.face_count as usize {
                        let k0 = cube.idx0[f] as usize;
                        let k1 = cube.idx1[f] as usize;
                        let k2 = cube.idx2[f] as usize;
                        let k3 = cube.idx3[f] as usize;
                        axa[f] = tx_arr[k0];
                        aya[f] = ty_arr[k0];
                        aza[f] = tz_arr[k0];
                        bxa[f] = tx_arr[k1];
                        bya[f] = ty_arr[k1];
                        bza[f] = tz_arr[k1];
                        cxa[f] = tx_arr[k2];
                        cya[f] = ty_arr[k2];
                        cza[f] = tz_arr[k2];
                        dxa[f] = tx_arr[k3];
                        dya[f] = ty_arr[k3];
                        dza[f] = tz_arr[k3];
                    }
                    (
                        _mm256_loadu_ps(axa.as_ptr()),
                        _mm256_loadu_ps(aya.as_ptr()),
                        _mm256_loadu_ps(aza.as_ptr()),
                        _mm256_loadu_ps(bxa.as_ptr()),
                        _mm256_loadu_ps(bya.as_ptr()),
                        _mm256_loadu_ps(bza.as_ptr()),
                        _mm256_loadu_ps(cxa.as_ptr()),
                        _mm256_loadu_ps(cya.as_ptr()),
                        _mm256_loadu_ps(cza.as_ptr()),
                        _mm256_loadu_ps(dxa.as_ptr()),
                        _mm256_loadu_ps(dya.as_ptr()),
                        _mm256_loadu_ps(dza.as_ptr()),
                    )
                };

                let mut ax_s = [0.0f32; 8];
                let mut ay_s = [0.0f32; 8];
                let mut az_s = [0.0f32; 8];
                let mut bx_s = [0.0f32; 8];
                let mut by_s = [0.0f32; 8];
                let mut bz_s = [0.0f32; 8];
                let mut cx_s = [0.0f32; 8];
                let mut cy_s = [0.0f32; 8];
                let mut cz_s = [0.0f32; 8];
                let mut dx_s = [0.0f32; 8];
                let mut dy_s = [0.0f32; 8];
                let mut dz_s = [0.0f32; 8];
                _mm256_storeu_ps(ax_s.as_mut_ptr(), ax);
                _mm256_storeu_ps(ay_s.as_mut_ptr(), ay);
                _mm256_storeu_ps(az_s.as_mut_ptr(), az);
                _mm256_storeu_ps(bx_s.as_mut_ptr(), bx);
                _mm256_storeu_ps(by_s.as_mut_ptr(), by);
                _mm256_storeu_ps(bz_s.as_mut_ptr(), bz);
                _mm256_storeu_ps(cx_s.as_mut_ptr(), cx);
                _mm256_storeu_ps(cy_s.as_mut_ptr(), cy);
                _mm256_storeu_ps(cz_s.as_mut_ptr(), cz);
                _mm256_storeu_ps(dx_s.as_mut_ptr(), dx);
                _mm256_storeu_ps(dy_s.as_mut_ptr(), dy);
                _mm256_storeu_ps(dz_s.as_mut_ptr(), dz);

                let face_count = cube.face_count as usize;
                if is_vanilla {
                    let vnx = _mm256_loadu_ps(cube.nx.as_ptr());
                    let vny = _mm256_loadu_ps(cube.ny.as_ptr());
                    let vnz = _mm256_loadu_ps(cube.nz.as_ptr());
                    let normals = transform_pack_vanilla_normals8_avx2::<FUSED>(
                        vnx, vny, vnz, n00, n10, n20, n01, n11, n21, n02, n12, n22,
                    );
                    for f in 0..face_count {
                        let dst = out_ptr.add(written * stride);
                        let foil = if foil_ptr.is_null() {
                            ptr::null_mut()
                        } else {
                            foil_ptr.add(written * STRIDE_20)
                        };
                        write_quad_36(
                            dst,
                            foil,
                            [
                                [ax_s[f], ay_s[f], az_s[f], cube.u0[f], cube.v0[f]],
                                [bx_s[f], by_s[f], bz_s[f], cube.u1[f], cube.v1[f]],
                                [cx_s[f], cy_s[f], cz_s[f], cube.u2[f], cube.v2[f]],
                                [dx_s[f], dy_s[f], dz_s[f], cube.u3[f], cube.v3[f]],
                            ],
                            layout,
                            normals[f],
                        );
                        written += 4;
                    }
                } else {
                    let du1 = _mm256_loadu_ps(cube.du1.as_ptr());
                    let dv1 = _mm256_loadu_ps(cube.dv1.as_ptr());
                    let du2 = _mm256_loadu_ps(cube.du2.as_ptr());
                    let dv2 = _mm256_loadu_ps(cube.dv2.as_ptr());
                    let fac = _mm256_loadu_ps(cube.uv_factor.as_ptr());
                    let (normals, tangents) = compute_quad_normals_tangents8_avx2(
                        ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, du1, dv1, du2, dv2, fac,
                    );
                    for f in 0..face_count {
                        let dst = out_ptr.add(written * stride);
                        let foil = if foil_ptr.is_null() {
                            ptr::null_mut()
                        } else {
                            foil_ptr.add(written * STRIDE_20)
                        };
                        write_quad_56(
                            dst,
                            foil,
                            [
                                [ax_s[f], ay_s[f], az_s[f], cube.u0[f], cube.v0[f]],
                                [bx_s[f], by_s[f], bz_s[f], cube.u1[f], cube.v1[f]],
                                [cx_s[f], cy_s[f], cz_s[f], cube.u2[f], cube.v2[f]],
                                [dx_s[f], dy_s[f], dz_s[f], cube.u3[f], cube.v3[f]],
                            ],
                            layout,
                            normals[f],
                            tangents[f],
                            cube.mid_u[f],
                            cube.mid_v[f],
                        );
                        written += 4;
                    }
                }
            }
            BakedChunk::Expanded(block) => {
                let (ax, ay, az) = transform8_avx2::<FUSED>(
                    _mm256_loadu_ps(block.x0.as_ptr()),
                    _mm256_loadu_ps(block.y0.as_ptr()),
                    _mm256_loadu_ps(block.z0.as_ptr()),
                    m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                );
                let (bx, by, bz) = transform8_avx2::<FUSED>(
                    _mm256_loadu_ps(block.x1.as_ptr()),
                    _mm256_loadu_ps(block.y1.as_ptr()),
                    _mm256_loadu_ps(block.z1.as_ptr()),
                    m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                );
                let (cx, cy, cz) = transform8_avx2::<FUSED>(
                    _mm256_loadu_ps(block.x2.as_ptr()),
                    _mm256_loadu_ps(block.y2.as_ptr()),
                    _mm256_loadu_ps(block.z2.as_ptr()),
                    m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                );
                let (dx, dy, dz) = transform8_avx2::<FUSED>(
                    _mm256_loadu_ps(block.x3.as_ptr()),
                    _mm256_loadu_ps(block.y3.as_ptr()),
                    _mm256_loadu_ps(block.z3.as_ptr()),
                    m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                );

                let mut ax_s = [0.0f32; 8];
                let mut ay_s = [0.0f32; 8];
                let mut az_s = [0.0f32; 8];
                let mut bx_s = [0.0f32; 8];
                let mut by_s = [0.0f32; 8];
                let mut bz_s = [0.0f32; 8];
                let mut cx_s = [0.0f32; 8];
                let mut cy_s = [0.0f32; 8];
                let mut cz_s = [0.0f32; 8];
                let mut dx_s = [0.0f32; 8];
                let mut dy_s = [0.0f32; 8];
                let mut dz_s = [0.0f32; 8];
                _mm256_storeu_ps(ax_s.as_mut_ptr(), ax);
                _mm256_storeu_ps(ay_s.as_mut_ptr(), ay);
                _mm256_storeu_ps(az_s.as_mut_ptr(), az);
                _mm256_storeu_ps(bx_s.as_mut_ptr(), bx);
                _mm256_storeu_ps(by_s.as_mut_ptr(), by);
                _mm256_storeu_ps(bz_s.as_mut_ptr(), bz);
                _mm256_storeu_ps(cx_s.as_mut_ptr(), cx);
                _mm256_storeu_ps(cy_s.as_mut_ptr(), cy);
                _mm256_storeu_ps(cz_s.as_mut_ptr(), cz);
                _mm256_storeu_ps(dx_s.as_mut_ptr(), dx);
                _mm256_storeu_ps(dy_s.as_mut_ptr(), dy);
                _mm256_storeu_ps(dz_s.as_mut_ptr(), dz);

                let quad_count = block.quad_count as usize;
                if is_vanilla {
                    let vnx = _mm256_loadu_ps(block.nx.as_ptr());
                    let vny = _mm256_loadu_ps(block.ny.as_ptr());
                    let vnz = _mm256_loadu_ps(block.nz.as_ptr());
                    let normals = transform_pack_vanilla_normals8_avx2::<FUSED>(
                        vnx, vny, vnz, n00, n10, n20, n01, n11, n21, n02, n12, n22,
                    );
                    for q in 0..quad_count {
                        let dst = out_ptr.add(written * stride);
                        let foil = if foil_ptr.is_null() {
                            ptr::null_mut()
                        } else {
                            foil_ptr.add(written * STRIDE_20)
                        };
                        write_quad_36(
                            dst,
                            foil,
                            [
                                [ax_s[q], ay_s[q], az_s[q], block.u0[q], block.v0[q]],
                                [bx_s[q], by_s[q], bz_s[q], block.u1[q], block.v1[q]],
                                [cx_s[q], cy_s[q], cz_s[q], block.u2[q], block.v2[q]],
                                [dx_s[q], dy_s[q], dz_s[q], block.u3[q], block.v3[q]],
                            ],
                            layout,
                            normals[q],
                        );
                        written += 4;
                    }
                } else {
                    let du1 = _mm256_loadu_ps(block.du1.as_ptr());
                    let dv1 = _mm256_loadu_ps(block.dv1.as_ptr());
                    let du2 = _mm256_loadu_ps(block.du2.as_ptr());
                    let dv2 = _mm256_loadu_ps(block.dv2.as_ptr());
                    let fac = _mm256_loadu_ps(block.uv_factor.as_ptr());
                    let (normals, tangents) = compute_quad_normals_tangents8_avx2(
                        ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, du1, dv1, du2, dv2, fac,
                    );
                    for q in 0..quad_count {
                        let dst = out_ptr.add(written * stride);
                        let foil = if foil_ptr.is_null() {
                            ptr::null_mut()
                        } else {
                            foil_ptr.add(written * STRIDE_20)
                        };
                        write_quad_56(
                            dst,
                            foil,
                            [
                                [ax_s[q], ay_s[q], az_s[q], block.u0[q], block.v0[q]],
                                [bx_s[q], by_s[q], bz_s[q], block.u1[q], block.v1[q]],
                                [cx_s[q], cy_s[q], cz_s[q], block.u2[q], block.v2[q]],
                                [dx_s[q], dy_s[q], dz_s[q], block.u3[q], block.v3[q]],
                            ],
                            layout,
                            normals[q],
                            tangents[q],
                            block.mid_u[q],
                            block.mid_v[q],
                        );
                        written += 4;
                    }
                }
            }
        }
    }
    OK
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn transform8_avx2<const FUSED: bool>(
    vx: std::arch::x86_64::__m256,
    vy: std::arch::x86_64::__m256,
    vz: std::arch::x86_64::__m256,
    m00: std::arch::x86_64::__m256,
    m10: std::arch::x86_64::__m256,
    m20: std::arch::x86_64::__m256,
    m30: std::arch::x86_64::__m256,
    m01: std::arch::x86_64::__m256,
    m11: std::arch::x86_64::__m256,
    m21: std::arch::x86_64::__m256,
    m31: std::arch::x86_64::__m256,
    m02: std::arch::x86_64::__m256,
    m12: std::arch::x86_64::__m256,
    m22: std::arch::x86_64::__m256,
    m32: std::arch::x86_64::__m256,
) -> (
    std::arch::x86_64::__m256,
    std::arch::x86_64::__m256,
    std::arch::x86_64::__m256,
) {
    use std::arch::x86_64::*;
    if FUSED {
        let tx = _mm256_fmadd_ps(m00, vx, _mm256_fmadd_ps(m10, vy, _mm256_fmadd_ps(m20, vz, m30)));
        let ty = _mm256_fmadd_ps(m01, vx, _mm256_fmadd_ps(m11, vy, _mm256_fmadd_ps(m21, vz, m31)));
        let tz = _mm256_fmadd_ps(m02, vx, _mm256_fmadd_ps(m12, vy, _mm256_fmadd_ps(m22, vz, m32)));
        (tx, ty, tz)
    } else {
        let tx = _mm256_add_ps(
            _mm256_mul_ps(m00, vx),
            _mm256_add_ps(_mm256_mul_ps(m10, vy), _mm256_add_ps(_mm256_mul_ps(m20, vz), m30)),
        );
        let ty = _mm256_add_ps(
            _mm256_mul_ps(m01, vx),
            _mm256_add_ps(_mm256_mul_ps(m11, vy), _mm256_add_ps(_mm256_mul_ps(m21, vz), m31)),
        );
        let tz = _mm256_add_ps(
            _mm256_mul_ps(m02, vx),
            _mm256_add_ps(_mm256_mul_ps(m12, vy), _mm256_add_ps(_mm256_mul_ps(m22, vz), m32)),
        );
        (tx, ty, tz)
    }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
#[inline]
unsafe fn transform_pack_vanilla_normals8_avx2<const FUSED: bool>(
    nx: std::arch::x86_64::__m256,
    ny: std::arch::x86_64::__m256,
    nz: std::arch::x86_64::__m256,
    n00: std::arch::x86_64::__m256,
    n10: std::arch::x86_64::__m256,
    n20: std::arch::x86_64::__m256,
    n01: std::arch::x86_64::__m256,
    n11: std::arch::x86_64::__m256,
    n21: std::arch::x86_64::__m256,
    n02: std::arch::x86_64::__m256,
    n12: std::arch::x86_64::__m256,
    n22: std::arch::x86_64::__m256,
) -> [u32; 8] {
    use std::arch::x86_64::*;
    let (rx, ry, rz) = if FUSED {
        (
            _mm256_fmadd_ps(n00, nx, _mm256_fmadd_ps(n10, ny, _mm256_mul_ps(n20, nz))),
            _mm256_fmadd_ps(n01, nx, _mm256_fmadd_ps(n11, ny, _mm256_mul_ps(n21, nz))),
            _mm256_fmadd_ps(n02, nx, _mm256_fmadd_ps(n12, ny, _mm256_mul_ps(n22, nz))),
        )
    } else {
        (
            _mm256_add_ps(_mm256_mul_ps(n00, nx), _mm256_add_ps(_mm256_mul_ps(n10, ny), _mm256_mul_ps(n20, nz))),
            _mm256_add_ps(_mm256_mul_ps(n01, nx), _mm256_add_ps(_mm256_mul_ps(n11, ny), _mm256_mul_ps(n21, nz))),
            _mm256_add_ps(_mm256_mul_ps(n02, nx), _mm256_add_ps(_mm256_mul_ps(n12, ny), _mm256_mul_ps(n22, nz))),
        )
    };
    // Sodium NormI8 clamps each component to [-1.0, 1.0] before * 127.0.
    let neg_one = _mm256_set1_ps(-1.0);
    let pos_one = _mm256_set1_ps(1.0);
    let scale = _mm256_set1_ps(127.0);
    let mask_ff = _mm256_set1_epi32(0xFF);
    let cx = _mm256_min_ps(_mm256_max_ps(rx, neg_one), pos_one);
    let cy = _mm256_min_ps(_mm256_max_ps(ry, neg_one), pos_one);
    let cz = _mm256_min_ps(_mm256_max_ps(rz, neg_one), pos_one);
    let bx = _mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(cx, scale)), mask_ff);
    let by = _mm256_slli_epi32(_mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(cy, scale)), mask_ff), 8);
    let bz = _mm256_slli_epi32(_mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(cz, scale)), mask_ff), 16);
    let packed = _mm256_or_si256(bx, _mm256_or_si256(by, bz));
    let mut out = [0u32; 8];
    _mm256_storeu_si256(out.as_mut_ptr().cast(), packed);
    out
}

/// Computes exact IEEE-754 `(float) Math.sqrt((double) x)` for 8 lanes using AVX2 `f64x4`.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
#[inline]
pub(crate) unsafe fn exact_f64_sqrt8_avx2(v: std::arch::x86_64::__m256) -> std::arch::x86_64::__m256 {
    use std::arch::x86_64::*;
    let lo_pd = _mm256_cvtps_pd(_mm256_castps256_ps128(v));
    let hi_pd = _mm256_cvtps_pd(_mm256_extractf128_ps(v, 1));
    let lo_sq = _mm256_cvtpd_ps(_mm256_sqrt_pd(lo_pd));
    let hi_sq = _mm256_cvtpd_ps(_mm256_sqrt_pd(hi_pd));
    _mm256_insertf128_ps(_mm256_castps128_ps256(lo_sq), hi_sq, 1)
}

/// Computes exact IEEE-754 `v == 0.0f ? 1.0f : (float) (1.0 / Math.sqrt((double) v))` for 8 lanes.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
#[inline]
pub(crate) unsafe fn exact_f64_rsqrt8_avx2(v: std::arch::x86_64::__m256) -> std::arch::x86_64::__m256 {
    use std::arch::x86_64::*;
    let one_pd = _mm256_set1_pd(1.0);
    let lo_pd = _mm256_cvtps_pd(_mm256_castps256_ps128(v));
    let hi_pd = _mm256_cvtps_pd(_mm256_extractf128_ps(v, 1));
    let lo_rsq = _mm256_cvtpd_ps(_mm256_div_pd(one_pd, _mm256_sqrt_pd(lo_pd)));
    let hi_rsq = _mm256_cvtpd_ps(_mm256_div_pd(one_pd, _mm256_sqrt_pd(hi_pd)));
    let rsq = _mm256_insertf128_ps(_mm256_castps128_ps256(lo_rsq), hi_rsq, 1);
    let is_zero = _mm256_cmp_ps(v, _mm256_setzero_ps(), _CMP_EQ_OQ);
    _mm256_blendv_ps(rsq, _mm256_set1_ps(1.0), is_zero)
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
#[inline]
pub(crate) unsafe fn pack_snorm8_avx2(
    x: std::arch::x86_64::__m256,
    y: std::arch::x86_64::__m256,
    z: std::arch::x86_64::__m256,
    w: std::arch::x86_64::__m256,
) -> [u32; 8] {
    use std::arch::x86_64::*;
    let scale = _mm256_set1_ps(127.0);
    let mask_ff = _mm256_set1_epi32(0xFF);
    let bx = _mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(x, scale)), mask_ff);
    let by = _mm256_slli_epi32(_mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(y, scale)), mask_ff), 8);
    let bz = _mm256_slli_epi32(_mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(z, scale)), mask_ff), 16);
    let bw = _mm256_slli_epi32(_mm256_and_si256(_mm256_cvttps_epi32(_mm256_mul_ps(w, scale)), mask_ff), 24);
    let packed = _mm256_or_si256(_mm256_or_si256(bx, by), _mm256_or_si256(bz, bw));
    let mut out = [0u32; 8];
    _mm256_storeu_si256(out.as_mut_ptr().cast(), packed);
    out
}

/// Computes bit-exact Iris `NormalHelper.computeFaceNormal` + `computeTangent` for 8 quads in AVX2.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2")]
#[inline]
pub(crate) unsafe fn compute_quad_normals_tangents8_avx2(
    ax: std::arch::x86_64::__m256,
    ay: std::arch::x86_64::__m256,
    az: std::arch::x86_64::__m256,
    bx: std::arch::x86_64::__m256,
    by: std::arch::x86_64::__m256,
    bz: std::arch::x86_64::__m256,
    cx: std::arch::x86_64::__m256,
    cy: std::arch::x86_64::__m256,
    cz: std::arch::x86_64::__m256,
    dx: std::arch::x86_64::__m256,
    dy: std::arch::x86_64::__m256,
    dz: std::arch::x86_64::__m256,
    du1: std::arch::x86_64::__m256,
    dv1: std::arch::x86_64::__m256,
    du2: std::arch::x86_64::__m256,
    dv2: std::arch::x86_64::__m256,
    fac: std::arch::x86_64::__m256,
) -> ([u32; 8], [u32; 8]) {
    use std::arch::x86_64::*;
    let zero = _mm256_setzero_ps();

    // Face normal: cross(c - a, d - b)
    let d1x = _mm256_sub_ps(cx, ax);
    let d1y = _mm256_sub_ps(cy, ay);
    let d1z = _mm256_sub_ps(cz, az);
    let d2x = _mm256_sub_ps(dx, bx);
    let d2y = _mm256_sub_ps(dy, by);
    let d2z = _mm256_sub_ps(dz, bz);

    let nx_raw = _mm256_sub_ps(_mm256_mul_ps(d1y, d2z), _mm256_mul_ps(d1z, d2y));
    let ny_raw = _mm256_sub_ps(_mm256_mul_ps(d1z, d2x), _mm256_mul_ps(d1x, d2z));
    let nz_raw = _mm256_sub_ps(_mm256_mul_ps(d1x, d2y), _mm256_mul_ps(d1y, d2x));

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

    // Tangent & bitangent from edges (b - a, c - a)
    let e1x = _mm256_sub_ps(bx, ax);
    let e1y = _mm256_sub_ps(by, ay);
    let e1z = _mm256_sub_ps(bz, az);
    let e2x = d1x;
    let e2y = d1y;
    let e2z = d1z;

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
    let bx_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1x), _mm256_mul_ps(du1, e2x)));
    let by_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1y), _mm256_mul_ps(du1, e2y)));
    let bz_raw = _mm256_mul_ps(fac, _mm256_add_ps(_mm256_mul_ps(neg_du2, e1z), _mm256_mul_ps(du1, e2z)));
    let b_dot = _mm256_add_ps(
        _mm256_add_ps(_mm256_mul_ps(bx_raw, bx_raw), _mm256_mul_ps(by_raw, by_raw)),
        _mm256_mul_ps(bz_raw, bz_raw),
    );
    let b_inv = exact_f64_rsqrt8_avx2(b_dot);
    let btx = _mm256_mul_ps(bx_raw, b_inv);
    let bty = _mm256_mul_ps(by_raw, b_inv);
    let btz = _mm256_mul_ps(bz_raw, b_inv);

    let pbx = _mm256_sub_ps(_mm256_mul_ps(ty, nz), _mm256_mul_ps(tz, ny));
    let pby = _mm256_sub_ps(_mm256_mul_ps(tz, nx), _mm256_mul_ps(tx, nz));
    let pbz = _mm256_sub_ps(_mm256_mul_ps(tx, ny), _mm256_mul_ps(ty, nx));
    let hand_dot = _mm256_add_ps(
        _mm256_add_ps(_mm256_mul_ps(btx, pbx), _mm256_mul_ps(bty, pby)),
        _mm256_mul_ps(btz, pbz),
    );
    let is_neg = _mm256_cmp_ps(hand_dot, zero, _CMP_LT_OQ);
    let sign = _mm256_blendv_ps(_mm256_set1_ps(1.0), _mm256_set1_ps(-1.0), is_neg);

    let packed_tangents = pack_snorm8_avx2(tx, ty, tz, sign);
    (packed_normals, packed_tangents)
}

// ============================= SCALAR / SSE2 FALLBACK =============================

#[inline(always)]
unsafe fn emit_geometry_scalar<const FUSED: bool>(
    geom: &BakedGeometry,
    pos_mat: &[f32; 12],
    norm_mat: &[f32; 9],
    out_ptr: *mut u8,
    foil_ptr: *mut u8,
    layout: Layout,
    format: i32,
) -> i32 {
    let is_vanilla = format == FORMAT_VANILLA_36 || format == FORMAT_VANILLA_36_FOIL_20;
    let stride = if is_vanilla { STRIDE_36 } else { STRIDE_56 };
    let mut written = 0usize;

    for chunk in &geom.chunks {
        match chunk {
            BakedChunk::Shared(cube) => {
                let cc = cube.corner_count as usize;
                let mut corners = [[0.0f32; 3]; 9];
                for c in 0..cc.min(8) {
                    corners[c] = transform_scalar::<FUSED>(pos_mat, &[cube.cx[c], cube.cy[c], cube.cz[c]]);
                }
                if cc == 9 {
                    corners[8] = transform_scalar::<FUSED>(pos_mat, &cube.c8);
                }
                for f in 0..cube.face_count as usize {
                    let a = corners[cube.idx0[f] as usize];
                    let b = corners[cube.idx1[f] as usize];
                    let c = corners[cube.idx2[f] as usize];
                    let d = corners[cube.idx3[f] as usize];
                    let quad = [
                        [a[0], a[1], a[2], cube.u0[f], cube.v0[f]],
                        [b[0], b[1], b[2], cube.u1[f], cube.v1[f]],
                        [c[0], c[1], c[2], cube.u2[f], cube.v2[f]],
                        [d[0], d[1], d[2], cube.u3[f], cube.v3[f]],
                    ];
                    let dst = unsafe { out_ptr.add(written * stride) };
                    let foil = if foil_ptr.is_null() {
                        ptr::null_mut()
                    } else {
                        unsafe { foil_ptr.add(written * STRIDE_20) }
                    };
                    if is_vanilla {
                        let pn = transform_pack_vanilla_normal_scalar::<FUSED>(
                            norm_mat,
                            [cube.nx[f], cube.ny[f], cube.nz[f]],
                        );
                        unsafe { write_quad_36(dst, foil, quad, layout, pn) };
                    } else {
                        let (pn, pt) = compute_quad_normal_tangent_scalar(
                            a,
                            b,
                            c,
                            d,
                            cube.du1[f],
                            cube.dv1[f],
                            cube.du2[f],
                            cube.dv2[f],
                            cube.uv_factor[f],
                        );
                        unsafe {
                            write_quad_56(dst, foil, quad, layout, pn, pt, cube.mid_u[f], cube.mid_v[f])
                        };
                    }
                    written += 4;
                }
            }
            BakedChunk::Expanded(block) => {
                for q in 0..block.quad_count as usize {
                    let a = transform_scalar::<FUSED>(pos_mat, &[block.x0[q], block.y0[q], block.z0[q]]);
                    let b = transform_scalar::<FUSED>(pos_mat, &[block.x1[q], block.y1[q], block.z1[q]]);
                    let c = transform_scalar::<FUSED>(pos_mat, &[block.x2[q], block.y2[q], block.z2[q]]);
                    let d = transform_scalar::<FUSED>(pos_mat, &[block.x3[q], block.y3[q], block.z3[q]]);
                    let quad = [
                        [a[0], a[1], a[2], block.u0[q], block.v0[q]],
                        [b[0], b[1], b[2], block.u1[q], block.v1[q]],
                        [c[0], c[1], c[2], block.u2[q], block.v2[q]],
                        [d[0], d[1], d[2], block.u3[q], block.v3[q]],
                    ];
                    let dst = unsafe { out_ptr.add(written * stride) };
                    let foil = if foil_ptr.is_null() {
                        ptr::null_mut()
                    } else {
                        unsafe { foil_ptr.add(written * STRIDE_20) }
                    };
                    if is_vanilla {
                        let pn = transform_pack_vanilla_normal_scalar::<FUSED>(
                            norm_mat,
                            [block.nx[q], block.ny[q], block.nz[q]],
                        );
                        unsafe { write_quad_36(dst, foil, quad, layout, pn) };
                    } else {
                        let (pn, pt) = compute_quad_normal_tangent_scalar(
                            a,
                            b,
                            c,
                            d,
                            block.du1[q],
                            block.dv1[q],
                            block.du2[q],
                            block.dv2[q],
                            block.uv_factor[q],
                        );
                        unsafe {
                            write_quad_56(dst, foil, quad, layout, pn, pt, block.mid_u[q], block.mid_v[q])
                        };
                    }
                    written += 4;
                }
            }
        }
    }
    OK
}

// ============================= LEGACY writeEntity (ABI 7 raw ptr) =============================

pub unsafe fn write_legacy(
    source: &[f32],
    destination: *mut u8,
    position_tex: *mut u8,
    vertices: usize,
    fused: bool,
    layout: Layout,
) -> i32 {
    if fused {
        #[cfg(target_arch = "x86_64")]
        if has_avx2_fma() {
            return unsafe {
                write_legacy_avx2::<true>(source, destination, position_tex, vertices, layout)
            };
        }
        #[cfg(target_arch = "x86_64")]
        if std::arch::is_x86_feature_detected!("fma") {
            return unsafe {
                write_legacy_fma(source, destination, position_tex, vertices, layout)
            };
        }
        return SKIP;
    }
    #[cfg(target_arch = "x86_64")]
    if has_avx2_fma() {
        return unsafe {
            write_legacy_avx2::<false>(source, destination, position_tex, vertices, layout)
        };
    }
    unsafe { write_legacy_batch::<false>(source, destination, position_tex, vertices, layout) }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "avx2,fma")]
unsafe fn write_legacy_avx2<const FUSED: bool>(
    source: &[f32],
    destination: *mut u8,
    position_tex: *mut u8,
    vertices: usize,
    layout: Layout,
) -> i32 {
    use std::arch::x86_64::*;

    let (matrix, mut cubes) = source.split_at(12);
    if !matrix.iter().all(|v| v.is_finite()) {
        return SKIP;
    }
    let m00 = _mm256_set1_ps(matrix[0]);
    let m10 = _mm256_set1_ps(matrix[1]);
    let m20 = _mm256_set1_ps(matrix[2]);
    let m30 = _mm256_set1_ps(matrix[3]);
    let m01 = _mm256_set1_ps(matrix[4]);
    let m11 = _mm256_set1_ps(matrix[5]);
    let m21 = _mm256_set1_ps(matrix[6]);
    let m31 = _mm256_set1_ps(matrix[7]);
    let m02 = _mm256_set1_ps(matrix[8]);
    let m12 = _mm256_set1_ps(matrix[9]);
    let m22 = _mm256_set1_ps(matrix[10]);
    let m32 = _mm256_set1_ps(matrix[11]);

    let mut written = 0usize;
    while let Some((&length, rest)) = cubes.split_first() {
        let length = length as usize;
        if !(40..=100).contains(&length)
            || !(length - FIXED_FLOATS_LEGACY).is_multiple_of(FACE_FLOATS_LEGACY)
            || rest.len() < length
        {
            return SKIP;
        }
        let (cube, remaining) = rest.split_at(length);
        cubes = remaining;
        let corner_count = cube[0] as usize;
        if !(1..=CORNERS_LEGACY).contains(&corner_count) {
            return SKIP;
        }
        let (faces, positions) = cube[1..].split_at(length - FIXED_FLOATS_LEGACY);
        let face_count = faces.len() / FACE_FLOATS_LEGACY;
        if written + face_count * 4 > vertices {
            return SKIP;
        }

        let mut cx_in = [0.0f32; 8];
        let mut cy_in = [0.0f32; 8];
        let mut cz_in = [0.0f32; 8];
        for c in 0..corner_count.min(8) {
            cx_in[c] = positions[c * 3];
            cy_in[c] = positions[c * 3 + 1];
            cz_in[c] = positions[c * 3 + 2];
        }
        let (vtx, vty, vtz) = transform8_avx2::<FUSED>(
            _mm256_loadu_ps(cx_in.as_ptr()),
            _mm256_loadu_ps(cy_in.as_ptr()),
            _mm256_loadu_ps(cz_in.as_ptr()),
            m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
        );
        let mut tx = [0.0f32; 9];
        let mut ty = [0.0f32; 9];
        let mut tz = [0.0f32; 9];
        _mm256_storeu_ps(tx.as_mut_ptr(), vtx);
        _mm256_storeu_ps(ty.as_mut_ptr(), vty);
        _mm256_storeu_ps(tz.as_mut_ptr(), vtz);
        if corner_count == 9 {
            let c8 = transform_scalar::<FUSED>(matrix, &positions[24..27]);
            tx[8] = c8[0];
            ty[8] = c8[1];
            tz[8] = c8[2];
        }
        for c in 0..corner_count {
            if !(tx[c].is_finite() && ty[c].is_finite() && tz[c].is_finite()) {
                return SKIP;
            }
        }

        let mut ax_s = [0.0f32; 8];
        let mut ay_s = [0.0f32; 8];
        let mut az_s = [0.0f32; 8];
        let mut bx_s = [0.0f32; 8];
        let mut by_s = [0.0f32; 8];
        let mut bz_s = [0.0f32; 8];
        let mut cx_s = [0.0f32; 8];
        let mut cy_s = [0.0f32; 8];
        let mut cz_s = [0.0f32; 8];
        let mut dx_s = [0.0f32; 8];
        let mut dy_s = [0.0f32; 8];
        let mut dz_s = [0.0f32; 8];
        let mut du1_s = [0.0f32; 8];
        let mut dv1_s = [0.0f32; 8];
        let mut du2_s = [0.0f32; 8];
        let mut dv2_s = [0.0f32; 8];
        let mut fac_s = [1.0f32; 8];
        let mut mid_u = [0.0f32; 8];
        let mut mid_v = [0.0f32; 8];
        let mut uvs = [[0.0f32; 8]; 6];

        for (f, face) in faces.chunks_exact(FACE_FLOATS_LEGACY).enumerate() {
            if !face[4..].iter().all(|u| u.is_finite()) {
                return SKIP;
            }
            let packed = face[3] as usize;
            let c0 = packed & 15;
            let c1 = (packed >> 4) & 15;
            let c2 = (packed >> 8) & 15;
            let c3 = (packed >> 12) & 15;
            if c0 >= corner_count || c1 >= corner_count || c2 >= corner_count || c3 >= corner_count {
                return SKIP;
            }
            ax_s[f] = tx[c0];
            ay_s[f] = ty[c0];
            az_s[f] = tz[c0];
            bx_s[f] = tx[c1];
            by_s[f] = ty[c1];
            bz_s[f] = tz[c1];
            cx_s[f] = tx[c2];
            cy_s[f] = ty[c2];
            cz_s[f] = tz[c2];
            dx_s[f] = tx[c3];
            dy_s[f] = ty[c3];
            dz_s[f] = tz[c3];
            uvs[f].copy_from_slice(&face[4..12]);
            let (u0, v0, u1, v1, u2, v2, u3, v3) = (
                face[4], face[5], face[6], face[7], face[8], face[9], face[10], face[11],
            );
            mid_u[f] = ((((0.0_f32 + u0) + u1) + u2) + u3) / 4.0;
            mid_v[f] = ((((0.0_f32 + v0) + v1) + v2) + v3) / 4.0;
            let du1 = u1 - u0;
            let dv1 = v1 - v0;
            let du2 = u2 - u0;
            let dv2 = v2 - v0;
            let denom = du1 * dv2 - du2 * dv1;
            du1_s[f] = du1;
            dv1_s[f] = dv1;
            du2_s[f] = du2;
            dv2_s[f] = dv2;
            fac_s[f] = if denom == 0.0 { 1.0 } else { 1.0 / denom };
        }

        let (normals, tangents) = compute_quad_normals_tangents8_avx2(
            _mm256_loadu_ps(ax_s.as_ptr()),
            _mm256_loadu_ps(ay_s.as_ptr()),
            _mm256_loadu_ps(az_s.as_ptr()),
            _mm256_loadu_ps(bx_s.as_ptr()),
            _mm256_loadu_ps(by_s.as_ptr()),
            _mm256_loadu_ps(bz_s.as_ptr()),
            _mm256_loadu_ps(cx_s.as_ptr()),
            _mm256_loadu_ps(cy_s.as_ptr()),
            _mm256_loadu_ps(cz_s.as_ptr()),
            _mm256_loadu_ps(dx_s.as_ptr()),
            _mm256_loadu_ps(dy_s.as_ptr()),
            _mm256_loadu_ps(dz_s.as_ptr()),
            _mm256_loadu_ps(du1_s.as_ptr()),
            _mm256_loadu_ps(dv1_s.as_ptr()),
            _mm256_loadu_ps(du2_s.as_ptr()),
            _mm256_loadu_ps(dv2_s.as_ptr()),
            _mm256_loadu_ps(fac_s.as_ptr()),
        );

        for f in 0..face_count {
            let dst = destination.add(written * STRIDE_56);
            let foil = if position_tex.is_null() {
                ptr::null_mut()
            } else {
                position_tex.add(written * STRIDE_20)
            };
            write_quad_56(
                dst,
                foil,
                [
                    [ax_s[f], ay_s[f], az_s[f], uvs[f][0], uvs[f][1]],
                    [bx_s[f], by_s[f], bz_s[f], uvs[f][2], uvs[f][3]],
                    [cx_s[f], cy_s[f], cz_s[f], uvs[f][4], uvs[f][5]],
                    [dx_s[f], dy_s[f], dz_s[f], uvs[f][6], uvs[f][7]],
                ],
                layout,
                normals[f],
                tangents[f],
                mid_u[f],
                mid_v[f],
            );
            written += 4;
        }
    }
    if written == vertices { OK } else { SKIP }
}

#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "fma")]
unsafe fn write_legacy_fma(
    source: &[f32],
    destination: *mut u8,
    position_tex: *mut u8,
    vertices: usize,
    layout: Layout,
) -> i32 {
    unsafe { write_legacy_batch::<true>(source, destination, position_tex, vertices, layout) }
}

#[inline(always)]
unsafe fn write_legacy_batch<const FUSED: bool>(
    source: &[f32],
    destination: *mut u8,
    position_tex: *mut u8,
    vertices: usize,
    layout: Layout,
) -> i32 {
    let (matrix, mut cubes) = source.split_at(12);
    let mut written = 0;
    while let Some((&length, rest)) = cubes.split_first() {
        let length = length as usize;
        if !(40..=100).contains(&length)
            || !(length - FIXED_FLOATS_LEGACY).is_multiple_of(FACE_FLOATS_LEGACY)
            || rest.len() < length
        {
            return SKIP;
        }
        let (cube, remaining) = rest.split_at(length);
        cubes = remaining;
        let corner_count = cube[0] as usize;
        if !(1..=CORNERS_LEGACY).contains(&corner_count) {
            return SKIP;
        }
        let (faces, positions) = cube[1..].split_at(length - FIXED_FLOATS_LEGACY);
        let mut corners = [[0.0; 3]; CORNERS_LEGACY];
        for (corner, xyz) in corners[..corner_count]
            .iter_mut()
            .zip(positions.chunks_exact(3))
        {
            *corner = transform_scalar::<FUSED>(matrix, xyz);
            if !corner.iter().all(|coordinate| coordinate.is_finite()) {
                return SKIP;
            }
        }
        for face in faces.chunks_exact(FACE_FLOATS_LEGACY) {
            if written + 4 > vertices {
                return SKIP;
            }
            if !face[4..].iter().all(|uv| uv.is_finite()) {
                return SKIP;
            }
            let packed_indices = face[3] as usize;
            let mut quad = [[0.0; 5]; 4];
            for (i, vertex) in quad.iter_mut().enumerate() {
                let corner_index = (packed_indices >> (4 * i)) & 15;
                if corner_index >= corner_count {
                    return SKIP;
                }
                vertex[..3].copy_from_slice(&corners[corner_index]);
                vertex[3] = face[4 + i * 2];
                vertex[4] = face[5 + i * 2];
            }
            let mid_u = ((((0.0_f32 + quad[0][3]) + quad[1][3]) + quad[2][3]) + quad[3][3]) / 4.0;
            let mid_v = ((((0.0_f32 + quad[0][4]) + quad[1][4]) + quad[2][4]) + quad[3][4]) / 4.0;
            let du1 = quad[1][3] - quad[0][3];
            let dv1 = quad[1][4] - quad[0][4];
            let du2 = quad[2][3] - quad[0][3];
            let dv2 = quad[2][4] - quad[0][4];
            let denom = du1 * dv2 - du2 * dv1;
            let factor = if denom == 0.0 { 1.0 } else { 1.0 / denom };
            let (pn, pt) = compute_quad_normal_tangent_scalar(
                [quad[0][0], quad[0][1], quad[0][2]],
                [quad[1][0], quad[1][1], quad[1][2]],
                [quad[2][0], quad[2][1], quad[2][2]],
                [quad[3][0], quad[3][1], quad[3][2]],
                du1,
                dv1,
                du2,
                dv2,
                factor,
            );
            let dst = unsafe { destination.add(written * STRIDE_56) };
            let foil = if position_tex.is_null() {
                ptr::null_mut()
            } else {
                unsafe { position_tex.add(written * STRIDE_20) }
            };
            unsafe { write_quad_56(dst, foil, quad, layout, pn, pt, mid_u, mid_v) };
            written += 4;
        }
    }
    if written == vertices { OK } else { SKIP }
}

// ============================= MATH & VERTEX WRITERS =============================

#[inline(always)]
fn transform_scalar<const FUSED: bool>(matrix: &[f32], xyz: &[f32]) -> [f32; 3] {
    std::array::from_fn(|axis| {
        let offset = axis * 4;
        fma_or_mul_add::<FUSED>(
            matrix[offset],
            xyz[0],
            fma_or_mul_add::<FUSED>(
                matrix[offset + 1],
                xyz[1],
                fma_or_mul_add::<FUSED>(matrix[offset + 2], xyz[2], matrix[offset + 3]),
            ),
        )
    })
}

#[inline(always)]
fn transform_pack_vanilla_normal_scalar<const FUSED: bool>(matrix: &[f32; 9], n: [f32; 3]) -> u32 {
    let rx = fma_or_mul_add::<FUSED>(
        matrix[0],
        n[0],
        fma_or_mul_add::<FUSED>(matrix[1], n[1], matrix[2] * n[2]),
    );
    let ry = fma_or_mul_add::<FUSED>(
        matrix[3],
        n[0],
        fma_or_mul_add::<FUSED>(matrix[4], n[1], matrix[5] * n[2]),
    );
    let rz = fma_or_mul_add::<FUSED>(
        matrix[6],
        n[0],
        fma_or_mul_add::<FUSED>(matrix[7], n[1], matrix[8] * n[2]),
    );
    let enc = |v: f32| ((v.clamp(-1.0, 1.0) * 127.0_f32) as i32 as u32) & 0xFF;
    enc(rx) | (enc(ry) << 8) | (enc(rz) << 16)
}

#[inline(always)]
fn fma_or_mul_add<const FUSED: bool>(a: f32, b: f32, c: f32) -> f32 {
    if FUSED { a.mul_add(b, c) } else { a * b + c }
}

#[inline]
fn sub3(a: [f32; 3], b: [f32; 3]) -> [f32; 3] {
    [a[0] - b[0], a[1] - b[1], a[2] - b[2]]
}

#[inline]
fn cross3([ax, ay, az]: [f32; 3], [bx, by, bz]: [f32; 3]) -> [f32; 3] {
    [ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx]
}

#[inline]
fn dot3([ax, ay, az]: [f32; 3], [bx, by, bz]: [f32; 3]) -> f32 {
    ax * bx + ay * by + az * bz
}

#[inline]
pub(crate) fn snorm_pack([x, y, z]: [f32; 3], w: f32) -> u32 {
    let byte = |value: f32| ((value * 127.0_f32) as i32 as u32) & 255;
    byte(x) | (byte(y) << 8) | (byte(z) << 16) | (byte(w) << 24)
}

#[inline]
pub(crate) fn rsqrt_exact(value: f32) -> f32 {
    if value == 0.0 {
        1.0
    } else {
        (1.0 / f64::from(value).sqrt()) as f32
    }
}

#[inline]
pub(crate) fn compute_quad_normal_tangent_scalar(
    a: [f32; 3],
    b: [f32; 3],
    c: [f32; 3],
    d: [f32; 3],
    du1: f32,
    dv1: f32,
    du2: f32,
    dv2: f32,
    factor: f32,
) -> (u32, u32) {
    let mut normal = cross3(sub3(c, a), sub3(d, b));
    let length = f64::from(dot3(normal, normal)).sqrt() as f32;
    if length != 0.0 {
        normal = normal.map(|axis| axis / length);
    }
    let edge1 = sub3(b, a);
    let edge2 = sub3(c, a);
    let tangent = std::array::from_fn(|i| factor * (dv2 * edge1[i] - dv1 * edge2[i]));
    let inv = rsqrt_exact(dot3(tangent, tangent));
    let tangent = tangent.map(|axis| axis * inv);
    let bitangent = std::array::from_fn(|i| factor * (-du2 * edge1[i] + du1 * edge2[i]));
    let inv = rsqrt_exact(dot3(bitangent, bitangent));
    let bitangent = bitangent.map(|axis| axis * inv);
    let sign = if dot3(bitangent, cross3(tangent, normal)) < 0.0 {
        -1.0
    } else {
        1.0
    };
    (snorm_pack(normal, 0.0), snorm_pack(tangent, sign))
}

#[inline(always)]
unsafe fn write_quad_56(
    dst: *mut u8,
    foil: *mut u8,
    quad: [[f32; 5]; 4],
    layout: Layout,
    packed_normal: u32,
    packed_tangent: u32,
    mid_u: f32,
    mid_v: f32,
) {
    let mid_u_bits = mid_u.to_bits();
    let mid_v_bits = mid_v.to_bits();
    for (i, [x, y, z, u, v]) in quad.iter().copied().enumerate() {
        unsafe {
            let vertex = dst.add(i * STRIDE_56);
            put_u32(vertex, 0, x.to_bits());
            put_u32(vertex, 4, y.to_bits());
            put_u32(vertex, 8, z.to_bits());
            put_u32(vertex, 12, layout.color);
            put_u32(vertex, 16, u.to_bits());
            put_u32(vertex, 20, v.to_bits());
            put_u32(vertex, 24, layout.overlay);
            put_u32(vertex, 28, layout.light);
            put_u32(vertex, 32, packed_normal);
            put_u32(vertex, 36, layout.entity_ids);
            ptr::write_unaligned(vertex.add(40).cast::<i16>(), layout.item.to_le());
            put_u32(vertex, 42, mid_u_bits);
            put_u32(vertex, 46, mid_v_bits);
            put_u32(vertex, 50, packed_tangent);
            if !foil.is_null() {
                let p = foil.add(i * STRIDE_20);
                put_u32(p, 0, x.to_bits());
                put_u32(p, 4, y.to_bits());
                put_u32(p, 8, z.to_bits());
                put_u32(p, 12, u.to_bits());
                put_u32(p, 16, v.to_bits());
            }
        }
    }
}

#[inline(always)]
unsafe fn write_quad_36(
    dst: *mut u8,
    foil: *mut u8,
    quad: [[f32; 5]; 4],
    layout: Layout,
    packed_normal: u32,
) {
    for (i, [x, y, z, u, v]) in quad.iter().copied().enumerate() {
        unsafe {
            let vertex = dst.add(i * STRIDE_36);
            put_u32(vertex, 0, x.to_bits());
            put_u32(vertex, 4, y.to_bits());
            put_u32(vertex, 8, z.to_bits());
            put_u32(vertex, 12, layout.color);
            put_u32(vertex, 16, u.to_bits());
            put_u32(vertex, 20, v.to_bits());
            put_u32(vertex, 24, layout.overlay);
            put_u32(vertex, 28, layout.light);
            put_u32(vertex, 32, packed_normal);
            if !foil.is_null() {
                let p = foil.add(i * STRIDE_20);
                put_u32(p, 0, x.to_bits());
                put_u32(p, 4, y.to_bits());
                put_u32(p, 8, z.to_bits());
                put_u32(p, 12, u.to_bits());
                put_u32(p, 16, v.to_bits());
            }
        }
    }
}

#[inline(always)]
unsafe fn put_u32(vertex: *mut u8, offset: usize, value: u32) {
    unsafe { ptr::write_unaligned(vertex.add(offset).cast::<u32>(), value.to_le()) }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_test_blob() -> Vec<u8> {
        let mut blob = Vec::new();
        blob.extend_from_slice(&BLOB_MAGIC.to_le_bytes());
        blob.extend_from_slice(&BLOB_VERSION.to_le_bytes());
        blob.extend_from_slice(&2u32.to_le_bytes()); // 1 shared cube + 1 expanded chunk (2 quads)
        blob.extend_from_slice(&(24u32 + 8u32).to_le_bytes());

        // Shared cube: 8 corners, 6 faces
        blob.extend_from_slice(&CHUNK_SHARED_CUBE.to_le_bytes());
        blob.extend_from_slice(&8u32.to_le_bytes());
        blob.extend_from_slice(&6u32.to_le_bytes());
        let corners = [
            [0.0f32, 0.0, 0.0], [1.0, 0.0, 0.0], [1.0, 1.0, 0.0], [0.0, 1.0, 0.0],
            [0.0, 0.0, 1.0], [1.0, 0.0, 1.0], [1.0, 1.0, 1.0], [0.0, 1.0, 1.0],
        ];
        for c in corners {
            for v in c {
                blob.extend_from_slice(&v.to_le_bytes());
            }
        }
        let faces = [
            ([1.0f32, 0.0, 0.0], 5u32 | (1 << 4) | (2 << 8) | (6 << 12)),
            ([-1.0, 0.0, 0.0], 0 | (4 << 4) | (7 << 8) | (3 << 12)),
            ([0.0, -1.0, 0.0], 5 | (4 << 4) | (0 << 8) | (1 << 12)),
            ([0.0, 1.0, 0.0], 2 | (3 << 4) | (7 << 8) | (6 << 12)),
            ([0.0, 0.0, -1.0], 1 | (0 << 4) | (3 << 8) | (2 << 12)),
            ([0.0, 0.0, 1.0], 4 | (5 << 4) | (6 << 8) | (7 << 12)),
        ];
        for (i, (n, idx)) in faces.iter().enumerate() {
            for v in n {
                blob.extend_from_slice(&v.to_le_bytes());
            }
            blob.extend_from_slice(&idx.to_le_bytes());
            let base_u = i as f32 * 0.1;
            let uvs = [base_u, 0.0, base_u + 0.08, 0.0, base_u + 0.08, 0.25, base_u, 0.25];
            for v in uvs {
                blob.extend_from_slice(&v.to_le_bytes());
            }
        }

        // Expanded chunk: 2 quads
        blob.extend_from_slice(&CHUNK_EXPANDED_QUADS.to_le_bytes());
        blob.extend_from_slice(&2u32.to_le_bytes());
        for q in 0..2 {
            let off = q as f32 * 0.5;
            let vals: [f32; 23] = [
                0.0, 0.0, 1.0,
                off, 0.0, 0.5, 0.0, 0.0,
                off + 0.4, 0.0, 0.5, 0.5, 0.0,
                off + 0.4, 0.6, 0.5, 0.5, 0.5,
                off, 0.6, 0.5, 0.0, 0.5,
            ];
            for v in vals {
                blob.extend_from_slice(&v.to_le_bytes());
            }
        }
        blob
    }

    #[test]
    fn avx2_matches_scalar_entity_all_formats() {
        let blob = make_test_blob();
        let geom = parse_blob(&blob).expect("valid blob");
        assert_eq!(geom.total_vertices, 32);

        let pos_mat = [
            0.8, -0.5, 0.2, 1.5,
            0.4, 0.9, -0.1, -2.25,
            -0.3, 0.2, 0.7, 3.0,
        ];
        let norm_mat = [
            0.8, -0.5, 0.2,
            0.4, 0.9, -0.1,
            -0.3, 0.2, 0.7,
        ];
        let layout = Layout {
            color: 0xFFCC_8844,
            overlay: 0x000A_0000,
            light: 0x00F0_00F0,
            entity_ids: 0x0002_0001,
            item: 42,
        };

        for format in [
            FORMAT_IRIS_56,
            FORMAT_IRIS_56_FOIL_20,
            FORMAT_VANILLA_36,
            FORMAT_VANILLA_36_FOIL_20,
        ] {
            let stride = if format >= FORMAT_VANILLA_36 { STRIDE_36 } else { STRIDE_56 };
            let wants_foil = format == FORMAT_IRIS_56_FOIL_20 || format == FORMAT_VANILLA_36_FOIL_20;
            let mut scalar_out = vec![0x5Au8; geom.total_vertices * stride];
            let mut avx2_out = vec![0x5Au8; geom.total_vertices * stride];
            let mut scalar_foil = vec![0xA5u8; geom.total_vertices * STRIDE_20];
            let mut avx2_foil = vec![0xA5u8; geom.total_vertices * STRIDE_20];

            let sf = if wants_foil { scalar_foil.as_mut_ptr() } else { ptr::null_mut() };
            let af = if wants_foil { avx2_foil.as_mut_ptr() } else { ptr::null_mut() };

            unsafe {
                assert_eq!(
                    emit_geometry_scalar::<false>(&geom, &pos_mat, &norm_mat, scalar_out.as_mut_ptr(), sf, layout, format),
                    OK
                );
                #[cfg(target_arch = "x86_64")]
                if has_avx2_fma() {
                    assert_eq!(
                        emit_geometry_avx2::<false>(&geom, &pos_mat, &norm_mat, avx2_out.as_mut_ptr(), af, layout, format),
                        OK
                    );
                    assert_eq!(scalar_out, avx2_out, "format {format} mismatch");
                    if wants_foil {
                        assert_eq!(scalar_foil, avx2_foil, "format {format} foil mismatch");
                    }
                }
            }
        }
    }
}
