"use client";

import { WifiOff } from "lucide-react";
import { useTranslations } from "next-intl";
import { Link } from "@/i18n/routing";

export default function OfflinePage() {
  const t = useTranslations("Offline");
  const tAccount = useTranslations("Account");
  return (
    <div className="flex min-h-[60vh] flex-col items-center justify-center p-6 text-center">
      <div className="mb-6 rounded-full bg-muted p-6">
        <WifiOff aria-hidden="true" className="h-12 w-12 text-muted-foreground" />
      </div>
      <h1 className="mb-2 text-2xl font-bold text-foreground">
        {t("title")}
      </h1>
      <p className="max-w-xs text-muted-foreground">
        {t("description")}
      </p>
      <Link
        href="/account"
        className="mt-4 inline-flex min-h-12 items-center rounded-lg border border-border px-4 font-semibold focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      >
        {tAccount("titleModern")}
      </Link>
    </div>
  );
}
