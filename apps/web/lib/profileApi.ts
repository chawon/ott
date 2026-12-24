import { apiForDevice } from "./api";
import {
  getDeviceIdentity,
  isCurrentDevice,
  isDeviceDisconnectPending,
  setCachedUserProfile,
} from "./localStore";
import { broadcastProfileUpdated } from "./profile";
import type { UpdateUserProfileRequest, UserProfile } from "./types";

export async function fetchUserProfile() {
  return updateProfileCache();
}

export async function saveUserProfile(request: UpdateUserProfileRequest) {
  return updateProfileCache({
    method: "PATCH",
    body: JSON.stringify(request),
  });
}

async function updateProfileCache(init?: RequestInit) {
  const device = getDeviceIdentity();
  if (!device) throw new Error("A device connection is required");
  const profile = await apiForDevice<UserProfile>(
    "/auth/profile",
    device,
    init,
  );
  if (!isCurrentDevice(device) || isDeviceDisconnectPending())
    throw new Error("The active device changed during the profile request");
  setCachedUserProfile(profile);
  broadcastProfileUpdated(profile);
  return profile;
}
