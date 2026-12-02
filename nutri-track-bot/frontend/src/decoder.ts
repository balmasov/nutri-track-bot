// Live barcode decoding with zxing-wasm (ZXing-C++ compiled to WebAssembly). The module and its .wasm are
// self-hosted (no CDN) and loaded only when the scanner is opened.
import wasmUrl from "zxing-wasm/reader/zxing_reader.wasm?url";

type Reader = typeof import("zxing-wasm/reader");
let reader: Promise<Reader> | null = null;

function load(): Promise<Reader> {
  if (!reader) {
    reader = import("zxing-wasm/reader").then((module) => {
      module.prepareZXingModule({
        overrides: { locateFile: (path: string, prefix: string) => (path.endsWith(".wasm") ? wasmUrl : prefix + path) },
      });
      return module;
    });
  }
  return reader;
}

/** Starts downloading the decoder in the background. */
export function preload(): void {
  void load().catch(() => undefined);
}

/** The first valid retail barcode (EAN-13/8, UPC-A/E) in a frame, or null. */
export async function decodeFrame(image: ImageData): Promise<string | null> {
  const module = await load();
  const results = await module.readBarcodes(image, {
    formats: ["EAN13", "EAN8", "UPCA", "UPCE"],
    tryHarder: true,
    maxNumberOfSymbols: 1,
  });
  const hit = results.find((r) => r.isValid && /^\d{8,13}$/.test(r.text));
  return hit ? hit.text : null;
}
