import fs from "node:fs";
import path from "node:path";

export function loadWidgetHtml(
  config: Record<string, unknown>,
  publicOrigin: string,
  templateName = "chatgpt-widget-v2.html",
) {
  const publicDir = path.join(process.cwd(), "public");
  const template = fs.readFileSync(path.join(publicDir, templateName), "utf8");
  const fontPath = "/fonts/PretendardVariable.woff2";
  const styles = fs.readFileSync(path.join(publicDir, "chatgpt-v2.css"), "utf8")
    .replace(fontPath, new URL(fontPath, publicOrigin).href);
  return template
    .replace("/* __OTTLINE_V2_STYLES__ */", () => styles)
    .replace(
      "__OTTLINE_CHATGPT_CONFIG__",
      () => JSON.stringify(config).replace(/</g, "\\u003c"),
    );
}
