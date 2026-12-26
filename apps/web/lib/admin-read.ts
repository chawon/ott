import "server-only";

export async function readAdminJson(path: string): Promise<unknown> {
  const backendUrl = process.env.BACKEND_URL?.replace(/\/$/, "");
  const token = process.env.ADMIN_ANALYTICS_TOKEN?.trim();
  if (!backendUrl || !token) return null;
  try {
    const response = await fetch(`${backendUrl}${path}`, {
      headers: { "X-Admin-Token": token, Accept: "application/json" },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
    return response.ok ? await response.json() : null;
  } catch {
    return null;
  }
}
