//! Opens web links in the user's own browser.

use url::Url;

/// A link that may be handed to the system: http or https, with a host and no
/// embedded sign-in. The parsed form is what gets opened, so nothing that isn't
/// part of a URL survives.
pub fn external_url(raw: &str) -> Result<Url, String> {
    let url = Url::parse(raw.trim()).map_err(|_| "That link isn't a valid address.".to_string())?;
    if !matches!(url.scheme(), "http" | "https") {
        return Err("Only http:// and https:// links can be opened.".to_string());
    }
    if url.host_str().unwrap_or_default().is_empty()
        || !url.username().is_empty()
        || url.password().is_some()
    {
        return Err("That link can't be opened.".to_string());
    }
    Ok(url)
}

/// Opens `raw` in the default browser. No command interpreter sees it.
pub fn open_external(raw: &str) -> Result<(), String> {
    open(&external_url(raw)?)
}

#[cfg(windows)]
fn open(url: &Url) -> Result<(), String> {
    use std::ptr;
    use windows_sys::Win32::UI::Shell::ShellExecuteW;
    use windows_sys::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;

    let wide = |text: &str| -> Vec<u16> { text.encode_utf16().chain(Some(0)).collect() };
    let (verb, target) = (wide("open"), wide(url.as_str()));
    // SAFETY: both strings are NUL terminated and outlive the call.
    let result = unsafe {
        ShellExecuteW(
            ptr::null_mut(),
            verb.as_ptr(),
            target.as_ptr(),
            ptr::null(),
            ptr::null(),
            SW_SHOWNORMAL,
        )
    };
    // ShellExecuteW reports success as any value above 32.
    if result as isize > 32 {
        Ok(())
    } else {
        Err(format!("Windows couldn't open the link (code {}).", result as isize))
    }
}

#[cfg(not(windows))]
fn open(url: &Url) -> Result<(), String> {
    let opener = if cfg!(target_os = "macos") { "open" } else { "xdg-open" };
    std::process::Command::new(opener)
        .arg(url.as_str())
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Couldn't open the link: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn accepts_web_links() {
        assert_eq!(
            external_url(" https://music.youtube.com/watch?v=a&list=b ").unwrap().as_str(),
            "https://music.youtube.com/watch?v=a&list=b"
        );
    }

    #[test]
    fn refuses_everything_else() {
        for raw in [
            "file:///C:/Windows/System32/calc.exe",
            "javascript:alert(1)",
            "ms-settings:",
            "https://user:secret@example.com/",
            "https://",
            "calc.exe",
            "",
        ] {
            assert!(external_url(raw).is_err(), "{raw}");
        }
    }

    #[test]
    fn quotes_and_spaces_are_encoded() {
        let url = external_url("https://example.com/a\" b").unwrap();
        assert!(!url.as_str().contains(['"', ' ']));
    }
}
