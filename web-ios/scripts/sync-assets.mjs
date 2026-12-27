import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const webRoot = path.resolve(__dirname, "..");
const repoRoot = path.resolve(webRoot, "..");
const profileDir = path.join(repoRoot, "app", "src", "main", "assets", "profiles", "soul_knight");
const outDataDir = path.join(webRoot, "public", "data");

fs.mkdirSync(outDataDir, { recursive: true });

const copies = [
  [path.join(profileDir, "profile.json"), path.join(outDataDir, "profile.json")],
  [
    path.join(profileDir, "presets", "full_resources_80900.json"),
    path.join(outDataDir, "full_resources_80900.json"),
  ],
  [
    path.join(profileDir, "catalogs", "items_vi_en.json"),
    path.join(outDataDir, "items_vi_en.json"),
  ],
  [
    path.join(repoRoot, "app", "src", "main", "res", "mipmap-xxxhdpi", "ic_launcher.png"),
    path.join(webRoot, "public", "icon-192.png"),
  ],
];

for (const [src, dst] of copies) {
  if (!fs.existsSync(src)) {
    throw new Error(`Missing source asset: ${src}`);
  }
  fs.copyFileSync(src, dst);
}

console.log(`Synced ${copies.length} shared assets into web-ios/public/`);
