import { createHash } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { createRequire } from "node:module";
import { dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { build } from "esbuild";

const webRoot = new URL("../", import.meta.url);
const requireFromWeb = createRequire(new URL("../package.json", import.meta.url));

// The offline document must load without the Next.js runtime or its chunks.
await build({
  absWorkingDir: fileURLToPath(webRoot),
  entryPoints: ["components/OfflineAccount.tsx"],
  outfile: "public/offline/account-app.js",
  platform: "browser",
  target: "es2017",
  bundle: true,
  minify: true,
  // Hoisted peers and the Web workspace can otherwise contribute different React versions.
  // Package-directory aliases also cover react/jsx-runtime and react-dom/client.
  alias: {
    react: dirname(requireFromWeb.resolve("react/package.json")),
    "react-dom": dirname(requireFromWeb.resolve("react-dom/package.json")),
  },
  define: { "process.env.NODE_ENV": '"production"' },
});

// Static document and bundle changes trigger a worker update as one cache revision.
const offlineRoot = new URL("public/offline/", webRoot);
const files = [
  "ko.html", "en.html", "account-ko.html", "account-en.html",
  "account-app.js", "account-app.css", "page.css",
];
const assets = await Promise.all(files.map((file) => readFile(new URL(file, offlineRoot))));
const hash = createHash("sha256");
for (const asset of assets) hash.update(asset);
const revision = hash.digest("hex").slice(0, 16);
await writeFile(new URL("revision.js", offlineRoot), `self.ottlineOfflineRevision = "${revision}";\n`);
