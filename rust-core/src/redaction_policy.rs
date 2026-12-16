//! Redaction taxonomy and image-strength presets.
//!
//! The level describes the visual treatment selected by the caller; it is not
//! a security certification. Pixelation is reversible in some circumstances.
//! Opaque fill is preferred for sensitive image regions. Metadata, audio, and
//! video are listed as redaction types but are not implemented by this crate.

use crate::{fill_rgba8, pixelate_rgba8, ImageRedactionError, RedactionRegion};

/// Available redaction intensity presets.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RedactionLevel {
    /// Fast visual preview. Not suitable for sensitive information.
    Basic,
    /// Coarser pixelation for low-risk previews; still not secure removal.
    Enhanced,
    /// Solid opaque replacement for selected image regions.
    Strong,
    /// Solid opaque replacement. Export-side metadata removal and
    /// verification are still required before claiming secure redaction.
    Maximum,
}

/// Supported and planned content categories.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RedactionType {
    /// Pattern-based text redaction (email and phone patterns).
    Text,
    /// Selected rectangular regions in decoded RGBA images.
    Image,
    /// Audio segment muting/removal (planned; not implemented).
    Audio,
    /// Video frame/track redaction (planned; not implemented).
    Video,
    /// EXIF/container metadata removal (planned; not implemented).
    Metadata,
}

impl RedactionType {
    /// Whether this crate currently provides a processing primitive.
    pub const fn is_supported(self) -> bool {
        matches!(self, Self::Text | Self::Image)
    }
}

/// Apply a level preset to selected regions in a decoded RGBA8 image.
///
/// Basic uses 8-pixel blocks and Enhanced uses 32-pixel blocks.
/// Strong and Maximum overwrite selected pixels with colour and force
/// alpha to 255. The input is never modified.
///
/// This function does not decode files, remove metadata, flatten layers,
/// export images, or verify saved output.
pub fn redact_image_rgba8(
    input: &[u8],
    image_width: u32,
    image_height: u32,
    regions: &[RedactionRegion],
    level: RedactionLevel,
    colour: [u8; 4],
) -> Result<Vec<u8>, ImageRedactionError> {
    match level {
        RedactionLevel::Basic => {
            pixelate_rgba8(input, image_width, image_height, regions, 8)
        }
        RedactionLevel::Enhanced => {
            pixelate_rgba8(input, image_width, image_height, regions, 32)
        }
        RedactionLevel::Strong | RedactionLevel::Maximum => {
            fill_rgba8(input, image_width, image_height, regions, colour)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{redact_image_rgba8, RedactionLevel, RedactionType};
    use crate::RedactionRegion;

    #[test]
    fn taxonomy_marks_only_text_and_image_as_supported() {
        assert!(RedactionType::Text.is_supported());
        assert!(RedactionType::Image.is_supported());
        assert!(!RedactionType::Audio.is_supported());
        assert!(!RedactionType::Video.is_supported());
        assert!(!RedactionType::Metadata.is_supported());
    }

    #[test]
    fn strong_level_uses_opaque_replacement() {
        let input = vec![12, 34, 56, 0];
        let output = redact_image_rgba8(
            &input, 1, 1,
            &[RedactionRegion { x: 0, y: 0, width: 1, height: 1 }],
            RedactionLevel::Strong,
            [0, 0, 0, 0],
        ).unwrap();
        assert_eq!(output, vec![0, 0, 0, 255]);
        assert_eq!(input, vec![12, 34, 56, 0]);
    }

    #[test]
    fn maximum_level_uses_opaque_replacement() {
        let input = vec![12, 34, 56, 255];
        let output = redact_image_rgba8(
            &input, 1, 1,
            &[RedactionRegion { x: 0, y: 0, width: 1, height: 1 }],
            RedactionLevel::Maximum,
            [20, 20, 20, 255],
        ).unwrap();
        assert_eq!(output, vec![20, 20, 20, 255]);
    }
}
