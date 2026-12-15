pub const WIDTH: usize = 32;
pub const COLUMNS: usize = WIDTH * WIDTH;
pub const SNOW_VALUES: usize = 5;
const MULTIPLIER: u64 = 25_214_903_917;
const MASK: u64 = (1 << 48) - 1;
const DOUBLE_UNIT: f64 = 1.0 / (1_u64 << 53) as f64;

fn seed(x: i32, z: i32) -> u64 {
    let east = x
        .wrapping_mul(x)
        .wrapping_mul(3121)
        .wrapping_add(x.wrapping_mul(45_238_971));
    let south = z
        .wrapping_mul(z)
        .wrapping_mul(418_711)
        .wrapping_add(z.wrapping_mul(13_761));
    ((east ^ south) as i64 as u64 ^ MULTIPLIER) & MASK
}

fn next(bits: u32, state: &mut u64) -> u64 {
    *state = state.wrapping_mul(MULTIPLIER).wrapping_add(11) & MASK;
    *state >> (48 - bits)
}

fn uniform(state: &mut u64) -> f64 {
    ((next(26, state) << 27) + next(27, state)) as f64 * DOUBLE_UNIT
}

pub fn fill_rain(min_x: i32, min_z: i32, output: &mut [f32]) {
    for (column, value) in output.iter_mut().enumerate() {
        let x = min_x.wrapping_add((column % WIDTH) as i32);
        let z = min_z.wrapping_add((column / WIDTH) as i32);
        *value = next(24, &mut seed(x, z)) as f32 * (1.0 / 16_777_216.0);
    }
}

pub fn fill_snow(min_x: i32, min_z: i32, output: &mut [f64]) {
    for (column, entry) in output.chunks_exact_mut(SNOW_VALUES).enumerate() {
        let x = min_x.wrapping_add((column % WIDTH) as i32);
        let z = min_z.wrapping_add((column / WIDTH) as i32);
        let mut state = seed(x, z);
        entry[0] = uniform(&mut state);
        loop {
            let a = 2.0 * uniform(&mut state) - 1.0;
            let b = 2.0 * uniform(&mut state) - 1.0;
            let norm = a * a + b * b;
            if norm > 0.0 && norm < 1.0 {
                // The JVM applies its original Math.log/sqrt to these exact operands.
                entry[1] = a;
                entry[2] = b;
                entry[3] = norm;
                break;
            }
        }
        entry[4] = uniform(&mut state);
    }
}
