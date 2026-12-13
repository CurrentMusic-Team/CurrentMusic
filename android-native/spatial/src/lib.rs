//! Native per-packet decoding. No network, credentials or normative AV3A assets are embedded here.
mod renderer;

use std::{fs::File, io::{Read, Seek, SeekFrom, Write}, panic::{catch_unwind, AssertUnwindSafe}};
use avs3a::{decode::BuiltinDecoder, mp4::{Av3aTrack, parse_sample}};
use jni::{JNIEnv, objects::{JByteArray, JClass, JString}, sys::{jbyteArray, jint, jlong}};
use openjoc_api::{BinauralConfig, OpenJocConfig, OpenJocPacket, OpenJocSession, RenderMode};
use renderer::SpatialRenderer;
use std::sync::OnceLock;

static JOC_HRTF: OnceLock<Vec<u8>> = OnceLock::new();

enum Decoder {
    Av3a { decoder: Option<BuiltinDecoder>, renderer: Option<SpatialRenderer>, pcm: Vec<f32> },
    Joc(OpenJocSession),
}
struct Handle {
    kind: jint,
    stereo: bool,
    decoder: Decoder,
}
fn new_decoder(kind: jint, stereo: bool) -> Result<Decoder, String> {
    match kind {
        1 => {
            if !avs3a::runtime_assets_ready() { return Err("臻音资源尚未就绪".into()); }
            Ok(Decoder::Av3a { decoder: None, renderer: None, pcm: Vec::new() })
        },
        2 if stereo => OpenJocSession::new(OpenJocConfig {
            render_mode: RenderMode::Stereo,
            speaker_layout: "2.0".into(),
            ..Default::default()
        }).map(Decoder::Joc).map_err(|e| e.to_string()),
        2 => OpenJocSession::new_with_hrtf_asset(OpenJocConfig {
            render_mode: RenderMode::Binaural,
            speaker_layout: "7.1.4".into(),
            binaural: Some(BinauralConfig::builtin_generic("7.1.4")),
            ..Default::default()
        }, JOC_HRTF.get().ok_or("双耳渲染资源尚未就绪")?).map(Decoder::Joc).map_err(|e| e.to_string()),
        _ => Err("未知空间音频编码".into()),
    }
}
fn pcm16(samples: &[f32]) -> Vec<u8> {
    let mut output = Vec::with_capacity(samples.len() * 2);
    for &v in samples { output.extend_from_slice(&((v.clamp(-1.0, 1.0) * 32767.0).round() as i16).to_le_bytes()); }
    output
}
fn fail(env: &mut JNIEnv, message: impl AsRef<str>) { let _ = env.throw_new("java/io/IOException", message.as_ref()); }

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_initializeHrtf(
    mut env: JNIEnv, _: JClass, packed: JByteArray,
) {
    if JOC_HRTF.get().is_some() { return; }
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<(), String> {
        let bytes = env.convert_byte_array(packed).map_err(|e| e.to_string())?;
        if bytes.len() > 20 * 1024 * 1024 { return Err("双耳资源过大".into()); }
        let restored = openjoc_hrtf_distribution::restore_ojhrtf(&bytes)?;
        let _ = JOC_HRTF.set(restored);
        Ok(())
    }));
    match result { Ok(Ok(())) => (), Ok(Err(e)) => fail(&mut env, e), Err(_) => fail(&mut env, "双耳资源初始化失败") }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_initializeAssets(
    mut env: JNIEnv, _: JClass, hyper: JByteArray, fd: JByteArray, mcr: JByteArray, hoa: JByteArray,
) {
    let result = (|| -> Result<(), String> {
        let h = env.convert_byte_array(hyper).map_err(|e| e.to_string())?;
        let f = env.convert_byte_array(fd).map_err(|e| e.to_string())?;
        let m = env.convert_byte_array(mcr).map_err(|e| e.to_string())?;
        let o = env.convert_byte_array(hoa).map_err(|e| e.to_string())?;
        avs3a::init_runtime_assets(&h, &f, &m, &o).map_err(String::from)
    })();
    if let Err(e) = result { fail(&mut env, e); }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_open(mut env: JNIEnv, _: JClass, kind: jint, stereo: jni::sys::jboolean) -> jlong {
    let stereo = stereo != 0;
    match catch_unwind(AssertUnwindSafe(|| new_decoder(kind, stereo))) {
        Ok(Ok(decoder)) => Box::into_raw(Box::new(Handle { kind, stereo, decoder })) as jlong,
        Ok(Err(e)) => { fail(&mut env, e); 0 },
        Err(_) => { fail(&mut env, "空间解码器初始化失败"); 0 },
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_decode(
    mut env: JNIEnv, _: JClass, handle: jlong, bytes: JByteArray, reset: jni::sys::jboolean,
) -> jbyteArray {
    if handle == 0 { fail(&mut env, "解码器已关闭"); return std::ptr::null_mut(); }
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<Vec<u8>, String> {
        let input = env.convert_byte_array(bytes).map_err(|e| e.to_string())?;
        if input.len() > 1024 * 1024 { return Err("压缩音频帧过大".into()); }
        // The Java SimpleDecoder owns this handle and serializes decode/reset/release.
        let state = unsafe { &mut *(handle as *mut Handle) };
        if reset != 0 { state.decoder = new_decoder(state.kind, state.stereo)?; }
        let mode = if state.stereo { renderer::RenderMode::Stereo } else { renderer::RenderMode::Binaural };
        match &mut state.decoder {
            Decoder::Av3a { decoder, renderer, pcm } => {
                let frame = parse_sample(&input, 0).map_err(|e| e.to_string())?;
                if decoder.is_none() {
                    let dec = BuiltinDecoder::configure(frame.header()).map_err(|e| e.to_string())?;
                    *renderer = Some(SpatialRenderer::new(mode, dec.config().sample_rate));
                    *decoder = Some(dec);
                }
                let dec = decoder.as_mut().ok_or("臻音解码器未初始化")?;
                let cfg = dec.config();
                pcm.resize(dec.sample_count().map_err(|e| e.to_string())?, 0.0);
                dec.decode_into_f32(&frame, pcm).map_err(|e| e.to_string())?;
                let mut output = Vec::new();
                renderer.as_mut().ok_or("臻音渲染器未初始化")?.render(&cfg, dec.last_metadata_values(), pcm, &mut output);
                Ok(pcm16(&output))
            },
            Decoder::Joc(session) => {
                session.push_packet(OpenJocPacket { data: &input, pts_samples: None, discontinuity: false, preroll: false })
                    .map_err(|e| e.to_string())?;
                let mut samples = Vec::new();
                while let Some(frame) = session.receive_frame() {
                    if frame.channel_count != 2 { return Err("空间解码返回了异常声道数".into()); }
                    samples.extend_from_slice(&frame.interleaved_f32);
                }
                Ok(pcm16(&samples))
            }
        }
    }));
    match result {
        Ok(Ok(pcm)) => match env.byte_array_from_slice(&pcm) {
            Ok(array) => array.into_raw(), Err(e) => { fail(&mut env, e.to_string()); std::ptr::null_mut() }
        },
        Ok(Err(e)) => { fail(&mut env, e); std::ptr::null_mut() },
        Err(_) => { fail(&mut env, "空间解码器无法处理此音轨"); std::ptr::null_mut() },
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_close(_: JNIEnv, _: JClass, handle: jlong) {
    if handle != 0 { unsafe { drop(Box::from_raw(handle as *mut Handle)); } }
}

/// Convert MP4 sample tables into a seekable packet stream. PCM remains streamed by Media3.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_rcst20_currentmusic_engine_NativeSpatial_packAv3a(
    mut env: JNIEnv, _: JClass, source: JString, destination: JString,
) {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<(), String> {
        let src: String = env.get_string(&source).map_err(|e| e.to_string())?.into();
        let dest: String = env.get_string(&destination).map_err(|e| e.to_string())?.into();
        let mut input = File::open(src).map_err(|e| e.to_string())?;
        let track = Av3aTrack::read_from(&mut input).map_err(|e| e.to_string())?;
        if track.samples().is_empty() || track.samples().len() > 100_000 { return Err("臻音样本数量异常".into()); }
        if track.edits().iter().any(|e| !e.is_identity()) { return Err("暂不支持此臻音编辑时间轴".into()); }
        let first = &track.samples()[0];
        if first.size > 1024 * 1024 { return Err("臻音首帧过大".into()); }
        input.seek(SeekFrom::Start(first.offset)).map_err(|e| e.to_string())?;
        let mut bytes = vec![0; first.size as usize]; input.read_exact(&mut bytes).map_err(|e| e.to_string())?;
        let first_frame = parse_sample(&bytes, 0).map_err(|e| e.to_string())?;
        let config = BuiltinDecoder::configure(first_frame.header()).map_err(|e| e.to_string())?.config();
        let mut output = File::create(dest).map_err(|e| e.to_string())?;
        output.write_all(b"CMAV3A01").map_err(|e| e.to_string())?;
        output.write_all(&config.sample_rate.to_be_bytes()).map_err(|e| e.to_string())?;
        output.write_all(&(track.samples().len() as u32).to_be_bytes()).map_err(|e| e.to_string())?;
        let timescale = u64::from(track.timescale()).max(1);
        output.write_all(&(track.duration() * 1_000_000 / timescale).to_be_bytes()).map_err(|e| e.to_string())?;
        let mut offset = 24 + track.samples().len() as u64 * 20;
        for sample in track.samples() {
            if sample.size > 1024 * 1024 { return Err("臻音压缩帧过大".into()); }
            output.write_all(&offset.to_be_bytes()).map_err(|e| e.to_string())?;
            output.write_all(&(sample.timestamp * 1_000_000 / timescale).to_be_bytes()).map_err(|e| e.to_string())?;
            output.write_all(&sample.size.to_be_bytes()).map_err(|e| e.to_string())?;
            offset += u64::from(sample.size);
        }
        for sample in track.samples() {
            input.seek(SeekFrom::Start(sample.offset)).map_err(|e| e.to_string())?;
            bytes.resize(sample.size as usize, 0); input.read_exact(&mut bytes).map_err(|e| e.to_string())?;
            output.write_all(&bytes).map_err(|e| e.to_string())?;
        }
        Ok(())
    }));
    match result { Ok(Ok(())) => (), Ok(Err(e)) => fail(&mut env, e), Err(_) => fail(&mut env, "臻音容器解析失败") }
}
