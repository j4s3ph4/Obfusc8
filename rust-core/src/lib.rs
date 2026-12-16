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
