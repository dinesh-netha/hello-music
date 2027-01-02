const BEARER_RE = /(Authorization\s*:\s*Bearer\s+|Bearer\s+)[A-Za-z0-9._\-~+/]+=*/gi;
const COOKIE_HEADER_RE = /(Cookie\s*:\s*)[^\r\n]+/gi;
const SECRET_KV_RE =
  /\b(SAPISID|APISID|HSID|SSID|SID|__Secure-3PAPISID|__Secure-1PAPISID|sp_dc|access_token|refresh_token|client_secret|token)\s*([=:])\s*([^&\s;,"']+)/gi;

/** Redacts session cookies, Bearer tokens, and OAuth secrets from diagnostic text. */
export function redactSensitiveLog(input: string): string {
  if (!input) return input;
  return input
    .replace(BEARER_RE, '$1[REDACTED]')
    .replace(COOKIE_HEADER_RE, '$1[REDACTED]')
    .replace(SECRET_KV_RE, '$1$2[REDACTED]');
}
