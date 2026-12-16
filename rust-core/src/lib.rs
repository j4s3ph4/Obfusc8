//! Obfusc8 processing core.
//!
//! Text substitutions and bounded RGBA raster primitives are provided here.
//! File decoding, metadata removal, and verified media export are separate
//! responsibilities and are not yet implemented.

mod image_redaction;
mod redaction_policy;

pub use redaction_policy::{redact_image_rgba8, RedactionLevel, RedactionType};

pub use image_redaction::{
    fill_rgba8, pixelate_rgba8, ImageRedactionError, RedactionRegion, MAX_IMAGE_PIXELS,
};

use regex::Regex;
use std::error::Error;
use std::fmt;
use std::sync::OnceLock;

static EMAIL_RE: OnceLock<Result<Regex, regex::Error>> = OnceLock::new();
static PHONE_RE: OnceLock<Result<Regex, regex::Error>> = OnceLock::new();

#[derive(Debug)]
pub enum RedactionError {
    InvalidEmailPattern(regex::Error),
    InvalidPhonePattern(regex::Error),
}

impl fmt::Display for RedactionError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::InvalidEmailPattern(error) => write!(f, "email pattern initialization failed: {error}"),
            Self::InvalidPhonePattern(error) => write!(f, "phone pattern initialization failed: {error}"),
        }
    }
}

impl Error for RedactionError {}

fn email_regex() -> Result<&'static Regex, RedactionError> {
    EMAIL_RE
        .get_or_init(|| Regex::new(r"(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}"))
        .as_ref()
        .map_err(|error| RedactionError::InvalidEmailPattern(error.clone()))
}

fn phone_regex() -> Result<&'static Regex, RedactionError> {
    PHONE_RE
        .get_or_init(|| {
            Regex::new(r"(^|[^[:alnum:]_])(\+?[0-9][0-9 .()\-]{6,}[0-9])($|[^[:alnum:]_])")
        })
        .as_ref()
        .map_err(|error| RedactionError::InvalidPhonePattern(error.clone()))
}

/// Redact email addresses and phone-like sequences from text.
///
/// Returns a new String and never mutates the caller's input. Matching is
/// heuristic: review the result before sharing it.
pub fn redact_text(
    input: &str,
    redact_emails: bool,
    redact_phones: bool,
) -> Result<String, RedactionError> {
    let mut output = input.to_owned();

    if redact_emails {
        output = email_regex()?
            .replace_all(&output, "[EMAIL REDACTED]")
            .into_owned();
    }

    if redact_phones {
        output = phone_regex()?
            .replace_all(&output, |captures: &regex::Captures<'_>| {
                format!("{}[PHONE REDACTED]{}", &captures[1], &captures[3])
            })
            .into_owned();
    }

    Ok(output)
}

#[cfg(test)]
mod tests {
    use super::redact_text;

    #[test]
    fn redacts_email_address() {
        assert_eq!(
            redact_text("Contact a@example.com", true, false).unwrap(),
            "Contact [EMAIL REDACTED]"
        );
    }

    #[test]
    fn redacts_phone_number_and_preserves_punctuation() {
        assert_eq!(
            redact_text("Call: +1 (202) 555-0147.", false, true).unwrap(),
            "Call: [PHONE REDACTED]."
        );
    }

    #[test]
    fn respects_disabled_rules() {
        let input = "a@example.com / +12025550147";
        assert_eq!(redact_text(input, false, false).unwrap(), input);
    }

    #[test]
    fn does_not_modify_the_original_input() {
        let input = String::from("Email a@example.com");
        let _ = redact_text(&input, true, false).unwrap();
        assert_eq!(input, "Email a@example.com");
    }

    #[test]
    fn handles_empty_input() {
        assert_eq!(redact_text("", true, true).unwrap(), "");
    }
}


// JNI boundary: expose only bounded text redaction to the Android UI.
// Image buffers remain in the existing Kotlin export path until a separately
// tested bitmap/JNI contract is introduced.
#[cfg(target_os = "android")]
mod android_jni {
    use super::redact_text;
    use super::{fill_rgba8, RedactionRegion};
    use jni::objects::{JByteArray, JObject, JString};
    use jni::sys::{jboolean, jbyteArray, jint, jstring};
    use jni::JNIEnv;
    use std::panic::{catch_unwind, AssertUnwindSafe};

    #[no_mangle]
    pub extern "system" fn Java_com_obfusc8_app_NativeRedactor_redactTextNative(
        mut env: JNIEnv,
        _this: JObject,
        input: JString,
        redact_emails: jboolean,
        redact_phones: jboolean,
    ) -> jstring {
        let result = catch_unwind(AssertUnwindSafe(|| {
            let source: String = env
                .get_string(&input)
                .map_err(|_| "Invalid text input")?
                .into();
            if source.len() > 1_048_576 {
                return Err("Text exceeds the 1 MiB processing limit");
            }
            let redacted = redact_text(&source, redact_emails == 1, redact_phones == 1)
                .map_err(|_| "Text redaction failed")?;
            let output = env
                .new_string(redacted)
                .map_err(|_| "Could not allocate redacted output")?;
            Ok::<jstring, &'static str>(output.into_raw())
        }));

        match result {
            Ok(Ok(output)) => output,
            Ok(Err(message)) => {
                let _ = env.throw_new("java/lang/IllegalStateException", message);
                std::ptr::null_mut()
            }
            Err(_) => {
                let _ = env.throw_new("java/lang/IllegalStateException", "Native redaction failed");
                std::ptr::null_mut()
            }
        }


    /// Opaque black fill for one bounded RGBA8 rectangle.
    /// Android currently caps decoded images at 25 megapixels (100 MiB RGBA).
    #[no_mangle]
    pub extern "system" fn Java_com_obfusc8_app_NativeRedactor_fillBlackRgba8Native(
        mut env: JNIEnv,
        _this: JObject,
        rgba: JByteArray,
        image_width: jint,
        image_height: jint,
        x: jint,
        y: jint,
        region_width: jint,
        region_height: jint,
    ) -> jbyteArray {
        let result = catch_unwind(AssertUnwindSafe(|| {
            const MAX_RGBA_BYTES: usize = 100 * 1024 * 1024;
            if image_width <= 0 || image_height <= 0 || x < 0 || y < 0
                || region_width <= 0 || region_height <= 0 {
                return Err("Invalid image dimensions or redaction region");
            }
            let expected = (image_width as usize)
                .checked_mul(image_height as usize)
                .and_then(|pixels| pixels.checked_mul(4))
                .ok_or("Image dimensions overflow")?;
            if expected > MAX_RGBA_BYTES {
                return Err("Image exceeds the 25-megapixel native processing limit");
            }
            let mut source = env.convert_byte_array(&rgba)
                .map_err(|_| "Could not read image buffer")?;
            if source.len() != expected {
                source.fill(0);
                return Err("RGBA buffer length does not match image dimensions");
            }
            let processed = fill_rgba8(
                &source,
                image_width as u32,
                image_height as u32,
                &[RedactionRegion {
                    x: x as u32,
                    y: y as u32,
                    width: region_width as u32,
                    height: region_height as u32,
                }],
                [0, 0, 0, 255],
            );
            source.fill(0);
            let mut output = processed.map_err(|_| "Rust image redaction failed")?;
            let java_output = env.byte_array_from_slice(&output)
                .map_err(|_| "Could not allocate redacted image buffer")?;
            output.fill(0);
            Ok::<jbyteArray, &'static str>(java_output.into_raw())
        }));

        match result {
            Ok(Ok(output)) => output,
            Ok(Err(message)) => {
                let _ = env.throw_new("java/lang/IllegalArgumentException", message);
                std::ptr::null_mut()
            }
            Err(_) => {
                let _ = env.throw_new("java/lang/IllegalStateException", "Native image redaction failed");
                std::ptr::null_mut()
            }
        }
    }
    }
}
