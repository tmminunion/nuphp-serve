import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const SA_JSON = process.env.PLAY_SERVICE_ACCOUNT_JSON?.trim();
const PACKAGE_NAME = process.env.PACKAGE_NAME || "id.nufat.nuphpserve";
const AAB_FILE = process.env.AAB_FILE;
const TRACKS = (process.env.PLAY_TRACKS || "internal")
  .split(",")
  .map((s) => s.trim())
  .filter(Boolean);
const RELEASE_STATUS = process.env.PLAY_STATUS || "draft";
const VERSION_NAME = process.env.VERSION_NAME || "1.1.3";

if (!SA_JSON) {
  console.log("PLAY_SERVICE_ACCOUNT_JSON tidak diset, melewati upload Play Store.");
  process.exit(0);
}
if (!AAB_FILE || !fs.existsSync(AAB_FILE)) {
  throw new Error(`AAB file tidak ditemukan: ${AAB_FILE}`);
}

const creds = JSON.parse(SA_JSON);
const b64u = (obj) => Buffer.from(JSON.stringify(obj)).toString("base64url");

async function getAccessToken() {
  const now = Math.floor(Date.now() / 1000);
  const unsigned = `${b64u({ alg: "RS256", typ: "JWT" })}.${b64u({
    iss: creds.client_email,
    scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  })}`;
  const sig = crypto
    .createSign("RSA-SHA256")
    .update(unsigned)
    .sign(creds.private_key, "base64url");
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${unsigned}.${sig}`,
    }),
  });
  const data = await res.json();
  if (!res.ok || !data.access_token) {
    throw new Error(`OAuth gagal: ${JSON.stringify(data)}`);
  }
  return data.access_token;
}

const token = await getAccessToken();
const apiBase = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE_NAME}`;
const uploadBase = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PACKAGE_NAME}`;

async function playJson(url, opts = {}) {
  const res = await fetch(url, {
    method: opts.method || "GET",
    headers: {
      Authorization: `Bearer ${token}`,
      ...(opts.body ? { "Content-Type": "application/json" } : {}),
    },
    body: opts.body ? JSON.stringify(opts.body) : undefined,
  });
  const text = await res.text();
  let json;
  try {
    json = text ? JSON.parse(text) : {};
  } catch {
    json = { raw: text };
  }
  if (!res.ok) {
    throw new Error(`HTTP ${res.status} ${url}: ${JSON.stringify(json)}`);
  }
  return json;
}

// 1. Create edit
const edit = await playJson(`${apiBase}/edits`, { method: "POST", body: {} });
const editId = edit.id;
console.log(`Created Play Edit: ${editId}`);

try {
  // 2. Upload AAB
  const aabBytes = fs.readFileSync(AAB_FILE);
  console.log(`Uploading ${path.basename(AAB_FILE)} (${(aabBytes.length / 1048576).toFixed(2)} MB)...`);
  const upRes = await fetch(
    `${uploadBase}/edits/${editId}/bundles?uploadType=media`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/octet-stream",
      },
      body: aabBytes,
    }
  );
  const upData = await upRes.json();
  if (!upRes.ok) {
    throw new Error(`Upload AAB gagal (${upRes.status}): ${JSON.stringify(upData)}`);
  }
  const versionCode = String(upData.versionCode);
  const releaseName = `${VERSION_NAME} (${versionCode})`;
  console.log(`Uploaded versionCode=${versionCode} sha256=${upData.sha256 || "-"}`);

  // 3. Assign to tracks
  const releaseNotes = [
    {
      language: "id",
      text: `NuPHP Serve v${VERSION_NAME}: target Android 16 (API 36), PHP 8.3 (CLI & CGI), SQLite 3 DB Manager, WebSocket Server, multi-framework, Code Editor, dan Terminal CLI layar penuh.`,
    },
    {
      language: "en-US",
      text: `NuPHP Serve v${VERSION_NAME}: Android 16 (API 36) target, PHP 8.3 (CLI & CGI), SQLite 3 DB Manager, WebSocket Server, multi-framework support, In-App Code Editor, and full-screen CLI terminal.`,
    },
  ];

  for (const track of TRACKS) {
    console.log(`Assigning versionCode ${versionCode} -> track '${track}' (${RELEASE_STATUS})...`);
    await playJson(`${apiBase}/edits/${editId}/tracks/${encodeURIComponent(track)}`, {
      method: "PUT",
      body: {
        track,
        releases: [
          {
            name: releaseName,
            versionCodes: [versionCode],
            status: RELEASE_STATUS,
            releaseNotes,
          },
        ],
      },
    });
  }

  // 4. Commit edit
  await playJson(`${apiBase}/edits/${editId}:commit`, { method: "POST" });
  console.log(`SUCCESS! Committed ${releaseName} to tracks: ${TRACKS.join(", ")}`);
} catch (err) {
  try {
    await playJson(`${apiBase}/edits/${editId}`, { method: "DELETE" });
  } catch {}
  throw err;
}
