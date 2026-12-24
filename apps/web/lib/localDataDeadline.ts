const LOCAL_DATA_WAIT_MS = 4_000;

export class LocalDataUnavailable extends Error {
  constructor() {
    super("Could not check records on this device");
    this.name = "LocalDataUnavailable";
  }
}

// Bound the caller's wait. IndexedDB may still be opening or waiting for a lock.
export async function waitForLocalData<T>(work: PromiseLike<T>): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      work,
      new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new LocalDataUnavailable()), LOCAL_DATA_WAIT_MS);
      }),
    ]);
  } catch {
    throw new LocalDataUnavailable();
  } finally {
    clearTimeout(timer);
  }
}
