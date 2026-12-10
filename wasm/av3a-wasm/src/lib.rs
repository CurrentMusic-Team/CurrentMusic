#![allow(unsafe_code)]

mod renderer;

use std::alloc::{Layout, alloc, dealloc};
use std::slice;
use std::sync::Mutex;

use avs3a::decode::{BuiltinDecoder, DecoderConfig};
use avs3a::stream::{FrameStream, StreamEvent};
use renderer::{RenderMode, SpatialRenderer};

static LAST_ERROR: Mutex<String> = Mutex::new(String::new());

fn set_error(msg: impl Into<String>) {
    if let Ok(mut guard) = LAST_ERROR.lock() {
        *guard = msg.into();
    }
}

pub struct WasmDecoderState {
    mode: RenderMode,
    framer: FrameStream,
    decoder: Option<BuiltinDecoder>,
    config: Option<DecoderConfig>,
    renderer: Option<SpatialRenderer>,
    raw_pcm: Vec<f32>,
    out_pcm: Vec<f32>,
}

impl WasmDecoderState {
    fn new(mode: RenderMode) -> Self {
        Self {
            mode,
            framer: FrameStream::new(),
            decoder: None,
            config: None,
            renderer: None,
            raw_pcm: Vec::new(),
            out_pcm: Vec::new(),
        }
    }

    fn reset(&mut self) -> Result<(), String> {
        self.framer.clear();
        self.out_pcm.clear();
        if let Some(dec) = self.decoder.as_mut() {
            dec.reset().map_err(|e| format!("reset failed: {e}"))?;
        }
        if let Some(ren) = self.renderer.as_mut() {
            ren.reset();
        }
        Ok(())
    }

    fn decode_access_unit(&mut self, bytes: &[u8]) -> Result<usize, String> {
        self.out_pcm.clear();
        self.framer.clear();
        let mut events = self
            .framer
            .push(bytes)
            .map_err(|e| format!("frame stream error: {e}"))?;
        events.extend(
            self.framer
                .finish()
                .map_err(|e| format!("frame finish error: {e}"))?,
        );

        let Some(frame) = events.into_iter().find_map(|ev| match ev {
            StreamEvent::Frame(f) => Some(f),
            StreamEvent::Skipped { .. } => None,
        }) else {
            return Err("access unit contained no valid AV3A frame".into());
        };

        if self.decoder.is_none() {
            let dec = BuiltinDecoder::configure(frame.header())
                .map_err(|e| format!("decoder configure failed: {e}"))?;
            let cfg = dec.config();
            let sample_count = dec
                .sample_count()
                .map_err(|e| format!("invalid sample count: {e}"))?;
            self.raw_pcm.resize(sample_count, 0.0);
            self.renderer = Some(SpatialRenderer::new(self.mode, cfg.sample_rate));
            self.config = Some(cfg);
            self.decoder = Some(dec);
        }

        let dec = self.decoder.as_mut().expect("decoder initialized");
        let cfg = self.config.expect("config initialized");
        if self.raw_pcm.len() != dec.sample_count().map_err(|e| format!("{e}"))? {
            self.raw_pcm
                .resize(dec.sample_count().map_err(|e| format!("{e}"))?, 0.0);
        }

        dec.decode_into_f32(&frame, &mut self.raw_pcm)
            .map_err(|e| format!("decode failed: {e}"))?;

        let meta = dec.last_metadata_values();
        self.renderer
            .as_mut()
            .expect("renderer initialized")
            .render(&cfg, meta, &self.raw_pcm, &mut self.out_pcm);

        Ok(self.out_pcm.len())
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_alloc(size: usize) -> *mut u8 {
    let Ok(layout) = Layout::from_size_align(size.max(1), 16) else {
        return std::ptr::null_mut();
    };
    unsafe { alloc(layout) }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_dealloc(ptr: *mut u8, size: usize) {
    if ptr.is_null() {
        return;
    }
    if let Ok(layout) = Layout::from_size_align(size.max(1), 16) {
        unsafe { dealloc(ptr, layout) };
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_last_error_ptr() -> *const u8 {
    LAST_ERROR
        .lock()
        .map(|g| g.as_ptr())
        .unwrap_or(std::ptr::null())
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_last_error_len() -> usize {
    LAST_ERROR.lock().map(|g| g.len()).unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_init_assets(
    hyper_ptr: *const u8,
    hyper_len: usize,
    fd_ptr: *const u8,
    fd_len: usize,
    mcr_ptr: *const u8,
    mcr_len: usize,
    hoa_ptr: *const u8,
    hoa_len: usize,
) -> i32 {
    if hyper_ptr.is_null() || fd_ptr.is_null() || mcr_ptr.is_null() || hoa_ptr.is_null() {
        set_error("null asset buffer pointer");
        return -1;
    }
    let hyper = unsafe { slice::from_raw_parts(hyper_ptr, hyper_len) };
    let fd = unsafe { slice::from_raw_parts(fd_ptr, fd_len) };
    let mcr = unsafe { slice::from_raw_parts(mcr_ptr, mcr_len) };
    let hoa = unsafe { slice::from_raw_parts(hoa_ptr, hoa_len) };
    match avs3a::init_runtime_assets(hyper, fd, mcr, hoa) {
        Ok(()) => 0,
        Err(msg) => {
            set_error(msg);
            -1
        }
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_create(render_mode: u32) -> *mut WasmDecoderState {
    if !avs3a::runtime_assets_ready() {
        set_error("AV3A runtime assets have not been initialized");
        return std::ptr::null_mut();
    }
    Box::into_raw(Box::new(WasmDecoderState::new(RenderMode::from_u32(
        render_mode,
    ))))
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_destroy(ptr: *mut WasmDecoderState) {
    if !ptr.is_null() {
        unsafe { drop(Box::from_raw(ptr)) };
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_reset(ptr: *mut WasmDecoderState) -> i32 {
    let Some(state) = (unsafe { ptr.as_mut() }) else {
        set_error("null decoder handle");
        return -1;
    };
    match state.reset() {
        Ok(()) => 0,
        Err(msg) => {
            set_error(msg);
            -1
        }
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_decode_frame(
    ptr: *mut WasmDecoderState,
    data_ptr: *const u8,
    data_len: usize,
) -> i32 {
    let Some(state) = (unsafe { ptr.as_mut() }) else {
        set_error("null decoder handle");
        return -1;
    };
    if data_ptr.is_null() || data_len == 0 {
        set_error("empty access unit");
        return -1;
    }
    let bytes = unsafe { slice::from_raw_parts(data_ptr, data_len) };
    match state.decode_access_unit(bytes) {
        Ok(samples) => samples as i32,
        Err(msg) => {
            set_error(msg);
            -1
        }
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_pcm_ptr(ptr: *const WasmDecoderState) -> *const f32 {
    unsafe { ptr.as_ref() }
        .map(|s| s.out_pcm.as_ptr())
        .unwrap_or(std::ptr::null())
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_pcm_len(ptr: *const WasmDecoderState) -> usize {
    unsafe { ptr.as_ref() }.map(|s| s.out_pcm.len()).unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_sample_rate(ptr: *const WasmDecoderState) -> u32 {
    unsafe { ptr.as_ref() }
        .and_then(|s| s.config.map(|c| c.sample_rate))
        .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_input_channels(ptr: *const WasmDecoderState) -> u32 {
    unsafe { ptr.as_ref() }
        .and_then(|s| s.config.map(|c| u32::from(c.channels)))
        .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn av3a_wasm_decoder_warmup_frames(ptr: *const WasmDecoderState) -> u32 {
    unsafe { ptr.as_ref() }
        .and_then(|s| s.decoder.as_ref().map(|d| d.warmup_frames() as u32))
        .unwrap_or(1)
}
