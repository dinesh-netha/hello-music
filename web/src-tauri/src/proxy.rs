use base64::Engine;
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::collections::HashMap;
use std::time::Duration;
use tauri::http::{Request, Response, StatusCode};
use url::Url;

const DROP_REQUEST_HEADERS: &[&str] = &[
    "host",
    "origin",
    "referer",
    "cookie",
    "connection",
    "content-length",
    "accept-encoding",
    "x-origin",
    "sec-fetch-site",
    "sec-fetch-mode",
    "sec-fetch-dest",
    "sec-fetch-storage-access",
    "expect",
    "keep-alive",
    "transfer-encoding",
    "te",
    "trailer",
    "upgrade",
    "proxy-connection",
];

const DROP_RESPONSE_HEADERS: &[&str] = &[
    "content-encoding",
    "content-length",
    "transfer-encoding",
    "connection",
    "set-cookie",
    "alt-svc",
    "strict-transport-security",
    "access-control-allow-origin",
    "access-control-allow-credentials",
    "access-control-expose-headers",
];

/// The lyric and artwork hosts `lyrics.fetch` serves; the extension's list (web/extension/lib/lyricHosts.ts).
const LYRIC_HOSTS: &[&str] = &[
    "lrc.red",
    "lyrics-api.binimum.org",
    "lyrics-api.boidu.dev",
    "unison.boidu.dev",
    "lyricsplus.prjktla.my.id",
    "lyricsplus.atomix.one",
    "lyricsplus.binimum.org",
    "lyricsplus.prjktla.workers.dev",
    "lrclib.net",
    "mobileservice.kugou.com",
    "lyrics.kugou.com",
    "genius.com",
    "music.apple.com",
    "amp-api.music.apple.com",
];

/// The largest answer kept in memory for the page.
const MAX_RESPONSE_BYTES: usize = 64 * 1024 * 1024;

/// The pages that may use this proxy: the app's own, and the dev server in debug builds.
fn allowed_page_origin(origin: &str) -> bool {
    matches!(
        origin,
        "http://tauri.localhost" | "https://tauri.localhost" | "tauri://localhost"
    ) || (cfg!(debug_assertions) && origin == "http://localhost:5173")
}

/// Reads an answer, giving up once it is larger than the page could need.
async fn read_limited(mut response: reqwest::Response) -> Result<Vec<u8>, String> {
    let mut body = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(|e| e.to_string())? {
        if body.len() + chunk.len() > MAX_RESPONSE_BYTES {
            return Err("The answer is too large".to_string());
        }
        body.extend_from_slice(&chunk);
    }
    Ok(body)
}

fn allowed_proxy_host(host: &str) -> bool {
    host == "music.youtube.com"
        || host == "www.youtube.com"
        || host == "youtube.com"
        || host == "s.youtube.com"
        || host.ends_with(".googlevideo.com")
        || host.ends_with(".ytimg.com")
        || host.ends_with(".ggpht.com")
        || host.ends_with(".googleusercontent.com")
}

fn identity_headers_for(url: &Url) -> Vec<(&'static str, &'static str)> {
    let host = url.host_str().unwrap_or_default();
    let path = url.path();
    let query = url.query().unwrap_or_default();

    if host.ends_with(".googlevideo.com") {
        // Direct URLs minted for VISIONOS or ANDROID_VR must carry no Origin or Referer.
        if query.split('&').any(|kv| kv == "c=VISIONOS" || kv == "c=ANDROID_VR") {
            return Vec::new();
        }
        return vec![
            ("origin", "https://www.youtube.com"),
            ("referer", "https://www.youtube.com/"),
        ];
    }
    if host == "music.youtube.com" || host == "s.youtube.com" {
        return vec![
            ("origin", "https://music.youtube.com"),
            ("referer", "https://music.youtube.com/"),
            ("x-origin", "https://music.youtube.com"),
        ];
    }
    if host == "www.youtube.com" && (path.starts_with("/youtubei/") || path.starts_with("/api/jnn/"))
    {
        return vec![
            ("origin", "https://www.youtube.com"),
            ("referer", "https://www.youtube.com/"),
            ("x-origin", "https://www.youtube.com"),
        ];
    }
    Vec::new()
}

/// An answer the page can read: `origin` is the page that asked, already checked.
fn cors_response(
    origin: Option<&str>,
    status: u16,
    content_type: &str,
    body: Vec<u8>,
) -> Response<Vec<u8>> {
    let mut builder = Response::builder()
        .status(StatusCode::from_u16(status).unwrap_or(StatusCode::INTERNAL_SERVER_ERROR))
        .header("content-type", content_type)
        .header("vary", "Origin");
    if let Some(origin) = origin {
        builder = builder
            .header("access-control-allow-origin", origin)
            .header("access-control-allow-methods", "GET, POST, HEAD, OPTIONS")
            .header("access-control-allow-headers", "*")
            .header("access-control-expose-headers", "*")
            .header("access-control-max-age", "86400");
    }
    builder.body(body).unwrap()
}

pub fn build_http_client() -> reqwest::Client {
    reqwest::Client::builder()
        .user_agent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
        .timeout(Duration::from_secs(45))
        // The first address is checked by host; a redirect may move on, but never to plain http.
        .redirect(reqwest::redirect::Policy::custom(|attempt| {
            if attempt.previous().len() > 6 {
                attempt.error("too many redirects")
            } else if attempt.url().scheme() != "https" {
                attempt.stop()
            } else {
                attempt.follow()
            }
        }))
        .build()
        .expect("Failed to construct reqwest HTTP client")
}

/// Handles `http://hmproxy.localhost/...` inside WebView2 with zero network ports exposed.
pub async fn handle_hmproxy_request(
    client: reqwest::Client,
    request: Request<Vec<u8>>,
) -> Response<Vec<u8>> {
    let method_str = request.method().as_str().to_uppercase();
    let origin = request
        .headers()
        .get("origin")
        .and_then(|v| v.to_str().ok())
        .map(str::to_string);
    if request.headers().contains_key("origin")
        && !origin.as_deref().is_some_and(allowed_page_origin)
    {
        return cors_response(None, 403, "text/plain", b"Not allowed".to_vec());
    }
    let cors_response = |status: u16, content_type: &str, body: Vec<u8>| {
        cors_response(origin.as_deref(), status, content_type, body)
    };
    if method_str == "OPTIONS" {
        return cors_response(204, "text/plain", Vec::new());
    }

    let path = request.uri().path();
    if path == "/bridge" || path == "/__bridge" {
        // A page always names itself on a POST; without that it isn't the app asking.
        if origin.is_none() {
            return cors_response(403, "text/plain", b"Not allowed".to_vec());
        }
        if method_str != "POST" {
            return cors_response(
                405,
                "application/json",
                br#"{"ok":false,"error":{"code":"protocol","message":"POST only"}}"#.to_vec(),
            );
        }
        let result = handle_local_bridge_json(&client, request.body()).await;
        return cors_response(
            200,
            "application/json",
            serde_json::to_vec(&result).unwrap_or_default(),
        );
    }

    // Extract target URL from `/proxy/<encoded>` or `/__proxy/<encoded>` or `?url=<encoded>`.
    let raw_encoded = path
        .strip_prefix("/proxy/")
        .or_else(|| path.strip_prefix("/__proxy/"))
        .map(|s| s.to_string())
        .or_else(|| {
            request.uri().query().and_then(|q| {
                q.split('&')
                    .find_map(|kv| kv.strip_prefix("url="))
                    .map(|s| s.to_string())
            })
        });

    let Some(encoded) = raw_encoded else {
        return cors_response(400, "text/plain", b"Missing proxy URL".to_vec());
    };

    let decoded = match urlencoding::decode(&encoded) {
        Ok(d) => d.into_owned(),
        Err(_) => return cors_response(400, "text/plain", b"Invalid URL encoding".to_vec()),
    };

    let target = match Url::parse(&decoded) {
        Ok(u) => u,
        Err(_) => return cors_response(400, "text/plain", b"Bad proxy URL".to_vec()),
    };

    let host = target.host_str().unwrap_or_default();
    if target.scheme() != "https" || !allowed_proxy_host(host) {
        return cors_response(
            403,
            "text/plain",
            format!("hmproxy refuses host {host}").into_bytes(),
        );
    }

    let req_method = reqwest::Method::from_bytes(method_str.as_bytes()).unwrap_or(reqwest::Method::GET);
    let mut builder = client.request(req_method.clone(), target.clone());

    for (name, value) in request.headers().iter() {
        let lower = name.as_str().to_ascii_lowercase();
        if DROP_REQUEST_HEADERS.contains(&lower.as_str()) {
            continue;
        }
        if let Ok(v_str) = value.to_str() {
            builder = builder.header(lower, v_str);
        }
    }
    for (k, v) in identity_headers_for(&target) {
        builder = builder.header(k, v);
    }

    if req_method != reqwest::Method::GET && req_method != reqwest::Method::HEAD && !request.body().is_empty() {
        builder = builder.body(request.body().clone());
    }

    let upstream = match builder.send().await {
        Ok(r) => r,
        Err(e) => {
            return cors_response(
                502,
                "text/plain",
                format!("Proxy fetch failed: {e}").into_bytes(),
            )
        }
    };

    let status = upstream.status().as_u16();
    let mut resp_builder = Response::builder()
        .status(StatusCode::from_u16(status).unwrap_or(StatusCode::BAD_GATEWAY))
        .header("vary", "Origin")
        .header("access-control-expose-headers", "*");
    if let Some(origin) = origin.as_deref() {
        resp_builder = resp_builder.header("access-control-allow-origin", origin);
    }

    for (k, v) in upstream.headers().iter() {
        let lower = k.as_str().to_ascii_lowercase();
        if DROP_RESPONSE_HEADERS.contains(&lower.as_str()) {
            continue;
        }
        if let Ok(val_str) = v.to_str() {
            resp_builder = resp_builder.header(k.as_str(), val_str);
        }
    }

    let bytes = if req_method == reqwest::Method::HEAD {
        Vec::new()
    } else {
        match read_limited(upstream).await {
            Ok(b) => b,
            Err(e) => {
                return cors_response(
                    502,
                    "text/plain",
                    format!("Proxy body read failed: {e}").into_bytes(),
                )
            }
        }
    };

    resp_builder.body(bytes).unwrap_or_else(|_| {
        cors_response(500, "text/plain", b"Failed to construct proxy response".to_vec())
    })
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct HttpRequestParams {
    url: String,
    method: Option<String>,
    headers: Option<HashMap<String, String>>,
    body: Option<String>,
    body_encoding: Option<String>,
    auth: Option<bool>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct BridgeHttpResponse {
    status: u16,
    headers: HashMap<String, String>,
    url: String,
    body_encoding: &'static str,
    body: String,
}

async fn server_fetch(
    client: &reqwest::Client,
    params: HttpRequestParams,
    extra_headers: Vec<(&'static str, &'static str)>,
) -> Result<BridgeHttpResponse, (&'static str, String)> {
    let parsed_url = Url::parse(&params.url).map_err(|e| ("protocol", format!("Bad URL: {e}")))?;
    let method_str = params.method.unwrap_or_else(|| "GET".to_string()).to_uppercase();
    let method =
        reqwest::Method::from_bytes(method_str.as_bytes()).unwrap_or(reqwest::Method::GET);

    let mut builder = client.request(method, parsed_url.clone());
    if let Some(hdrs) = params.headers {
        for (k, v) in hdrs {
            let lower = k.to_ascii_lowercase();
            if !DROP_REQUEST_HEADERS.contains(&lower.as_str()) {
                builder = builder.header(lower, v);
            }
        }
    }
    for (k, v) in extra_headers {
        builder = builder.header(k, v);
    }

    if let Some(body_str) = params.body {
        if params.body_encoding.as_deref() == Some("base64") {
            let bytes = base64::engine::general_purpose::STANDARD
                .decode(body_str)
                .map_err(|e| ("protocol", format!("Invalid base64 body: {e}")))?;
            builder = builder.body(bytes);
        } else {
            builder = builder.body(body_str);
        }
    }

    let response = builder
        .send()
        .await
        .map_err(|e| ("network", e.to_string()))?;
    let status = response.status().as_u16();
    let final_url = response.url().to_string();
    let content_type = response
        .headers()
        .get("content-type")
        .and_then(|v| v.to_str().ok())
        .unwrap_or("")
        .to_ascii_lowercase();

    let mut out_headers = HashMap::new();
    for (k, v) in response.headers().iter() {
        let lower = k.as_str().to_ascii_lowercase();
        if !DROP_RESPONSE_HEADERS.contains(&lower.as_str()) {
            if let Ok(s) = v.to_str() {
                out_headers.insert(lower, s.to_string());
            }
        }
    }

    let bytes = read_limited(response).await.map_err(|e| ("network", e))?;
    let textual = content_type.is_empty()
        || content_type.contains("json")
        || content_type.contains("text")
        || content_type.contains("javascript")
        || content_type.contains("xml")
        || content_type.contains("html");

    if textual {
        Ok(BridgeHttpResponse {
            status,
            headers: out_headers,
            url: final_url,
            body_encoding: "text",
            body: String::from_utf8_lossy(&bytes).into_owned(),
        })
    } else {
        Ok(BridgeHttpResponse {
            status,
            headers: out_headers,
            url: final_url,
            body_encoding: "base64",
            body: base64::engine::general_purpose::STANDARD.encode(&bytes),
        })
    }
}

/// Standalone local bridge fallback (`ping`, `yt.fetch`, `lyrics.fetch`, `lyrics.permissions`).
pub async fn handle_local_bridge_method(
    client: &reqwest::Client,
    method: &str,
    params: serde_json::Value,
) -> Result<serde_json::Value, (&'static str, String)> {
    match method {
        "ping" => Ok(json!({
            "version": "desktop-standalone",
            "protocol": 1,
            "browser": "chromium",
            "capabilities": ["yt", "lyrics"]
        })),
        "yt.fetch" => {
            let req: HttpRequestParams = serde_json::from_value(params)
                .map_err(|e| ("protocol", format!("Bad yt.fetch params: {e}")))?;
            if req.auth == Some(true) {
                return Err((
                    "unauthenticated",
                    "Signed-in YouTube Music requests require connecting the Hello Music Chrome Extension.".to_string(),
                ));
            }
            let parsed = Url::parse(&req.url).map_err(|e| ("protocol", e.to_string()))?;
            let host = parsed.host_str().unwrap_or_default();
            let allowed = (host == "www.youtube.com" && parsed.path().starts_with("/api/jnn/"))
                || host == "www.youtube.com"
                || host == "music.youtube.com"
                || host == "s.youtube.com";
            if parsed.scheme() != "https" || !allowed {
                return Err(("forbidden", format!("yt.fetch doesn't serve {}", req.url)));
            }
            let extra = identity_headers_for(&parsed);
            let res = server_fetch(client, req, extra).await?;
            Ok(serde_json::to_value(res).unwrap())
        }
        "lyrics.fetch" => {
            let req: HttpRequestParams = serde_json::from_value(params)
                .map_err(|e| ("protocol", format!("Bad lyrics.fetch params: {e}")))?;
            let parsed = Url::parse(&req.url).map_err(|e| ("protocol", e.to_string()))?;
            let host = parsed.host_str().unwrap_or_default();
            if parsed.scheme() != "https" || parsed.port().is_some() || !LYRIC_HOSTS.contains(&host) {
                return Err(("forbidden", format!("lyrics.fetch doesn't serve {host}")));
            }
            let extra = if host == "amp-api.music.apple.com" {
                vec![
                    ("origin", "https://music.apple.com"),
                    ("referer", "https://music.apple.com/"),
                ]
            } else {
                Vec::new()
            };
            let res = server_fetch(client, req, extra).await?;
            Ok(serde_json::to_value(res).unwrap())
        }
        "lyrics.permissions" => {
            let origins = params
                .get("origins")
                .cloned()
                .unwrap_or_else(|| json!([]));
            Ok(json!({ "granted": origins }))
        }
        "lyrics.requestPermissions" => Ok(json!({})),
        other => Err((
            "unsupported",
            format!("{other} requires the Hello Music Chrome Extension"),
        )),
    }
}

async fn handle_local_bridge_json(client: &reqwest::Client, body: &[u8]) -> serde_json::Value {
    let parsed: serde_json::Value = match serde_json::from_slice(body) {
        Ok(v) => v,
        Err(e) => {
            return json!({
                "ok": false,
                "error": { "code": "protocol", "message": format!("Invalid JSON: {e}") }
            })
        }
    };
    let method = parsed
        .get("method")
        .and_then(|m| m.as_str())
        .unwrap_or_default();
    let params = parsed.get("params").cloned().unwrap_or_else(|| json!({}));

    match handle_local_bridge_method(client, method, params).await {
        Ok(result) => json!({ "ok": true, "result": result }),
        Err((code, message)) => json!({
            "ok": false,
            "error": { "code": code, "message": message }
        }),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn request(method: &str, uri: &str, origin: Option<&str>) -> Request<Vec<u8>> {
        let mut builder = Request::builder().method(method).uri(uri);
        if let Some(origin) = origin {
            builder = builder.header("origin", origin);
        }
        builder
            .body(br#"{"method":"ping","params":{}}"#.to_vec())
            .unwrap()
    }

    const BRIDGE: &str = "http://hmproxy.localhost/bridge";
    const APP: &str = "http://tauri.localhost";

    #[tokio::test]
    async fn the_app_can_use_the_bridge() {
        let response =
            handle_hmproxy_request(build_http_client(), request("POST", BRIDGE, Some(APP))).await;
        assert_eq!(response.status(), 200);
        assert_eq!(response.headers()["access-control-allow-origin"], APP);
    }

    #[tokio::test]
    async fn other_origins_are_refused() {
        for origin in [Some("https://example.com"), Some("null"), None] {
            let response =
                handle_hmproxy_request(build_http_client(), request("POST", BRIDGE, origin)).await;
            assert_eq!(response.status(), 403, "{origin:?}");
        }
        let preflight = request("OPTIONS", BRIDGE, Some("https://example.com"));
        let response = handle_hmproxy_request(build_http_client(), preflight).await;
        assert!(!response.headers().contains_key("access-control-allow-origin"));
    }

    #[tokio::test]
    async fn only_youtube_hosts_are_proxied() {
        for target in ["https%3A%2F%2Fexample.com%2F", "http%3A%2F%2Fmusic.youtube.com%2F"] {
            let uri = format!("http://hmproxy.localhost/proxy/{target}");
            let response =
                handle_hmproxy_request(build_http_client(), request("GET", &uri, Some(APP))).await;
            assert_eq!(response.status(), 403, "{target}");
        }
    }

    #[tokio::test]
    async fn lyrics_come_from_the_known_hosts_only() {
        let client = build_http_client();
        for url in [
            "http://127.0.0.1/",
            "http://169.254.169.254/latest/meta-data/",
            "https://example.com/",
            "http://lrclib.net/",
            "https://lrclib.net:8443/",
        ] {
            let refused =
                handle_local_bridge_method(&client, "lyrics.fetch", json!({ "url": url })).await;
            assert_eq!(refused.unwrap_err().0, "forbidden", "{url}");
        }
    }
}
