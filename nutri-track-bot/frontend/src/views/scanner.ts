import { api, ApiError, type ProductCard } from "../api";
import { amount, clear, h, loading, navigate, nutrients, parseNumber, showError, t, toGrams, unitLabel } from "../app";
import { decodeFrame, preload } from "../decoder";
import { haptic } from "../telegram";

let stream: MediaStream | null = null;
let scanning = false;

/** Stops the camera (leaving the tab, a hit, or the stop button). */
export function stopScanner(): void {
  scanning = false;
  stream?.getTracks().forEach((track) => track.stop());
  stream = null;
}

/** Longer side of photos sent to the server decoder (the server scales larger ones down anyway). */
const MAX_UPLOAD_SIDE = 2048;
const FRAME_INTERVAL_MS = 200;

export function renderScanner(view: HTMLElement): void {
  preload();
  const status = h("p", { class: "muted small", role: "status" });
  const video = h("video", { playsinline: true, muted: true, autoplay: true, class: "camera", hidden: true });
  const result = h("section", { class: "result" });
  const start = h("button", { class: "primary wide", onclick: () => void startCamera() }, t("scan_start"));
  const stop = h("button", { class: "secondary wide", hidden: true, onclick: () => { stopScanner(); reset(); } }, t("scan_stop"));
  const photo = h("input", { type: "file", accept: "image/*", capture: "environment", hidden: true });
  photo.addEventListener("change", () => { if (photo.files?.[0]) void upload(photo.files[0]); photo.value = ""; });
  const digits = h("input", { type: "text", inputmode: "numeric", pattern: "[0-9]*", maxlength: 13, placeholder: t("scan_digits"), "aria-label": t("scan_digits") });

  clear(view,
    h("h2", {}, t("scan_title")),
    start, stop, video, status,
    h("button", { class: "secondary wide", onclick: () => photo.click() }, t("scan_photo")), photo,
    h("form", { class: "row", onsubmit: (e: Event) => { e.preventDefault(); void lookup(digits.value.trim()); } },
      digits, h("button", { type: "submit", class: "primary" }, t("scan_lookup"))),
    result);

  function reset(): void {
    video.hidden = true;
    stop.hidden = true;
    start.hidden = false;
  }

  async function startCamera(): Promise<void> {
    clear(result);
    if (!navigator.mediaDevices?.getUserMedia) {
      clear(status, t("scan_camera_unavailable"));
      return;
    }
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: "environment" }, width: { ideal: 1280 }, height: { ideal: 720 } },
        audio: false,
      });
    } catch {
      clear(status, t("scan_camera_unavailable"));
      return;
    }
    video.srcObject = stream;
    video.hidden = false;
    start.hidden = true;
    stop.hidden = false;
    clear(status, t("scan_hint"));
    await video.play().catch(() => undefined);
    scanning = true;
    void loop();
  }

  /** Decodes frames until the same code is read twice in a row (guards against misreads). */
  async function loop(): Promise<void> {
    const canvas = document.createElement("canvas");
    const context = canvas.getContext("2d", { willReadFrequently: true });
    let previous: string | null = null;
    while (scanning && context) {
      if (video.videoWidth > 0) {
        canvas.width = video.videoWidth;
        canvas.height = video.videoHeight;
        context.drawImage(video, 0, 0);
        try {
          const code = await decodeFrame(context.getImageData(0, 0, canvas.width, canvas.height));
          if (code && code === previous) {
            stopScanner();
            reset();
            haptic("success");
            await lookup(code);
            return;
          }
          previous = code;
        } catch {
          stopScanner();
          reset();
          clear(status, t("scan_decoder_failed"));
          return;
        }
      }
      await new Promise((resolve) => setTimeout(resolve, FRAME_INTERVAL_MS));
    }
  }

  async function lookup(code: string): Promise<void> {
    if (!/^(\d{8}|\d{12}|\d{13})$/.test(code)) {
      showError(new ApiError(400, "bad_barcode"));
      return;
    }
    clear(result, loading());
    try {
      show(await api.get<ProductCard>(`/barcode/${code}`));
    } catch (e) {
      clear(result);
      showError(e);
    }
  }

  async function upload(file: File): Promise<void> {
    stopScanner();
    reset();
    clear(result, loading());
    const form = new FormData();
    form.append("image", await downscale(file), "barcode.jpg");
    try {
      show(await api.upload<ProductCard>("/barcode/decode", form));
    } catch (e) {
      clear(result);
      showError(e);
    }
  }

  function show(card: ProductCard): void {
    if (!card.found) {
      clear(result, h("div", { class: "card" }, h("p", {}, t("scan_not_found", card.gtin ?? ""))));
      return;
    }
    const grams = h("input", { type: "text", inputmode: "decimal", class: "amount", placeholder: unitLabel(), "aria-label": unitLabel() });
    clear(result, h("div", { class: "card", "data-testid": "product" },
      h("h3", {}, card.name ?? card.gtin),
      card.brand ? h("p", { class: "muted small" }, card.brand) : null,
      h("p", {}, `${nutrients(card.per100)} ${t(card.basisUnit === "ml" ? "per100ml_suffix" : "per100_suffix")}`),
      card.serving ? h("p", { class: "small" }, `${t("serving")}: ${card.serving.description ?? amount(card.serving.size)} · ${nutrients(card.serving.perServing)}`) : null,
      h("p", { class: "muted small" }, `${t("source")}: ${t(`source_${card.source}`)} · ${card.gtin}`),
      card.attribution ? h("p", { class: "muted small attribution" }, card.attribution) : null,
      card.serving ? h("button", { class: "primary wide", onclick: () => void log(card, { servings: 1 }) }, t("log_serving")) : null,
      h("form", { class: "row", onsubmit: (e: Event) => {
        e.preventDefault();
        const value = parseNumber(grams.value);
        if (value > 0) void log(card, { grams: toGrams(value) });
        else grams.focus();
      } }, grams, h("button", { type: "submit", class: "primary" }, t("log_amount")))));
  }

  async function log(card: ProductCard, amountRequest: { grams?: number; servings?: number }): Promise<void> {
    try {
      const logged = await api.post<{ date: string }>("/diary/entries", { ref: card.ref, ...amountRequest });
      haptic("success");
      clear(result, h("div", { class: "card" }, h("p", {}, t("logged")),
        h("button", { class: "secondary", onclick: () => navigate(`diary/${logged.date}`) }, t("open_diary"))));
    } catch (e) {
      showError(e);
    }
  }
}

/** A JPEG of at most {@link MAX_UPLOAD_SIDE} px; the original file if the browser cannot decode it (e.g. HEIC). */
async function downscale(file: File): Promise<Blob> {
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_UPLOAD_SIDE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext("2d")!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close();
    return await new Promise<Blob>((resolve, reject) =>
      canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("toBlob"))), "image/jpeg", 0.9));
  } catch {
    return file;
  }
}
