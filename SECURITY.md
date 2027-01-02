# Security Policy

## Security Practices
- **No hardcoded secrets:** Release signing credentials (`keystore.properties`, `*.jks`) and local environment paths (`local.properties`) remain excluded via `.gitignore`.
- **Sensitive log redaction:** `SensitiveLogRedactor` (`shared/.../platform/SensitiveLogRedactor.kt`) and `redactSensitiveLog` (`web/app/src/platform/sensitiveRedactor.ts`) mask `Bearer` tokens, `Cookie` headers, `SAPISID` / `SID` / `sp_dc` session keys, and OAuth secrets before diagnostic output.
- **Authorized sessions:** YouTube Music playback and Google Drive backup use platform-sanctioned WebView cookies / Google Auth flows without bypassing DRM or subscription checks.
- **Verified self-updates:** `AppUpdateChecker` validates release APK size and SHA-256 checksums before installation.
- **Transport:** Production release endpoints and WebSocket party hubs require HTTPS/WSS.

## Reporting a Vulnerability
Please report security issues privately via the repository's GitHub Security Advisories (`https://github.com/dinesh-netha/hello-music/security`).
