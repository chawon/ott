import { fileURLToPath } from "node:url";
import { build } from "esbuild";

await build({
  absWorkingDir: fileURLToPath(new URL("../", import.meta.url)),
  entryPoints: ["lib/chatgpt/approvalClient.ts"],
  outfile: "public/chatgpt-approval.js",
  platform: "browser",
  format: "esm",
  target: "es2017",
  bundle: true,
  minify: true,
  define: { "process.env.NODE_ENV": '"production"' },
});
