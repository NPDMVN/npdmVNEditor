const CACHE_NAME = "npdmvneditor-ios-v1.5.3-r9";
const CORE_FILES = [
  "./",
  "./index.html",
  "./manifest.webmanifest",
  "./icon-192.png",
  "./phoebachupi-avatar.jpg",
  "./data/profile.json",
  "./data/full_resources_80900.json",
  "./data/items_vi_en.json",
];

function extractAssetPathsFromText(text, pattern) {
  const found = new Set();
  const matches = text.match(pattern) || [];
  for (const raw of matches) {
    const cleaned = raw.replace(/^["'`(\s]+|["'`)\s]+$/g, "");
    const idx = cleaned.indexOf("assets/");
    if (idx >= 0) {
      found.add("./" + cleaned.slice(idx));
    }
  }
  return Array.from(found);
}

async function precacheAppShellAndAssets() {
  const cache = await caches.open(CACHE_NAME);
  await cache.addAll(CORE_FILES);

  try {
    const htmlRes = await fetch("./index.html", { cache: "no-cache" });
    if (!htmlRes.ok) return;
    const htmlText = await htmlRes.text();
    await cache.put("./index.html", new Response(htmlText, {
      status: htmlRes.status,
      statusText: htmlRes.statusText,
      headers: htmlRes.headers,
    }));

    const initialAssets = extractAssetPathsFromText(
      htmlText,
      /(?:\.?\/)?assets\/[A-Za-z0-9._-]+\.(?:js|css|wasm)/g
    );

    const extraAssets = new Set(initialAssets);

    // Scan built JS entry chunks for dynamic/wasm asset paths (e.g. dmedit_wasm_bg-*.wasm)
    for (const assetPath of initialAssets) {
      if (!assetPath.endsWith(".js")) continue;
      try {
        const jsRes = await fetch(assetPath, { cache: "no-cache" });
        if (!jsRes.ok) continue;
        const jsClone = jsRes.clone();
        await cache.put(assetPath, jsClone);
        const jsText = await jsRes.text();
        const wasmAndChunkPaths = extractAssetPathsFromText(
          jsText,
          /(?:\.?\/)?assets\/[A-Za-z0-9._-]+\.(?:js|css|wasm)/g
        );
        for (const p of wasmAndChunkPaths) {
          extraAssets.add(p);
        }
        // Also match bare hashed filenames like "dmedit_wasm_bg-xxxx.wasm"
        const bareWasmMatches = jsText.match(/dmedit_wasm_bg-[A-Za-z0-9_-]+\.wasm/g) || [];
        for (const name of bareWasmMatches) {
          extraAssets.add(`./assets/${name}`);
        }
      } catch {
        // Ignore single chunk scan failure; runtime fetch will still cache it
      }
    }

    const toCache = Array.from(extraAssets);
    if (toCache.length > 0) {
      await Promise.allSettled(
        toCache.map(async (url) => {
          const existing = await cache.match(url);
          if (!existing) {
            await cache.add(url);
          }
        })
      );
    }
  } catch {
    // Offline or partial install fallback: CORE_FILES are already cached
  }
}

self.addEventListener("install", (event) => {
  event.waitUntil(precacheAppShellAndAssets().then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  if (event.request.method !== "GET") return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;

  // Hashed Vite assets under /assets/ are immutable -> cache-first
  if (url.pathname.includes("/assets/")) {
    event.respondWith(
      caches.match(event.request).then((cached) => {
        if (cached) return cached;
        return fetch(event.request).then((resp) => {
          if (resp && resp.status === 200 && resp.type === "basic") {
            const clone = resp.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, clone));
          }
          return resp;
        });
      })
    );
    return;
  }

  // HTML / manifest / JSON data -> network-first with instant offline cache fallback
  event.respondWith(
    fetch(event.request)
      .then((resp) => {
        if (resp && resp.status === 200 && resp.type === "basic") {
          const clone = resp.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(event.request, clone));
        }
        return resp;
      })
      .catch(async () => {
        const matched = await caches.match(event.request);
        if (matched) return matched;
        if (event.request.mode === "navigate") {
          return caches.match("./index.html");
        }
        return undefined;
      })
  );
});
