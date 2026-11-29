import { readFile } from "node:fs/promises";
import { join } from "node:path";

export const artwork = {
  book: "https://books.google.com/books/content?id=FmyBAwAAQBAJ&printsec=frontcover&img=1&zoom=1",
  movie: "https://image.tmdb.org/t/p/w780/1pdfLvkbY9ohJlCjQH2CZjjYVvJ.jpg",
};

// Only the two comparison servers preload this module. They receive identical
// provider bytes so the visual comparison is independent of CDN cache changes.
if (process.env.RECAP_ARTWORK_FIXTURE_DIR) {
  const sources = new Map(
    await Promise.all(
      Object.entries(artwork).map(async ([key, url]) => [
        url,
        await readFile(
          join(process.env.RECAP_ARTWORK_FIXTURE_DIR, `${key}.jpg`),
        ),
      ]),
    ),
  );
  const fetchFromNetwork = globalThis.fetch;
  globalThis.fetch = (input, init) => {
    const url = input instanceof Request ? input.url : String(input);
    const bytes = sources.get(url);
    return bytes
      ? Promise.resolve(
          new Response(bytes, { headers: { "content-type": "image/jpeg" } }),
        )
      : fetchFromNetwork(input, init);
  };
}
