use std::path::Path;
use std::{env, fs};

fn main() {
    create_placeholders();
    tauri_build::build()
}

/// Tauri refuses to compile until everything it will bundle exists, but the
/// native host is built by this same package and the extension by pnpm. Empty
/// stand-ins let a fresh checkout compile; scripts/prepare-desktop.mjs puts the
/// real files in place before an installer is made.
fn create_placeholders() {
    let target = env::var("TARGET").unwrap_or_default();
    let suffix = if target.contains("windows") { ".exe" } else { "" };
    placeholder(
        &format!("binaries/hellomusic-native-host-{target}{suffix}"),
        "",
    );
    placeholder("resources/chrome-extension/manifest.json", "{}\n");
}

fn placeholder(path: &str, content: &str) {
    let path = Path::new(path);
    if path.exists() {
        return;
    }
    if let Some(dir) = path.parent() {
        fs::create_dir_all(dir).expect("create the placeholder's folder");
    }
    fs::write(path, content).expect("write the placeholder");
}
