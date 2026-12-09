//! Obfusc8 processing core. This crate is intentionally local-first.
use regex::Regex;

pub fn redact_text(input: &str, redact_emails: bool, redact_phones: bool) -> String {
    let mut output = input.to_owned();
    if redact_emails {
        let re = Regex::new(r"(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}").expect("valid email regex");
        output = re.replace_all(&output, "[EMAIL REDACTED]").into_owned();
    }
    if redact_phones {
        let re = Regex::new(r"(?<!\w)\+?\d[\d .()\-]{6,}\d(?!\w)").expect("valid phone regex");
        output = re.replace_all(&output, "[PHONE REDACTED]").into_owned();
    }
    output
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn removes_email_address() {
        assert_eq!(redact_text("Contact a@example.com", true, false), "Contact [EMAIL REDACTED]");
    }
}
