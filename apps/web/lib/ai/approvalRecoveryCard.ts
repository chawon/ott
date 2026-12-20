import { Account as accountEn } from "@/messages/en.json";
import { Account as accountKo } from "@/messages/ko.json";
import { createPairingRecoveryCardBlob } from "@/lib/recoveryCard";
import { downloadBlob } from "@/lib/share";

export async function saveApprovalRecoveryCard(code: string, locale: "ko" | "en") {
  const copy = locale === "ko" ? accountKo : accountEn;
  const card = await createPairingRecoveryCardBlob(code, {
    eyebrow: copy.recoveryCardEyebrow,
    title: locale === "ko" ? "ottline 복구 카드" : copy.recoveryCardTitle,
    subtitle: copy.recoveryCardSubtitle,
    codeLabel: copy.recoveryCardCodeLabel,
    instructionTitle: copy.recoveryCardInstructionTitle,
    instructionBody: copy.recoveryCardInstructionBody,
    warningTitle: copy.recoveryCardWarningTitle,
    warningBody: copy.recoveryCardWarningBody,
    footer: copy.recoveryCardFooter,
  });
  await downloadBlob(card, "ottline-recovery-card.png");
}
