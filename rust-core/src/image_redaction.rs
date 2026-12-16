//! Bounded RGBA raster redaction primitives.
//!
//! This module operates on decoded, in-memory RGBA8 pixels. It does not
//! decode image files, remove metadata, or write output files. Callers must
//! use a safe decoder, strip metadata on export, and verify the exported file.

use std::error::Error;
use std::fmt;

/// Maximum accepted raster size (100 megapixels).
pub const MAX_IMAGE_PIXELS: u64 = 100_000_000;

/// A rectangular region in pixel coordinates.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RedactionRegion {
    pub x: u32,
    pub y: u32,
    pub width: u32,
    pub height: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ImageRedactionError {
    EmptyImage,
    ImageTooLarge,
    BufferLengthMismatch,
    InvalidBlockSize,
    EmptyRegion,
    RegionOutOfBounds,
    DimensionOverflow,
}

impl fmt::Display for ImageRedactionError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        let message = match self {
            Self::EmptyImage => "image dimensions must be non-zero",
            Self::ImageTooLarge => "image exceeds the configured pixel limit",
            Self::BufferLengthMismatch => "RGBA buffer length does not match image dimensions",
            Self::InvalidBlockSize => "pixelation block size must be between 2 and 256",
            Self::EmptyRegion => "redaction regions must have non-zero dimensions",
            Self::RegionOutOfBounds => "redaction region extends beyond the image",
            Self::DimensionOverflow => "image dimensions overflow the supported address space",
        };
        f.write_str(message)
    }
}

impl Error for ImageRedactionError {}

/// Pixelates each selected rectangle in a tightly packed RGBA8 buffer.
///
/// Returns a new buffer; input is never modified. Rectangles are validated
/// before processing. Pixelation is visual obfuscation, not cryptographic
/// erasure: use opaque replacement for high-risk data.
pub fn pixelate_rgba8(
    input: &[u8],
    image_width: u32,
    image_height: u32,
    regions: &[RedactionRegion],
    block_size: u32,
) -> Result<Vec<u8>, ImageRedactionError> {
    if image_width == 0 || image_height == 0 {
        return Err(ImageRedactionError::EmptyImage);
    }

    let pixel_count = u64::from(image_width)
        .checked_mul(u64::from(image_height))
        .ok_or(ImageRedactionError::DimensionOverflow)?;
    if pixel_count > MAX_IMAGE_PIXELS {
        return Err(ImageRedactionError::ImageTooLarge);
    }

    let expected_len = usize::try_from(pixel_count)
        .ok()
        .and_then(|count| count.checked_mul(4))
        .ok_or(ImageRedactionError::DimensionOverflow)?;
    if input.len() != expected_len {
        return Err(ImageRedactionError::BufferLengthMismatch);
    }
    if !(2..=256).contains(&block_size) {
        return Err(ImageRedactionError::InvalidBlockSize);
    }

    // Validate all regions before processing, so invalid requests fail
    // atomically without returning a partially processed image.
    for region in regions {
        if region.width == 0 || region.height == 0 {
            return Err(ImageRedactionError::EmptyRegion);
        }
        let right = region.x.checked_add(region.width)
            .ok_or(ImageRedactionError::RegionOutOfBounds)?;
        let bottom = region.y.checked_add(region.height)
            .ok_or(ImageRedactionError::RegionOutOfBounds)?;
        if right > image_width || bottom > image_height {
            return Err(ImageRedactionError::RegionOutOfBounds);
        }
    }

    let mut output = input.to_vec();
    let stride = usize::try_from(image_width)
        .map_err(|_| ImageRedactionError::DimensionOverflow)?;

    for region in regions {
        let region_bottom = region.y + region.height;
        let region_right = region.x + region.width;
        let mut block_y = region.y;
        while block_y < region_bottom {
            let block_bottom = (block_y + block_size).min(region_bottom);
            let mut block_x = region.x;
            while block_x < region_right {
                let block_right = (block_x + block_size).min(region_right);
                let mut sums = [0_u64; 4];
                let mut count = 0_u64;

                for y in block_y..block_bottom {
                    for x in block_x..block_right {
                        let offset = (y as usize * stride + x as usize) * 4;
                        for channel in 0..4 {
                            sums[channel] += u64::from(input[offset + channel]);
                        }
                        count += 1;
                    }
                }

                let average = [
                    (sums[0] / count) as u8,
                    (sums[1] / count) as u8,
                    (sums[2] / count) as u8,
                    (sums[3] / count) as u8,
                ];
                for y in block_y..block_bottom {
                    for x in block_x..block_right {
                        let offset = (y as usize * stride + x as usize) * 4;
                        output[offset..offset + 4].copy_from_slice(&average);
                    }
                }
                block_x = block_right;
            }
            block_y = block_bottom;
        }
    }

    Ok(output)
}


/// Replaces every pixel in each selected rectangle with an opaque solid RGBA
/// colour. The alpha channel is forced to 255, so transparent source pixels
/// cannot reveal content beneath the redaction when composited.
///
/// Returns a new buffer and leaves the source untouched. This is a stronger
/// visual redaction primitive than pixelation, but callers must still export
/// a fresh flattened image, strip metadata, and verify the saved artifact.
pub fn fill_rgba8(
    input: &[u8],
    image_width: u32,
    image_height: u32,
    regions: &[RedactionRegion],
    mut colour: [u8; 4],
) -> Result<Vec<u8>, ImageRedactionError> {
    if image_width == 0 || image_height == 0 {
        return Err(ImageRedactionError::EmptyImage);
    }

    let pixel_count = u64::from(image_width)
        .checked_mul(u64::from(image_height))
        .ok_or(ImageRedactionError::DimensionOverflow)?;
    if pixel_count > MAX_IMAGE_PIXELS {
        return Err(ImageRedactionError::ImageTooLarge);
    }

    let expected_len = usize::try_from(pixel_count)
        .ok()
        .and_then(|count| count.checked_mul(4))
        .ok_or(ImageRedactionError::DimensionOverflow)?;
    if input.len() != expected_len {
        return Err(ImageRedactionError::BufferLengthMismatch);
    }

    for region in regions {
        if region.width == 0 || region.height == 0 {
            return Err(ImageRedactionError::EmptyRegion);
        }
        let right = region.x.checked_add(region.width)
            .ok_or(ImageRedactionError::RegionOutOfBounds)?;
        let bottom = region.y.checked_add(region.height)
            .ok_or(ImageRedactionError::RegionOutOfBounds)?;
        if right > image_width || bottom > image_height {
            return Err(ImageRedactionError::RegionOutOfBounds);
        }
    }

    colour[3] = 255;
    let mut output = input.to_vec();
    let stride = usize::try_from(image_width)
        .map_err(|_| ImageRedactionError::DimensionOverflow)?;
    for region in regions {
        for y in region.y..(region.y + region.height) {
            for x in region.x..(region.x + region.width) {
                let offset = (y as usize * stride + x as usize) * 4;
                output[offset..offset + 4].copy_from_slice(&colour);
            }
        }
    }
    Ok(output)
}

#[cfg(test)]
mod tests {
    use super::{fill_rgba8, pixelate_rgba8, ImageRedactionError, RedactionRegion};


    #[test]
    fn opaque_fill_overwrites_selected_pixels_and_forces_alpha() {
        let input = vec![10, 20, 30, 0, 40, 50, 60, 128];
        let result = fill_rgba8(
            &input, 2, 1,
            &[RedactionRegion { x: 0, y: 0, width: 1, height: 1 }],
            [0, 0, 0, 0],
        ).unwrap();
        assert_eq!(&result[0..4], &[0, 0, 0, 255]);
        assert_eq!(&result[4..8], &input[4..8]);
        assert_eq!(input, vec![10, 20, 30, 0, 40, 50, 60, 128]);
    }

    #[test]
    fn opaque_fill_rejects_invalid_regions_before_returning_output() {
        let input = vec![9; 16];
        assert_eq!(
            fill_rgba8(
                &input, 2, 2,
                &[
                    RedactionRegion { x: 0, y: 0, width: 1, height: 1 },
                    RedactionRegion { x: 2, y: 0, width: 1, height: 1 },
                ],
                [0, 0, 0, 255],
            ),
            Err(ImageRedactionError::RegionOutOfBounds)
        );
    }

    #[test]
    fn pixelates_region_and_preserves_source() {
        let input = vec![
            255, 0, 0, 255, 0, 255, 0, 255,
            0, 0, 255, 255, 255, 255, 255, 255,
        ];
        let result = pixelate_rgba8(
            &input, 2, 2,
            &[RedactionRegion { x: 0, y: 0, width: 2, height: 2 }],
            2,
        ).unwrap();
        assert_eq!(&result[0..4], &[127, 127, 127, 255]);
        assert!(result.chunks_exact(4).all(|pixel| pixel == [127, 127, 127, 255]));
        assert_ne!(input, result);
    }

    #[test]
    fn leaves_unselected_pixels_unchanged() {
        let input = vec![10, 20, 30, 255, 40, 50, 60, 255];
        let result = pixelate_rgba8(
            &input, 2, 1,
            &[RedactionRegion { x: 0, y: 0, width: 1, height: 1 }],
            2,
        ).unwrap();
        assert_eq!(&result[4..8], &input[4..8]);
    }

    #[test]
    fn rejects_out_of_bounds_regions() {
        let input = vec![0; 16];
        assert_eq!(
            pixelate_rgba8(&input, 2, 2, &[RedactionRegion { x: 1, y: 1, width: 2, height: 1 }], 2),
            Err(ImageRedactionError::RegionOutOfBounds)
        );
    }

    #[test]
    fn rejects_wrong_buffer_length() {
        assert_eq!(
            pixelate_rgba8(&[0; 4], 2, 2, &[], 2),
            Err(ImageRedactionError::BufferLengthMismatch)
        );
    }

    #[test]
    fn rejects_invalid_block_size() {
        assert_eq!(
            pixelate_rgba8(&[0; 4], 1, 1, &[], 1),
            Err(ImageRedactionError::InvalidBlockSize)
        );
    }

    #[test]
    fn validates_all_regions_before_processing() {
        let input = vec![1; 16];
        assert_eq!(
            pixelate_rgba8(
                &input, 2, 2,
                &[
                    RedactionRegion { x: 0, y: 0, width: 1, height: 1 },
                    RedactionRegion { x: 2, y: 0, width: 1, height: 1 },
                ],
                2,
            ),
            Err(ImageRedactionError::RegionOutOfBounds)
        );
    }
}
