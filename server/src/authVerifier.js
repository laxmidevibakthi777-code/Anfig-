import crypto from "node:crypto";

const CERTS_URL =
  "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com";

export class AuthVerifier {
  constructor({ projectId, allowDevTokens = false } = {}) {
    this.projectId = projectId || "gen-lang-client-0072261309";
    this.allowDevTokens = Boolean(allowDevTokens);
    this.cachedCerts = null;
    this.certsExpiresAtMs = 0;
  }

  async verifyToken(rawToken) {
    if (!rawToken || typeof rawToken !== "string") {
      return { ok: false, error: "Authentication token required." };
    }
    const token = rawToken.replace(/^Bearer\s+/i, "").trim();
    if (!token) {
      return { ok: false, error: "Authentication token is empty." };
    }

    // Explicit opt-in test/local-harness token support (never enabled in production)
    if (this.allowDevTokens && token.startsWith("dev:")) {
      const uid = token.slice(4).trim();
      if (!/^[a-zA-Z0-9_-]{3,128}$/.test(uid)) {
        return { ok: false, error: "Malformed development test token." };
      }
      return { ok: true, uid, verifiedMode: "dev_test_token" };
    }

    const parts = token.split(".");
    if (parts.length !== 3) {
      return { ok: false, error: "Invalid Firebase ID token structure." };
    }

    let header;
    let payload;
    try {
      header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    } catch {
      return { ok: false, error: "Corrupted token encoding." };
    }

    if (header.alg !== "RS256" || !header.kid) {
      return { ok: false, error: "Unsupported JWT algorithm or missing key ID." };
    }

    const nowSec = Math.floor(Date.now() / 1000);
    if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
      return { ok: false, error: "Firebase ID token has expired. Please sign in again." };
    }
    if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) {
      return { ok: false, error: "Token issued-at claim is invalid." };
    }
    if (payload.aud !== this.projectId) {
      return { ok: false, error: "Token audience does not match this game project." };
    }
    if (payload.iss !== `https://securetoken.google.com/${this.projectId}`) {
      return { ok: false, error: "Token issuer mismatch." };
    }
    if (typeof payload.sub !== "string" || payload.sub.length === 0 || payload.sub.length > 128) {
      return { ok: false, error: "Token subject (user ID) is invalid." };
    }

    try {
      const certs = await this.#getCerts();
      const pem = certs[header.kid];
      if (!pem) {
        return { ok: false, error: "Signing certificate not found for token key ID." };
      }
      const verifier = crypto.createVerify("RSA-SHA256");
      verifier.update(`${parts[0]}.${parts[1]}`);
      verifier.end();
      const sigOk = verifier.verify(pem, Buffer.from(parts[2], "base64url"));
      if (!sigOk) {
        return { ok: false, error: "Token cryptographic signature verification failed." };
      }
      return {
        ok: true,
        uid: payload.sub,
        email: payload.email || null,
        verifiedMode: "firebase_jwt",
      };
    } catch (err) {
      return {
        ok: false,
        error: `Unable to verify Firebase credentials: ${err.message}`,
      };
    }
  }

  async #getCerts() {
    const now = Date.now();
    if (this.cachedCerts && now < this.certsExpiresAtMs) {
      return this.cachedCerts;
    }
    const res = await fetch(CERTS_URL);
    if (!res.ok) {
      throw new Error(`HTTP ${res.status}`);
    }
    const cacheHeader = res.headers.get("cache-control") || "";
    const match = cacheHeader.match(/max-age=(\d+)/);
    const maxAgeSec = match ? Number(match[1]) : 3600;
    this.cachedCerts = await res.json();
    this.certsExpiresAtMs = now + maxAgeSec * 1000;
    return this.cachedCerts;
  }
}
