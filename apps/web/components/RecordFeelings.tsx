"use client";

import { useLocale, useTranslations } from "next-intl";
import FeelingIcon from "@/components/FeelingIcon";
import type { Title } from "@/lib/types";
import {
  type FeelingScore,
  ratingDisplay,
  ratingOptionsForType,
} from "@/lib/utils";
import styles from "./recording.module.css";

export default function RecordFeelings({
  value,
  type,
  onChange,
}: {
  value?: number | null;
  type?: Title["type"];
  onChange: (value: FeelingScore | null) => void;
}) {
  const locale = useLocale();
  const t = useTranslations("QuickLogCard");
  const selected = ratingDisplay(value, type)?.value;
  return (
    <fieldset className={styles.feelings}>
      <legend>
        {locale === "ko"
          ? "어떤 느낌으로 남았나요? (선택)"
          : "How did it feel? (optional)"}
      </legend>
      <div className={styles.feelingChoices}>
        {ratingOptionsForType(type, t).map((option) => (
          <button
            key={option.value}
            data-testid={`record-feeling-${option.value}`}
            type="button"
            aria-pressed={selected === option.value}
            onClick={() => onChange(option.value)}
          >
            <FeelingIcon value={option.value} type={type} size={24} />
            <span>{option.label}</span>
          </button>
        ))}
      </div>
      {selected !== undefined ? (
        <button
          type="button"
          className={styles.quiet}
          onClick={() => onChange(null)}
        >
          {locale === "ko" ? "느낌 선택 지우기" : "Clear feeling"}
        </button>
      ) : null}
    </fieldset>
  );
}
