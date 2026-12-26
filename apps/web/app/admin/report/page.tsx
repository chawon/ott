import { redirect } from "next/navigation";
import { adminOverviewHref } from "@/lib/admin-overview.mjs";

export default async function AdminReportPage({
  searchParams,
}: {
  searchParams: Promise<{ date?: string | string[] }>;
}) {
  const { date } = await searchParams;
  redirect(adminOverviewHref(typeof date === "string" ? date : undefined));
}
