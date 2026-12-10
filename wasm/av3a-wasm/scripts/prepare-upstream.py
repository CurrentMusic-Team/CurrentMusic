#!/usr/bin/env python3
"""Prepare pinned 1254qwer/avs3a-rust checkout for clean-MIT single-threaded wasm32 compilation."""
from __future__ import annotations

import argparse
from pathlib import Path
import shutil


EXPECTED_COMMIT = "c3dee09e746ce35fef288ce185007f69f9aec14d"


def replace_once(text: str, old: str, new: str, label: str) -> str:
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"Expected 1 occurrence of {label}, found {count}")
    return text.replace(old, new, 1)


def patch_cargo_toml(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        'rayon = "1.12.0"\n',
        "",
        "rayon dependency",
    )
    bin_idx = text.find("[[bin]]")
    if bin_idx != -1:
        profile_idx = text.find("[profile.")
        if profile_idx == -1:
            text = text[:bin_idx]
        else:
            text = text[:bin_idx] + text[profile_idx:]
    text += '\n[target.\'cfg(not(target_arch = "wasm32"))\'.dependencies]\nrayon = "1.12.0"\n'
    path.write_text(text, encoding="utf-8")


def patch_mc_core(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        "use rayon::prelude::*;\n",
        '#[cfg(not(target_arch = "wasm32"))]\nuse rayon::prelude::*;\n',
        "rayon prelude import",
    )
    text = replace_once(
        text,
        "    neural_pool: rayon::ThreadPool,\n",
        '    #[cfg(not(target_arch = "wasm32"))]\n    neural_pool: rayon::ThreadPool,\n',
        "neural_pool field",
    )
    text = replace_once(
        text,
        """        let neural_pool = rayon::ThreadPoolBuilder::new()
            .num_threads(neural_worker_count())
            .thread_name(|index| format!("avs3a-neural-{index}"))
            .build()
            .map_err(|_| McCoreDecodeError::ThreadPoolBuild)?;""",
        """        #[cfg(not(target_arch = "wasm32"))]
        let neural_pool = rayon::ThreadPoolBuilder::new()
            .num_threads(neural_worker_count())
            .thread_name(|index| format!("avs3a-neural-{index}"))
            .build()
            .map_err(|_| McCoreDecodeError::ThreadPoolBuild)?;""",
        "neural_pool builder",
    )
    text = replace_once(
        text,
        "            neural_pool,\n",
        '            #[cfg(not(target_arch = "wasm32"))]\n            neural_pool,\n',
        "neural_pool struct init",
    )
    text = replace_once(
        text,
        """        self.neural_pool.install(|| {
            prepared[..channels]
                .par_iter_mut()
                .zip(self.neural[..channels].par_iter_mut())
                .enumerate()
                .for_each(|(channel, (slot, decoder))| {
                    let result = match neural_inputs[channel]
                        .expect("all active neural side information was validated")
                    {
                        ParsedNeuralQc::Main(input) if header.nn_type == NnType::Main => {
                            decoder.prepare_main(input).map_err(McCoreDecodeError::from)
                        }
                        ParsedNeuralQc::LowComplexity(input)
                            if header.nn_type == NnType::LowComplexity =>
                        {
                            decoder
                                .prepare_low_complexity(input)
                                .map_err(McCoreDecodeError::from)
                        }
                        _ => Err(McCoreDecodeError::UnexpectedNeuralProfile { channel }),
                    };
                    *slot = Some(result);
                });
        });""",
        """        #[cfg(not(target_arch = "wasm32"))]
        self.neural_pool.install(|| {
            prepared[..channels]
                .par_iter_mut()
                .zip(self.neural[..channels].par_iter_mut())
                .enumerate()
                .for_each(|(channel, (slot, decoder))| {
                    let result = match neural_inputs[channel]
                        .expect("all active neural side information was validated")
                    {
                        ParsedNeuralQc::Main(input) if header.nn_type == NnType::Main => {
                            decoder.prepare_main(input).map_err(McCoreDecodeError::from)
                        }
                        ParsedNeuralQc::LowComplexity(input)
                            if header.nn_type == NnType::LowComplexity =>
                        {
                            decoder
                                .prepare_low_complexity(input)
                                .map_err(McCoreDecodeError::from)
                        }
                        _ => Err(McCoreDecodeError::UnexpectedNeuralProfile { channel }),
                    };
                    *slot = Some(result);
                });
        });
        #[cfg(target_arch = "wasm32")]
        for (channel, (slot, decoder)) in prepared[..channels]
            .iter_mut()
            .zip(self.neural[..channels].iter_mut())
            .enumerate()
        {
            let result = match neural_inputs[channel]
                .expect("all active neural side information was validated")
            {
                ParsedNeuralQc::Main(input) if header.nn_type == NnType::Main => {
                    decoder.prepare_main(input).map_err(McCoreDecodeError::from)
                }
                ParsedNeuralQc::LowComplexity(input)
                    if header.nn_type == NnType::LowComplexity =>
                {
                    decoder
                        .prepare_low_complexity(input)
                        .map_err(McCoreDecodeError::from)
                }
                _ => Err(McCoreDecodeError::UnexpectedNeuralProfile { channel }),
            };
            *slot = Some(result);
        }""",
        "prepare neural pass",
    )
    text = replace_once(
        text,
        """        self.neural_pool.install(|| {
            prepared_ok[..channels]
                .par_iter_mut()
                .zip(self.neural[..channels].par_iter_mut())
                .zip(self.spectra[..channels].par_iter_mut())
                .zip(channel_randoms[..channels].par_iter_mut())
                .zip(neural_diagnostics[..channels].par_iter_mut())
                .zip(finish_errors[..channels].par_iter_mut())
                .for_each(
                    |(((((prepared, decoder), spectrum), random), diagnostics), error)| {
                        match decoder.finish_prepared(
                            prepared
                                .take()
                                .expect("every active channel has prepared neural data"),
                            random,
                        ) {
                            Ok(decoded) => {
                                *diagnostics = Some(decoded.diagnostics());
                                spectrum.copy_from_slice(decoded.spectrum());
                            }
                            Err(failure) => *error = Some(failure.into()),
                        }
                    },
                );
        });""",
        """        #[cfg(not(target_arch = "wasm32"))]
        self.neural_pool.install(|| {
            prepared_ok[..channels]
                .par_iter_mut()
                .zip(self.neural[..channels].par_iter_mut())
                .zip(self.spectra[..channels].par_iter_mut())
                .zip(channel_randoms[..channels].par_iter_mut())
                .zip(neural_diagnostics[..channels].par_iter_mut())
                .zip(finish_errors[..channels].par_iter_mut())
                .for_each(
                    |(((((prepared, decoder), spectrum), random), diagnostics), error)| {
                        match decoder.finish_prepared(
                            prepared
                                .take()
                                .expect("every active channel has prepared neural data"),
                            random,
                        ) {
                            Ok(decoded) => {
                                *diagnostics = Some(decoded.diagnostics());
                                spectrum.copy_from_slice(decoded.spectrum());
                            }
                            Err(failure) => *error = Some(failure.into()),
                        }
                    },
                );
        });
        #[cfg(target_arch = "wasm32")]
        for ((((prepared, decoder), spectrum), random), (diagnostics, error)) in prepared_ok[..channels]
            .iter_mut()
            .zip(self.neural[..channels].iter_mut())
            .zip(self.spectra[..channels].iter_mut())
            .zip(channel_randoms[..channels].iter_mut())
            .zip(
                neural_diagnostics[..channels]
                    .iter_mut()
                    .zip(finish_errors[..channels].iter_mut()),
            )
        {
            match decoder.finish_prepared(
                prepared
                    .take()
                    .expect("every active channel has prepared neural data"),
                random,
            ) {
                Ok(decoded) => {
                    *diagnostics = Some(decoded.diagnostics());
                    spectrum.copy_from_slice(decoded.spectrum());
                }
                Err(failure) => *error = Some(failure.into()),
            }
        }""",
        "finish neural pass",
    )
    path.write_text(text, encoding="utf-8")


FNV_HELPER = """
fn check_fnv1a(bytes: &[u8], expected: u64) -> bool {
    let mut hash = 0xcbf2_9ce4_8422_2325_u64;
    for &byte in bytes {
        hash = (hash ^ u64::from(byte)).wrapping_mul(0x100_0000_01b3);
    }
    hash == expected
}
"""


def patch_builtin_model(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        """static BUILTIN_MODEL_BYTES: &[u8; BUILTIN_MODEL_LEN] =
    include_bytes!("../assets/avs3a_hyper_model.bin");
static BUILTIN_MODEL: OnceLock<Result<NeuralModel, ModelError>> = OnceLock::new();

/// Plaintext bytes of the AVS3-P3 hyper-prior model shipped with the C
/// reference implementation.
pub fn builtin_model_bytes() -> &'static [u8; BUILTIN_MODEL_LEN] {
    BUILTIN_MODEL_BYTES
}

/// Parse the built-in model once per process and share its immutable weights
/// between decoder instances.
pub fn builtin_neural_model() -> Result<&'static NeuralModel, ModelError> {
    match BUILTIN_MODEL.get_or_init(|| {
        NeuralModel::from_bytes(
            BUILTIN_MODEL_BYTES,
            NeuralModelType::Hyper,
            ModelEncoding::Plain,
        )
    }) {
        Ok(model) => Ok(model),
        Err(error) => Err(error.clone()),
    }
}""",
        FNV_HELPER
        + """
static BUILTIN_MODEL_BYTES: OnceLock<Box<[u8; BUILTIN_MODEL_LEN]>> = OnceLock::new();
static BUILTIN_MODEL: OnceLock<Result<NeuralModel, ModelError>> = OnceLock::new();

pub(crate) fn set_builtin_model_bytes(bytes: &[u8]) -> Result<(), &'static str> {
    let boxed: Box<[u8; BUILTIN_MODEL_LEN]> = bytes
        .to_vec()
        .into_boxed_slice()
        .try_into()
        .map_err(|_| "invalid AV3A hyper model size")?;
    if !check_fnv1a(&boxed[..], BUILTIN_MODEL_FNV1A) {
        return Err("invalid AV3A hyper model checksum");
    }
    if BUILTIN_MODEL_BYTES.get().is_none() {
        let _ = BUILTIN_MODEL_BYTES.set(boxed);
    }
    Ok(())
}

pub(crate) fn has_builtin_model_bytes() -> bool {
    BUILTIN_MODEL_BYTES.get().is_some()
}

pub fn builtin_model_bytes() -> &'static [u8; BUILTIN_MODEL_LEN] {
    BUILTIN_MODEL_BYTES.get().expect("AV3A hyper model not initialized")
}

pub fn builtin_neural_model() -> Result<&'static NeuralModel, ModelError> {
    let bytes = BUILTIN_MODEL_BYTES.get().ok_or(ModelError::UnexpectedEof {
        position: 0,
        requested: BUILTIN_MODEL_LEN,
        available: 0,
    })?;
    match BUILTIN_MODEL.get_or_init(|| {
        NeuralModel::from_bytes(&bytes[..], NeuralModelType::Hyper, ModelEncoding::Plain)
    }) {
        Ok(model) => Ok(model),
        Err(error) => Err(error.clone()),
    }
}""",
        "builtin_model runtime asset",
    )
    path.write_text(text, encoding="utf-8")


def patch_fd_shaping(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        'const FD_TABLE_BYTES: &[u8; FD_TABLE_BYTES_LEN] = include_bytes!("../assets/avs3a_fd_tables.bin");',
        "static FD_TABLE_BYTES: std::sync::OnceLock<Box<[u8; FD_TABLE_BYTES_LEN]>> = std::sync::OnceLock::new();\n"
        + FNV_HELPER
        + """
pub(crate) fn set_fd_table_bytes(bytes: &[u8]) -> Result<(), &'static str> {
    let boxed: Box<[u8; FD_TABLE_BYTES_LEN]> = bytes
        .to_vec()
        .into_boxed_slice()
        .try_into()
        .map_err(|_| "invalid AV3A FD table size")?;
    if !check_fnv1a(&boxed[..], FD_TABLE_FNV1A) {
        return Err("invalid AV3A FD table checksum");
    }
    if FD_TABLE_BYTES.get().is_none() {
        let _ = FD_TABLE_BYTES.set(boxed);
    }
    Ok(())
}

pub(crate) fn has_fd_table_bytes() -> bool {
    FD_TABLE_BYTES.get().is_some()
}""",
        "fd_tables static",
    )
    text = replace_once(
        text,
        "pub fn fd_table_bytes() -> &'static [u8; FD_TABLE_BYTES_LEN] {\n    FD_TABLE_BYTES\n}",
        "pub fn fd_table_bytes() -> &'static [u8; FD_TABLE_BYTES_LEN] {\n    FD_TABLE_BYTES.get().expect(\"AV3A FD tables not initialized\")\n}",
        "fd_table_bytes accessor",
    )
    text = replace_once(
        text,
        """#[inline]
fn table_value(table_offset: usize, index: usize) -> f32 {
    let byte = (table_offset + index) * 4;
    f32::from_le_bytes([
        FD_TABLE_BYTES[byte],
        FD_TABLE_BYTES[byte + 1],
        FD_TABLE_BYTES[byte + 2],
        FD_TABLE_BYTES[byte + 3],
    ])
}""",
        """#[inline]
fn table_value(table_offset: usize, index: usize) -> f32 {
    let bytes = fd_table_bytes();
    let byte = (table_offset + index) * 4;
    f32::from_le_bytes([
        bytes[byte],
        bytes[byte + 1],
        bytes[byte + 2],
        bytes[byte + 3],
    ])
}""",
        "fd table_value lookup",
    )
    path.write_text(text, encoding="utf-8")


def patch_mcr(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        """const MCR_ROTATION_BYTES: &[u8; MCR_ROTATION_BYTES_LEN] =
    include_bytes!("../assets/avs3a_mcr_rotations.bin");""",
        "static MCR_ROTATION_BYTES: std::sync::OnceLock<Box<[u8; MCR_ROTATION_BYTES_LEN]>> = std::sync::OnceLock::new();\n"
        + FNV_HELPER
        + """
pub(crate) fn set_mcr_rotation_bytes(bytes: &[u8]) -> Result<(), &'static str> {
    let boxed: Box<[u8; MCR_ROTATION_BYTES_LEN]> = bytes
        .to_vec()
        .into_boxed_slice()
        .try_into()
        .map_err(|_| "invalid AV3A MCR rotation table size")?;
    if !check_fnv1a(&boxed[..], MCR_ROTATION_FNV1A) {
        return Err("invalid AV3A MCR rotation table checksum");
    }
    if MCR_ROTATION_BYTES.get().is_none() {
        let _ = MCR_ROTATION_BYTES.set(boxed);
    }
    Ok(())
}

pub(crate) fn has_mcr_rotation_bytes() -> bool {
    MCR_ROTATION_BYTES.get().is_some()
}""",
        "mcr_rotation static",
    )
    text = replace_once(
        text,
        "pub fn mcr_rotation_bytes() -> &'static [u8; MCR_ROTATION_BYTES_LEN] {\n    MCR_ROTATION_BYTES\n}",
        "pub fn mcr_rotation_bytes() -> &'static [u8; MCR_ROTATION_BYTES_LEN] {\n    MCR_ROTATION_BYTES.get().expect(\"AV3A MCR table not initialized\")\n}",
        "mcr_rotation accessor",
    )
    text = replace_once(
        text,
        """    let offset = angle * ROTATION_BYTES_PER_ANGLE;
    let cosine = f32::from_le_bytes(
        MCR_ROTATION_BYTES[offset..offset + 4]
            .try_into()
            .expect("validated MCR rotation asset offset"),
    );
    let sine = f32::from_le_bytes(
        MCR_ROTATION_BYTES[offset + 4..offset + 8]
            .try_into()
            .expect("validated MCR rotation asset offset"),
    );""",
        """    let bytes = mcr_rotation_bytes();
    let offset = angle * ROTATION_BYTES_PER_ANGLE;
    let cosine = f32::from_le_bytes(
        bytes[offset..offset + 4]
            .try_into()
            .expect("validated MCR rotation asset offset"),
    );
    let sine = f32::from_le_bytes(
        bytes[offset + 4..offset + 8]
            .try_into()
            .expect("validated MCR rotation asset offset"),
    );""",
        "mcr rotation lookup",
    )
    path.write_text(text, encoding="utf-8")


def patch_hoa_synthesis(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    text = replace_once(
        text,
        """const HOA_SPATIAL_TABLE_BYTES: &[u8; HOA_SPATIAL_TABLE_BYTES_LEN] =
    include_bytes!("../assets/avs3a_hoa_spatial_tables.bin");

pub fn hoa_spatial_table_bytes() -> &'static [u8; HOA_SPATIAL_TABLE_BYTES_LEN] {
    HOA_SPATIAL_TABLE_BYTES
}""",
        "static HOA_SPATIAL_TABLE_BYTES: std::sync::OnceLock<Box<[u8; HOA_SPATIAL_TABLE_BYTES_LEN]>> = std::sync::OnceLock::new();\n"
        + FNV_HELPER
        + """
pub(crate) fn set_hoa_spatial_table_bytes(bytes: &[u8]) -> Result<(), &'static str> {
    let boxed: Box<[u8; HOA_SPATIAL_TABLE_BYTES_LEN]> = bytes
        .to_vec()
        .into_boxed_slice()
        .try_into()
        .map_err(|_| "invalid AV3A HOA table size")?;
    if !check_fnv1a(&boxed[..], HOA_SPATIAL_TABLE_FNV1A) {
        return Err("invalid AV3A HOA table checksum");
    }
    if HOA_SPATIAL_TABLE_BYTES.get().is_none() {
        let _ = HOA_SPATIAL_TABLE_BYTES.set(boxed);
    }
    Ok(())
}

pub(crate) fn has_hoa_spatial_table_bytes() -> bool {
    HOA_SPATIAL_TABLE_BYTES.get().is_some()
}

pub fn hoa_spatial_table_bytes() -> &'static [u8; HOA_SPATIAL_TABLE_BYTES_LEN] {
    HOA_SPATIAL_TABLE_BYTES.get().expect("AV3A HOA tables not initialized")
}""",
        "hoa_spatial static",
    )
    text = replace_once(
        text,
        """fn hoa_angle_pair(index: usize) -> [usize; 2] {
    debug_assert!(index < HOA_BASIS_TABLE_LEN);
    let offset = index * 2 * core::mem::size_of::<i16>();
    [
        usize::try_from(i16::from_le_bytes([
            HOA_SPATIAL_TABLE_BYTES[offset],
            HOA_SPATIAL_TABLE_BYTES[offset + 1],
        ]))
        .expect("normative HOA azimuth index is nonnegative"),
        usize::try_from(i16::from_le_bytes([
            HOA_SPATIAL_TABLE_BYTES[offset + 2],
            HOA_SPATIAL_TABLE_BYTES[offset + 3],
        ]))
        .expect("normative HOA elevation index is nonnegative"),
    ]
}

fn sine_table(index: usize) -> f32 {
    debug_assert!(index < HOA_SIN_TABLE_LEN);
    let offset = HOA_ANGLE_BYTES + index * core::mem::size_of::<f32>();
    f32::from_le_bytes([
        HOA_SPATIAL_TABLE_BYTES[offset],
        HOA_SPATIAL_TABLE_BYTES[offset + 1],
        HOA_SPATIAL_TABLE_BYTES[offset + 2],
        HOA_SPATIAL_TABLE_BYTES[offset + 3],
    ])
}""",
        """fn hoa_angle_pair(index: usize) -> [usize; 2] {
    debug_assert!(index < HOA_BASIS_TABLE_LEN);
    let bytes = hoa_spatial_table_bytes();
    let offset = index * 2 * core::mem::size_of::<i16>();
    [
        usize::try_from(i16::from_le_bytes([bytes[offset], bytes[offset + 1]]))
            .expect("normative HOA azimuth index is nonnegative"),
        usize::try_from(i16::from_le_bytes([bytes[offset + 2], bytes[offset + 3]]))
            .expect("normative HOA elevation index is nonnegative"),
    ]
}

fn sine_table(index: usize) -> f32 {
    debug_assert!(index < HOA_SIN_TABLE_LEN);
    let bytes = hoa_spatial_table_bytes();
    let offset = HOA_ANGLE_BYTES + index * core::mem::size_of::<f32>();
    f32::from_le_bytes([
        bytes[offset],
        bytes[offset + 1],
        bytes[offset + 2],
        bytes[offset + 3],
    ])
}""",
        "hoa angle and sine lookups",
    )
    path.write_text(text, encoding="utf-8")


def patch_lib_rs(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    addition = """
pub fn init_runtime_assets(
    hyper_model: &[u8],
    fd_tables: &[u8],
    mcr_rotations: &[u8],
    hoa_tables: &[u8],
) -> Result<(), &'static str> {
    crate::builtin_model::set_builtin_model_bytes(hyper_model)?;
    crate::fd_shaping::set_fd_table_bytes(fd_tables)?;
    crate::mcr::set_mcr_rotation_bytes(mcr_rotations)?;
    crate::hoa_synthesis::set_hoa_spatial_table_bytes(hoa_tables)?;
    Ok(())
}

pub fn runtime_assets_ready() -> bool {
    crate::builtin_model::has_builtin_model_bytes()
        && crate::fd_shaping::has_fd_table_bytes()
        && crate::mcr::has_mcr_rotation_bytes()
        && crate::hoa_synthesis::has_hoa_spatial_table_bytes()
}
"""
    path.write_text(text + addition, encoding="utf-8")


def prepare(src: Path, dest: Path) -> None:
    if dest.exists():
        shutil.rmtree(dest)
    shutil.copytree(src, dest, ignore=shutil.ignore_patterns(".git", "target", "assets", "examples", "tests"))
    patch_cargo_toml(dest / "Cargo.toml")
    patch_mc_core(dest / "src" / "mc_core.rs")
    patch_builtin_model(dest / "src" / "builtin_model.rs")
    patch_fd_shaping(dest / "src" / "fd_shaping.rs")
    patch_mcr(dest / "src" / "mcr.rs")
    patch_hoa_synthesis(dest / "src" / "hoa_synthesis.rs")
    patch_lib_rs(dest / "src" / "lib.rs")
    for p in dest.rglob("*.bin"):
        p.unlink()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Checkout of 1254qwer/avs3a-rust")
    parser.add_argument("dest", type=Path, help="Output vendor-avs3a directory")
    args = parser.parse_args()
    prepare(args.source, args.dest)
    print(f"Prepared pure-MIT avs3a crate at {args.dest} (commit pin {EXPECTED_COMMIT[:12]})")
