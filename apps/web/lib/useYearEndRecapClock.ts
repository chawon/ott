"use client";

import { useEffect, useState } from "react";
import { nextRecapBoundary } from "./yearEndRecap";

/** Update only at campaign/date boundaries, including tabs resumed after midnight. */
export function useYearEndRecapClock() {
  const [now, setNow] = useState<Date | null>(null);
  useEffect(() => {
    let timeout: ReturnType<typeof setTimeout>;
    function update() {
      clearTimeout(timeout);
      const next = new Date();
      setNow(next);
      const boundary = nextRecapBoundary(next);
      if (boundary !== null) {
        timeout = setTimeout(update, Math.min(boundary - +next, 2_147_483_647));
      }
    }
    update();
    document.addEventListener("visibilitychange", update);
    return () => {
      clearTimeout(timeout);
      document.removeEventListener("visibilitychange", update);
    };
  }, []);
  return now;
}
