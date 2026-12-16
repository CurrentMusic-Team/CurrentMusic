use std::f32::consts::PI;

use avs3a::decode::{DecoderConfig, FLOAT_FULL_SCALE};
use avs3a::header::{ChannelConfig, CodecProfile, SoundBedType};
use avs3a::metadata::{DynamicObjectPosition, FrameMetadata, MetadataGainUnit};

const MAX_DELAY: usize = 128;
const MAX_SOURCES: usize = 32;
const LIM_LOOKAHEAD: usize = 64;
const LIM_CEILING: f32 = 0.94;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RenderMode {
    Stereo = 0,
    Binaural = 1,
}

impl RenderMode {
    pub fn from_u32(v: u32) -> Self {
        if v == 0 { Self::Stereo } else { Self::Binaural }
    }
}

#[derive(Debug, Clone, Copy)]
struct FilterState {
    lp_l: f32,
    lp_r: f32,
    elev_l: f32,
    elev_r: f32,
    ring_l: [f32; MAX_DELAY],
    ring_r: [f32; MAX_DELAY],
    pos: usize,
}

impl Default for FilterState {
    fn default() -> Self {
        Self {
            lp_l: 0.0,
            lp_r: 0.0,
            elev_l: 0.0,
            elev_r: 0.0,
            ring_l: [0.0; MAX_DELAY],
            ring_r: [0.0; MAX_DELAY],
            pos: 0,
        }
    }
}

pub struct SpatialRenderer {
    mode: RenderMode,
    sample_rate: f32,
    states: [FilterState; MAX_SOURCES],
    cross_l: [f32; MAX_DELAY],
    cross_r: [f32; MAX_DELAY],
    cross_pos: usize,
    lim_l: [f32; LIM_LOOKAHEAD],
    lim_r: [f32; LIM_LOOKAHEAD],
    lim_peaks: [f32; LIM_LOOKAHEAD],
    lim_pos: usize,
    lim_gain: f32,
}

impl SpatialRenderer {
    pub fn new(mode: RenderMode, sample_rate: u32) -> Self {
        Self {
            mode,
            sample_rate: (sample_rate.max(8_000)) as f32,
            states: [FilterState::default(); MAX_SOURCES],
            cross_l: [0.0; MAX_DELAY],
            cross_r: [0.0; MAX_DELAY],
            cross_pos: 0,
            lim_l: [0.0; LIM_LOOKAHEAD],
            lim_r: [0.0; LIM_LOOKAHEAD],
            lim_peaks: [0.0; LIM_LOOKAHEAD],
            lim_pos: 0,
            lim_gain: 1.0,
        }
    }

    pub fn reset(&mut self) {
        self.states = [FilterState::default(); MAX_SOURCES];
        self.cross_l = [0.0; MAX_DELAY];
        self.cross_r = [0.0; MAX_DELAY];
        self.cross_pos = 0;
        self.lim_l = [0.0; LIM_LOOKAHEAD];
        self.lim_r = [0.0; LIM_LOOKAHEAD];
        self.lim_peaks = [0.0; LIM_LOOKAHEAD];
        self.lim_pos = 0;
        self.lim_gain = 1.0;
    }

    #[inline]
    fn process_limiter(&mut self, in_l: f32, in_r: f32, attack_a: f32, release_a: f32) -> (f32, f32) {
        let dl = self.lim_l[self.lim_pos];
        let dr = self.lim_r[self.lim_pos];
        self.lim_l[self.lim_pos] = in_l;
        self.lim_r[self.lim_pos] = in_r;
        self.lim_peaks[self.lim_pos] = in_l.abs().max(in_r.abs());
        self.lim_pos = (self.lim_pos + 1) % LIM_LOOKAHEAD;

        let win_peak = self.lim_peaks.iter().copied().fold(0.0_f32, f32::max);
        let target = if win_peak > LIM_CEILING { LIM_CEILING / win_peak } else { 1.0 };
        let coeff = if target < self.lim_gain { attack_a } else { release_a };
        self.lim_gain = self.lim_gain * coeff + target * (1.0 - coeff);

        (safety_ceiling(dl * self.lim_gain), safety_ceiling(dr * self.lim_gain))
    }

    pub fn render(
        &mut self,
        config: &DecoderConfig,
        meta: Option<&FrameMetadata>,
        interleaved: &[f32],
        out: &mut Vec<f32>,
    ) {
        let ch = usize::from(config.channels);
        let frames = usize::try_from(config.samples_per_channel).unwrap_or(0);
        out.resize(frames * 2, 0.0);
        out.fill(0.0);
        if ch == 0 || frames == 0 || interleaved.len() < frames * ch {
            return;
        }

        let inv_scale = 1.0_f32 / FLOAT_FULL_SCALE;
        let attack_a = (-1.0 / (0.00035 * self.sample_rate)).exp();
        let release_a = (-1.0 / (0.120 * self.sample_rate)).exp();

        if config.profile == CodecProfile::ChannelBased && config.channel_config == Some(ChannelConfig::Mono) {
            for t in 0..frames {
                let s = interleaved[t] * inv_scale;
                let (ol, or) = self.process_limiter(s, s, attack_a, release_a);
                out[t * 2] = ol;
                out[t * 2 + 1] = or;
            }
            return;
        }
        if config.profile == CodecProfile::ChannelBased && config.channel_config == Some(ChannelConfig::Stereo) {
            for t in 0..frames {
                let (ol, or) = self.process_limiter(
                    interleaved[t * 2] * inv_scale,
                    interleaved[t * 2 + 1] * inv_scale,
                    attack_a,
                    release_a,
                );
                out[t * 2] = ol;
                out[t * 2 + 1] = or;
            }
            return;
        }

        let mut layout: [(f32, f32, f32, bool); MAX_SOURCES] = [(0.0, 0.0, 0.0, false); MAX_SOURCES];
        fill_source_positions(config, meta, &mut layout);
        let mix_norm = compute_mix_norm(config);

        let bed_ch = usize::from(config.bed_channels);
        if self.mode == RenderMode::Stereo {
            for t in 0..frames {
                let row = &interleaved[t * ch..(t + 1) * ch];
                let (mut l, mut r) = (0.0_f32, 0.0_f32);
                for (i, &sample_raw) in row.iter().take(MAX_SOURCES).enumerate() {
                    let (az, el, gain, is_lfe) = layout[i];
                    if gain == 0.0 {
                        continue;
                    }
                    let s = sample_raw * inv_scale * gain * mix_norm;
                    if is_lfe {
                        l += s * 0.35;
                        r += s * 0.35;
                    } else {
                        let (gl, gr) = stereo_pan_gains(az, el, i < bed_ch);
                        l += s * gl;
                        r += s * gr;
                    }
                }
                let (ol, or) = self.process_limiter(l, r, attack_a, release_a);
                out[t * 2] = ol;
                out[t * 2 + 1] = or;
            }
            return;
        }

        // Binaural structural HRTF (Woodworth spherical-head ITD + head shadow IIR + elevation pinna cue).
        let delay_scale = self.sample_rate * 0.000_045; // head radius ~8.75cm => max ITD ~0.68ms
        let cross_delay = ((0.00032 * self.sample_rate).round() as usize).clamp(4, MAX_DELAY - 2);
        let lp_a = (-2.0 * PI * 2_800.0 / self.sample_rate).exp();
        let elev_a = (-2.0 * PI * 5_800.0 / self.sample_rate).exp();

        for t in 0..frames {
            let row = &interleaved[t * ch..(t + 1) * ch];
            let (mut l_sum, mut r_sum) = (0.0_f32, 0.0_f32);
            for (i, &sample_raw) in row.iter().take(MAX_SOURCES).enumerate() {
                let (az_deg, el_deg, gain, is_lfe) = layout[i];
                if gain == 0.0 {
                    continue;
                }
                let s = sample_raw * inv_scale * gain * mix_norm;
                if is_lfe {
                    l_sum += s * 0.35;
                    r_sum += s * 0.35;
                    continue;
                }

                let az = (az_deg.clamp(-180.0, 180.0)) * PI / 180.0;
                let el = (el_deg.clamp(-90.0, 90.0)) * PI / 180.0;
                let cos_el = el.cos();
                let sin_az = az.sin();
                // Standard audio convention: +azimuth is Left, -azimuth is Right.
                let lateral = (sin_az * cos_el).clamp(-1.0, 1.0);
                let itd_samples = (lateral.abs() + lateral.abs().asin()) * delay_scale * 7.5;
                let rear_atten = if az.cos() < 0.0 { 0.88 + 0.12 * (1.0 + az.cos()) } else { 1.0 };
                let height_atten = 1.0 - (el.abs() / (PI * 0.5)) * 0.12;

                // Constant-power head shadowing on contralateral ear + ipsilateral pinna presence.
                let shadow_strength = lateral.abs() * 0.42;
                let ild_ipsi = (0.71 + 0.24 * lateral.abs()) * rear_atten * height_atten;
                let ild_contra = (0.71 - 0.36 * lateral.abs()) * rear_atten * height_atten;

                let st = &mut self.states[i];
                // Elevation cue: subtle upper-band lift for overhead sources (sin(el) > 0).
                st.elev_l = st.elev_l * elev_a + s * (1.0 - elev_a);
                let elev_boost = s + (el.sin().max(0.0) * 0.12) * (s - st.elev_l);

                // Push into stereo delay rings so fractional ITD is clean without per-sample allocation.
                st.ring_l[st.pos] = elev_boost;
                st.ring_r[st.pos] = elev_boost;

                let (raw_l, raw_r) = if lateral >= 0.0 {
                    let dl = read_frac(&st.ring_l, st.pos, 1.0);
                    let dr = read_frac(&st.ring_r, st.pos, 1.0 + itd_samples);
                    st.lp_r = st.lp_r * lp_a + dr * (1.0 - lp_a);
                    let shadowed_r = dr * (1.0 - shadow_strength) + st.lp_r * shadow_strength;
                    (dl * ild_ipsi, shadowed_r * ild_contra)
                } else {
                    let dl = read_frac(&st.ring_l, st.pos, 1.0 + itd_samples);
                    let dr = read_frac(&st.ring_r, st.pos, 1.0);
                    st.lp_l = st.lp_l * lp_a + dl * (1.0 - lp_a);
                    let shadowed_l = dl * (1.0 - shadow_strength) + st.lp_l * shadow_strength;
                    (shadowed_l * ild_contra, dr * ild_ipsi)
                };
                st.pos = (st.pos + 1) % MAX_DELAY;
                l_sum += raw_l;
                r_sum += raw_r;
            }

            // Gentle acoustic crossfeed for natural headphone externalization.
            self.cross_l[self.cross_pos] = l_sum;
            self.cross_r[self.cross_pos] = r_sum;
            let xr = self.cross_r[(self.cross_pos + MAX_DELAY - cross_delay) % MAX_DELAY];
            let xl = self.cross_l[(self.cross_pos + MAX_DELAY - cross_delay) % MAX_DELAY];
            self.cross_pos = (self.cross_pos + 1) % MAX_DELAY;
            let (ol, or) = self.process_limiter(
                l_sum * 0.92 + xr * 0.08,
                r_sum * 0.92 + xl * 0.08,
                attack_a,
                release_a,
            );
            out[t * 2] = ol;
            out[t * 2 + 1] = or;
        }
    }
}

#[inline]
fn read_frac(ring: &[f32; MAX_DELAY], write_pos: usize, delay: f32) -> f32 {
    let clamped = delay.clamp(0.0, (MAX_DELAY - 2) as f32);
    let i0 = clamped.floor() as usize;
    let frac = clamped - i0 as f32;
    let p0 = (write_pos + MAX_DELAY - i0) % MAX_DELAY;
    let p1 = (p0 + MAX_DELAY - 1) % MAX_DELAY;
    ring[p0] * (1.0 - frac) + ring[p1] * frac
}

#[inline]
fn safety_ceiling(x: f32) -> f32 {
    if x.abs() <= 0.96 {
        x
    } else {
        x.signum() * (0.96 + 0.035 * ((x.abs() - 0.96) / 0.035).tanh())
    }
}

fn compute_mix_norm(config: &DecoderConfig) -> f32 {
    let ch_count = usize::from(config.channels).min(MAX_SOURCES);
    if config.profile == CodecProfile::Hoa {
        let eff_ch: f32 = 1.0
            + (1..ch_count)
                .map(|i| 0.4225 / (i as f32))
                .sum::<f32>();
        return 0.88 * (2.0_f32 / eff_ch.max(2.0)).sqrt();
    }
    let bed_count = if config.sound_bed_type == Some(SoundBedType::ObjectsOnly) {
        0
    } else {
        usize::from(config.bed_channels).min(ch_count)
    };
    let speakers = config.channel_config.map(bed_speaker_angles).unwrap_or(&[]);
    let n_lfe = (0..bed_count)
        .filter(|&i| speakers.get(i).map(|s| s.2).unwrap_or(false))
        .count();
    let n_full = ch_count.saturating_sub(n_lfe);
    let eff_ch = (n_full as f32) + 0.25 * (n_lfe as f32);
    0.88 * (2.0_f32 / eff_ch.max(2.0)).sqrt()
}

fn stereo_pan_gains(az_deg: f32, el_deg: f32, _is_bed: bool) -> (f32, f32) {
    let pan = (az_deg.clamp(-180.0, 180.0).to_radians().sin() * 1.15).clamp(-1.0, 1.0);
    let theta = (0.5 - pan * 0.5) * (PI * 0.5);
    let height_att = 1.0 - (el_deg.abs() / 90.0) * 0.18;
    let rear_att = if az_deg.abs() > 95.0 { 0.72 } else { 1.0 };
    let scale = height_att * rear_att;
    (theta.cos() * scale, theta.sin() * scale)
}

fn bed_speaker_angles(cfg: ChannelConfig) -> &'static [(f32, f32, bool)] {
    // (+azimuth = Left, -azimuth = Right, elevation in degrees, is_lfe)
    match cfg {
        ChannelConfig::Mono => &[(0.0, 0.0, false)],
        ChannelConfig::Stereo => &[(30.0, 0.0, false), (-30.0, 0.0, false)],
        ChannelConfig::Mc4_0 => &[(30.0, 0.0, false), (-30.0, 0.0, false), (110.0, 0.0, false), (-110.0, 0.0, false)],
        ChannelConfig::Mc5_1 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (110.0, 0.0, false), (-110.0, 0.0, false),
        ],
        ChannelConfig::Mc5_1_2 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (110.0, 0.0, false), (-110.0, 0.0, false), (45.0, 45.0, false), (-45.0, 45.0, false),
        ],
        ChannelConfig::Mc5_1_4 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (110.0, 0.0, false), (-110.0, 0.0, false), (45.0, 45.0, false), (-45.0, 45.0, false),
            (135.0, 45.0, false), (-135.0, 45.0, false),
        ],
        ChannelConfig::Mc7_1 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (95.0, 0.0, false), (-95.0, 0.0, false), (140.0, 0.0, false), (-140.0, 0.0, false),
        ],
        ChannelConfig::Mc7_1_2 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (95.0, 0.0, false), (-95.0, 0.0, false), (140.0, 0.0, false), (-140.0, 0.0, false),
            (45.0, 45.0, false), (-45.0, 45.0, false),
        ],
        ChannelConfig::Mc7_1_4 => &[
            (30.0, 0.0, false), (-30.0, 0.0, false), (0.0, 0.0, false), (0.0, 0.0, true),
            (95.0, 0.0, false), (-95.0, 0.0, false), (140.0, 0.0, false), (-140.0, 0.0, false),
            (45.0, 45.0, false), (-45.0, 45.0, false), (135.0, 45.0, false), (-135.0, 45.0, false),
        ],
        _ => &[],
    }
}

fn fill_source_positions(
    config: &DecoderConfig,
    meta: Option<&FrameMetadata>,
    out: &mut [(f32, f32, f32, bool); MAX_SOURCES],
) {
    let ch_count = usize::from(config.channels).min(MAX_SOURCES);
    let bed_count = if config.sound_bed_type == Some(SoundBedType::ObjectsOnly) {
        0
    } else {
        usize::from(config.bed_channels).min(ch_count)
    };

    if config.profile == CodecProfile::Hoa {
        // Basic virtual horizontal/height cardioid decode weights for ACN/SN3D HOA channels.
        // Fall back to balanced ambient spread so HOA1/2/3 renders cleanly without silence.
        out[0] = (0.0, 0.0, 1.0, false);
        for (i, slot) in out.iter_mut().enumerate().take(ch_count).skip(1) {
            let az = if i % 2 == 1 { 45.0 } else { -45.0 } * ((i as f32 + 1.0) * 0.5).min(3.0);
            *slot = (az, 0.0, 0.65 / (i as f32).sqrt(), false);
        }
        return;
    }

    let speakers = config.channel_config.map(bed_speaker_angles).unwrap_or(&[]);
    for i in 0..bed_count {
        if let Some(&(az, el, is_lfe)) = speakers.get(i) {
            out[i] = (az, el, 1.0, is_lfe);
        } else {
            out[i] = (0.0, 0.0, 0.85, false);
        }
    }

    // Object channels follow bed channels in Mixed profile.
    for i in bed_count..ch_count {
        let sign = if (i - bed_count) % 2 == 0 { 1.0 } else { -1.0 };
        out[i] = (sign * 45.0, 15.0, 1.0, false);
    }

    if let Some(frame_meta) = meta {
        if let Some(dyn_meta) = frame_meta.dynamic_metadata() {
            for obj in dyn_meta.objects.iter() {
                let ch_idx = usize::from(obj.transport_channel_reference);
                if ch_idx >= ch_count {
                    continue;
                }
                if obj.muted {
                    out[ch_idx].2 = 0.0;
                    continue;
                }
                if let Some(l1) = obj.level1 {
                    let (az, el) = match l1.position {
                        DynamicObjectPosition::Polar { azimuth, elevation, .. } => (azimuth, elevation),
                        DynamicObjectPosition::Cartesian { x, y, z } => {
                            let az = (-x).atan2(y.max(1e-4)).to_degrees();
                            let horiz = (x * x + y * y).sqrt().max(1e-4);
                            let el = z.atan2(horiz).to_degrees();
                            (az, el)
                        }
                    };
                    let gain = l1.gain.unwrap_or(1.0).clamp(0.0, 2.0);
                    out[ch_idx] = (az, el, gain, false);
                }
            }
        } else if let Some(stat) = frame_meta.static_metadata() {
            for ch in stat.basic.channels.iter() {
                let idx = usize::from(ch.index);
                if idx >= ch_count {
                    continue;
                }
                if let Some(pos) = ch.direct_speaker_position {
                    out[idx].0 = pos.azimuth;
                    out[idx].1 = pos.elevation;
                }
                if let Some(g) = ch.gain {
                    let linear = match g.unit {
                        MetadataGainUnit::Linear => g.value,
                        MetadataGainUnit::Decibels => 10.0_f32.powf(g.value / 20.0),
                    };
                    out[idx].2 = linear.clamp(0.0, 2.0);
                }
            }
        }
    }
}
