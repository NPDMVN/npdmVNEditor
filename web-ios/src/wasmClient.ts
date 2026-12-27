import initWasm, { core_banner, IosSession } from "./wasm/dmedit_wasm";
import type { ItemCatalog } from "./types";

export interface BundledAssets {
  profileJson: string;
  presetJson: string;
  catalog: ItemCatalog;
  banner: string;
}

let cachedPromise: Promise<BundledAssets> | null = null;

export function ensureWasmReady(): Promise<BundledAssets> {
  if (!cachedPromise) {
    cachedPromise = (async () => {
      await initWasm();
      const [profileRes, presetRes, catalogRes] = await Promise.all([
        fetch("./data/profile.json"),
        fetch("./data/full_resources_80900.json"),
        fetch("./data/items_vi_en.json"),
      ]);
      if (!profileRes.ok || !presetRes.ok || !catalogRes.ok) {
        throw new Error("Failed to load local 8.9.0 data assets.");
      }
      const [profileJson, presetJson, catalog] = await Promise.all([
        profileRes.text(),
        presetRes.text(),
        catalogRes.json() as Promise<ItemCatalog>,
      ]);
      return {
        profileJson,
        presetJson,
        catalog,
        banner: core_banner(),
      };
    })().catch((err) => {
      cachedPromise = null;
      throw err;
    });
  }
  return cachedPromise;
}

function hasZipMagic(bytes: Uint8Array): boolean {
  return (
    bytes.length >= 4 &&
    bytes[0] === 0x50 &&
    bytes[1] === 0x4b &&
    bytes[2] === 0x03 &&
    bytes[3] === 0x04
  );
}

const MAX_INPUT_BYTES = 150 * 1024 * 1024;
const MAX_LOOSE_FILES = 8_000;
const MAX_SINGLE_LOOSE_BYTES = 32 * 1024 * 1024;

export async function createSessionFromFiles(
  files: FileList | File[],
  assets: BundledAssets
): Promise<IosSession> {
  const list = Array.from(files);
  if (list.length === 0) {
    throw new Error("No files selected.");
  }
  if (list.length > MAX_LOOSE_FILES) {
    throw new Error(`Too many files selected (limit: ${MAX_LOOSE_FILES}).`);
  }
  const totalSelectedBytes = list.reduce((acc, f) => acc + f.size, 0);
  if (totalSelectedBytes > MAX_INPUT_BYTES) {
    const mb = (totalSelectedBytes / (1024 * 1024)).toFixed(1);
    throw new Error(`Input exceeds the 150 MB safety limit (${mb} MB).`);
  }

  if (list.length === 1) {
    const f = list[0];
    const bytes = new Uint8Array(await f.arrayBuffer());
    if (hasZipMagic(bytes)) {
      return new IosSession(bytes, f.name, assets.profileJson, assets.presetJson);
    }
  }

  // Multiple loose files (or single non-zip file)
  const buffers: { path: string; bytes: Uint8Array }[] = [];
  let totalLen = 0;
  for (const f of list) {
    if (f.size > MAX_SINGLE_LOOSE_BYTES) {
      throw new Error(`File "${f.name}" exceeds the 32 MB per-file safety limit.`);
    }
    const bytes = new Uint8Array(await f.arrayBuffer());
    const relPath =
      (f as File & { webkitRelativePath?: string }).webkitRelativePath || f.name;
    buffers.push({ path: relPath, bytes });
    totalLen += bytes.length;
  }

  const flat = new Uint8Array(totalLen);
  const slices: { path: string; offset: number; length: number }[] = [];
  let offset = 0;
  for (const item of buffers) {
    flat.set(item.bytes, offset);
    slices.push({ path: item.path, offset, length: item.bytes.length });
    offset += item.bytes.length;
  }

  return IosSession.from_loose_files(
    JSON.stringify(slices),
    flat,
    assets.profileJson,
    assets.presetJson
  );
}

export function downloadBytes(bytes: Uint8Array, fileName: string): void {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const blob = new Blob([copy], { type: "application/octet-stream" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = fileName;
  a.rel = "noopener";
  document.body.appendChild(a);
  a.click();
  setTimeout(() => {
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
  }, 1500);
}
