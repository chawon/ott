import {
  countLogsLocal,
  getDeviceId,
  getPairingCode,
  getUserId,
} from "./localStore";
import { hasSyncedLogCache } from "./sync";

export type RecordState = "loading" | "empty" | "has_records";

export function getRecordScope() {
  const userId = getUserId();
  const deviceId = getDeviceId();
  const paired = Boolean(getPairingCode());
  return {
    userId,
    deviceId,
    paired,
    canConfirmEmpty:
      (!userId && !deviceId && !paired) ||
      Boolean(userId && deviceId && hasSyncedLogCache(userId)),
  };
}

export function classifyRecordState(
  count: number,
  canConfirmEmpty: boolean,
): RecordState {
  if (count > 0) return "has_records";
  return canConfirmEmpty ? "empty" : "loading";
}

export async function readRecordState(): Promise<RecordState> {
  try {
    const scope = getRecordScope();
    const count = await countLogsLocal();
    const current = getRecordScope();
    if (current.userId !== scope.userId || current.deviceId !== scope.deviceId)
      return "loading";
    return classifyRecordState(
      count,
      scope.canConfirmEmpty && current.canConfirmEmpty,
    );
  } catch {
    return "loading";
  }
}
