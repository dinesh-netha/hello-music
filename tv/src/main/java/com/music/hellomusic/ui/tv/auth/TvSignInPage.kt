package com.music.hellomusic.ui.tv.auth

/** The phone's side of [TvSignInSeal]. [salt] is hex made by us; nothing else is inserted. */
internal fun signInPage(salt: String): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Sign in to Hello Music TV</title>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { background: #08080B; color: #FFF; font: 15px/1.5 -apple-system, BlinkMacSystemFont, Roboto, sans-serif; padding: 24px 16px; }
main { max-width: 460px; margin: 0 auto; }
h1 { font-size: 22px; margin-bottom: 16px; }
ol { margin: 0 0 20px 20px; color: #DDD; }
li { margin-bottom: 8px; }
a { color: #FF8296; }
label { display: block; font-weight: 600; margin-top: 16px; }
input, textarea { width: 100%; margin-top: 6px; padding: 12px; background: #17171C; border: 1px solid #55555F; border-radius: 12px; color: #FFF; font: 16px monospace; }
textarea { height: 110px; }
button { width: 100%; height: 50px; margin-top: 20px; background: #C8102E; color: #FFF; border: 0; border-radius: 14px; font-size: 16px; font-weight: 700; }
button:disabled { opacity: .5; }
#message { margin-top: 14px; min-height: 24px; }
.note { margin-top: 18px; font-size: 13px; color: #A0A0AB; }
</style>
</head>
<body>
<main>
<h1>Sign in to Hello Music TV</h1>
<ol>
<li>In a browser that can show request headers, open <a href="https://music.youtube.com" target="_blank" rel="noopener noreferrer">music.youtube.com</a> and sign in.</li>
<li>Copy the whole <b>Cookie</b> request header it sends to that site.</li>
<li>Paste it here and press Connect. If that isn’t possible on this phone, choose “Sign In on This TV” on the TV instead.</li>
</ol>
<form id="form">
<label for="code">Code shown on the TV</label>
<input id="code" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="XXXX-XXXX-XXXX" required>
<label for="cookie">YouTube Music cookie</label>
<textarea id="cookie" autocomplete="off" autocapitalize="none" spellcheck="false" required></textarea>
<button id="send">Connect</button>
</form>
<p id="message" role="status"></p>
<p class="note">The cookie signs in to your Google account. It is encrypted with the code before it leaves this phone. Paste it only for a TV that is yours.</p>
</main>
<script>
"use strict";
const SALT = "$salt", ROUNDS = ${TvSignInSeal.ROUNDS};
const K = [], H0 = [];
for (let n = 2; K.length < 64; n++) {
  let prime = true;
  for (let d = 2; d * d <= n; d++) if (n % d === 0) prime = false;
  if (!prime) continue;
  const frac = (x) => ((x - Math.floor(x)) * 4294967296) | 0;
  if (H0.length < 8) H0.push(frac(Math.sqrt(n)));
  K.push(frac(Math.cbrt(n)));
}
const W = new Int32Array(64);
function compress(h, b, o) {
  for (let i = 0; i < 16; i++) W[i] = (b[o + 4 * i] << 24) | (b[o + 4 * i + 1] << 16) | (b[o + 4 * i + 2] << 8) | b[o + 4 * i + 3];
  for (let i = 16; i < 64; i++) {
    const x = W[i - 15], y = W[i - 2];
    W[i] = (W[i - 16] + W[i - 7]
      + ((x >>> 7 | x << 25) ^ (x >>> 18 | x << 14) ^ (x >>> 3))
      + ((y >>> 17 | y << 15) ^ (y >>> 19 | y << 13) ^ (y >>> 10))) | 0;
  }
  let [a, c, d, e, f, g, p, q] = h;
  for (let i = 0; i < 64; i++) {
    const t = (q + ((f >>> 6 | f << 26) ^ (f >>> 11 | f << 21) ^ (f >>> 25 | f << 7)) + ((f & g) ^ (~f & p)) + K[i] + W[i]) | 0;
    const u = (((a >>> 2 | a << 30) ^ (a >>> 13 | a << 19) ^ (a >>> 22 | a << 10)) + ((a & c) ^ (a & d) ^ (c & d))) | 0;
    q = p; p = g; g = f; f = (e + t) | 0; e = d; d = c; c = a; a = (t + u) | 0;
  }
  const v = [a, c, d, e, f, g, p, q];
  return h.map((x, i) => (x + v[i]) | 0);
}
// The rest of a SHA-256 whose first `done` bytes are already in h.
function finish(h, data, done) {
  const padded = new Uint8Array(((data.length + 72) >> 6) << 6);
  padded.set(data);
  padded[data.length] = 128;
  new DataView(padded.buffer).setUint32(padded.length - 4, (done + data.length) * 8);
  for (let o = 0; o < padded.length; o += 64) h = compress(h, padded, o);
  const out = new Uint8Array(32), view = new DataView(out.buffer);
  h.forEach((x, i) => view.setInt32(4 * i, x));
  return out;
}
// Every key here is at most 32 bytes, so none needs hashing first.
function hmac(key) {
  const pad = (x) => { const b = new Uint8Array(64).fill(x); key.forEach((k, i) => { b[i] ^= k; }); return compress(H0, b, 0); };
  const inner = pad(0x36), outer = pad(0x5c);
  return (data) => finish(outer, finish(inner, data, 64), 64);
}
const join = (...parts) => Uint8Array.from(parts.flatMap((p) => Array.from(p)));
const be32 = (n) => [n >>> 24, (n >>> 16) & 255, (n >>> 8) & 255, n & 255];
const hex = (b) => Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
const unhex = (s) => Uint8Array.from(s.match(/../g), (x) => parseInt(x, 16));
function seal(code, text, nonce) {
  const prf = hmac(new TextEncoder().encode(code));
  const keys = [1, 2].map((n) => {
    let u = prf(join(unhex(SALT), be32(n)));
    const t = u.slice();
    for (let i = 1; i < ROUNDS; i++) { u = prf(u); for (let j = 0; j < 32; j++) t[j] ^= u[j]; }
    return hmac(t);
  });
  const data = new TextEncoder().encode(text);
  for (let o = 0; o < data.length; o += 32) {
    const block = keys[0](join(nonce, be32(o / 32)));
    for (let i = o; i < Math.min(o + 32, data.length); i++) data[i] ^= block[i - o];
  }
  return { n: hex(nonce), c: hex(data), t: hex(keys[1](join(nonce, data))) };
}
if (typeof document !== "undefined") {
  const ${'$'} = (id) => document.getElementById(id);
  const tidy = (s) => s.toUpperCase().replace(/[^0-9A-Z]/g, "");
  ${'$'}("code").value = (tidy(location.hash).match(/.{1,4}/g) || []).join("-");
  ${'$'}("form").addEventListener("submit", (event) => {
    event.preventDefault();
    ${'$'}("send").disabled = true;
    ${'$'}("message").textContent = "Connecting…";
    setTimeout(async () => {
      try {
        const sealed = seal(tidy(${'$'}("code").value), ${'$'}("cookie").value.trim(), crypto.getRandomValues(new Uint8Array(16)));
        const response = await fetch("/submit", { method: "POST", body: new URLSearchParams(sealed) });
        if (response.ok) {
          ${'$'}("form").remove();
          ${'$'}("message").textContent = "Done. Your TV is signing in. You can close this page.";
          return;
        }
        ${'$'}("message").textContent = await response.text();
      } catch (e) {
        ${'$'}("message").textContent = "Couldn’t reach the TV. Keep its sign-in screen open and stay on the same Wi-Fi.";
      }
      ${'$'}("send").disabled = false;
    }, 30);
  });
}
</script>
</body>
</html>
""".trimIndent()
