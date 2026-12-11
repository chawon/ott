import { liveQuery } from "dexie";
import { NextIntlClientProvider } from "next-intl";
import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";

import { listAllLogsLocal } from "@/lib/localStore";
import type { WatchLog } from "@/lib/types";
import {
  AiTimelineCopy as enCopy,
  Common as enCommon,
  QuickLogCard as enQuick,
  Status as enStatus,
} from "@/messages/en.json";
import {
  AiTimelineCopy as koCopy,
  Common as koCommon,
  QuickLogCard as koQuick,
  Status as koStatus,
} from "@/messages/ko.json";

import AiTimelineCopySection from "./AiTimelineCopySection";

const messages = {
  en: { AiTimelineCopy: enCopy, Common: enCommon, QuickLogCard: enQuick, Status: enStatus },
  ko: { AiTimelineCopy: koCopy, Common: koCommon, QuickLogCard: koQuick, Status: koStatus },
};

function OfflineAccount() {
  const [records, setRecords] = useState<{
    logs: WatchLog[];
    state: "loading" | "ready" | "unavailable";
  }>({ logs: [], state: "loading" });

  useEffect(() => {
    const subscription = liveQuery(listAllLogsLocal).subscribe({
      next: (logs) => setRecords({ logs, state: "ready" }),
      error: () => setRecords({ logs: [], state: "unavailable" }),
    });
    return () => subscription.unsubscribe();
  }, []);

  return <AiTimelineCopySection logs={records.logs} state={records.state} />;
}

const container = document.getElementById("offline-account");
if (container) {
  const locale = document.documentElement.lang === "en" ? "en" : "ko";
  createRoot(container).render(
    <NextIntlClientProvider locale={locale} messages={messages[locale]}>
      <OfflineAccount />
    </NextIntlClientProvider>,
  );
}
