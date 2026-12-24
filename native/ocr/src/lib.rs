// SPDX-License-Identifier: GPL-3.0-or-later

//! `bc_ocr` — the native PP-OCRv6 OCR core for `BookCoverMatcher`.
//!
//! # Status (v2.5.0-dev.5, migration in progress — **not** complete)
//!
//! | Stage | State |
//! |---|---|
//! | charset + CTC decoding ([`dict`]) | done, tested |
//! | quad geometry + perspective crop ([`geom`]) | done, tested |
//! | RGBA image + resampling ([`image`]) | done, tested |
//! | detector preprocessing + DB post-processing ([`det`]) | done, tested |
//! | reading order ([`order`]) | done, tested |
//! | recogniser preprocessing/decoding ([`rec`]) | done, tested — 18,710 classes reconciled with the model |
//! | ONNX Runtime sessions + the full pipeline ([`engine`]) | done — verified on the host with the real models |
//! | JNI exports, Kotlin wiring | **not written** |
//!
//! The recognition dictionary is the model's own vocabulary: 18,708 characters + CTC blank + the
//! appended space class = the 18,710 classes the exported graph emits, so the recogniser's output
//! decodes into real text (English, Japanese, Traditional and Simplified Chinese) on the host.
//!
//! Nothing here is used by the Android application yet: `app/` loads no `libbc_ocr.so`, so the
//! shipped OCR engine is still the embedded-Python one. That is the rollback-safe state the
//! migration prompt requires until native inference is verified on a device.

pub mod det;
pub mod dict;
pub mod engine;
pub mod geom;
pub mod image;
#[cfg(feature = "jni")]
pub mod jni;
pub mod order;
pub mod rec;
pub mod registry;
pub mod wire;

/// The version recorded in logs and in the agent report, so a device log can be tied to a build.
pub const VERSION: &str = env!("CARGO_PKG_VERSION");

// The OCR graphs use binary32 inputs and scores. Only convert after calculating
// sizes and offsets as integers, so rounding cannot affect buffer lengths.
#[expect(
    clippy::cast_precision_loss,
    reason = "ONNX consumes f32 coordinates and scores, including the rounded mean of a large region"
)]
fn model_scalar(value: usize) -> f32 {
    value as f32
}

#[expect(
    clippy::cast_possible_truncation,
    clippy::cast_sign_loss,
    reason = "The caller chooses floor, ceil or round. The Rust float cast saturates negative coordinates to zero."
)]
fn pixel_index(rounded: f32) -> usize {
    rounded as usize
}

#[cfg(test)]
mod conversion_tests {
    use super::{model_scalar, pixel_index};

    #[test]
    fn clipped_pixels_and_maximum_camera_dimensions() {
        assert_eq!(pixel_index(-2.0), 0);
        assert_eq!(pixel_index(f32::NAN), 0);
        assert_eq!(pixel_index(model_scalar(8192)), 8192);
        assert_eq!(pixel_index(3.7_f32.ceil()), 4);
        assert_eq!(pixel_index(3.7_f32.floor()), 3);
    }
}
