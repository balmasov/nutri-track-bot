import type { Me, Nutrients } from "./api";
import { ApiError } from "./api";
import { alert, haptic } from "./telegram";

/** The signed-in user's profile and texts, loaded once by main.ts (and replaced after settings changes). */
export const session: { me: Me } = { me: undefined as unknown as Me };

/** A text of messages*.properties (key without the miniapp_ prefix); %s placeholders are filled in order. */
export function t(key: string, ...args: (string | number)[]): string {
  let text = session.me?.texts[key] ?? key;
  for (const arg of args) text = text.replace("%s", String(arg));
  return text;
}

/** Goes to a route (#/<path>); the same route is rendered again. */
export function navigate(path: string): void {
  if (location.hash === `#/${path}`) window.dispatchEvent(new HashChangeEvent("hashchange"));
  else location.hash = `#/${path}`;
}

// --- DOM ---------------------------------------------------------------------------------------------

type Child = Node | string | null | undefined | false;

/** Creates an element; text is always set as text (never parsed as HTML). */
export function h<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  attrs: Record<string, string | number | boolean | ((e: Event) => void) | undefined> = {},
  ...children: Child[]
): HTMLElementTagNameMap[K] {
  const el = document.createElement(tag);
  for (const [name, value] of Object.entries(attrs)) {
    if (value === undefined || value === false) continue;
    if (typeof value === "function") el.addEventListener(name.replace(/^on/, ""), value);
    else if (value === true) el.setAttribute(name, "");
    else el.setAttribute(name, String(value));
  }
  for (const child of children) {
    if (child === null || child === undefined || child === false) continue;
    el.append(child);
  }
  return el;
}

export function clear(el: Element, ...children: Child[]): void {
  el.replaceChildren(...(children.filter((c) => c !== null && c !== undefined && c !== false) as (Node | string)[]));
}

export function loading(): HTMLElement {
  return h("p", { class: "muted center" }, t("loading"));
}

/** Shows an API error as a Telegram popup in the user's language. */
export function showError(error: unknown): void {
  const code = error instanceof ApiError ? error.code : "server";
  const key = `error_${code}`;
  haptic("error");
  alert(session.me?.texts[key] ?? t("error_server"));
}

// --- numbers and units ---------------------------------------------------------------------------

const MISSING = "—";

export function num(value: number | null | undefined, digits = 0): string {
  if (value === null || value === undefined || Number.isNaN(value)) return MISSING;
  return new Intl.NumberFormat(session.me?.lang ?? "en", { maximumFractionDigits: digits }).format(value);
}

export function lite(): boolean {
  return session.me.trackingMode === "lite";
}

/** Grams in the user's display unit ("120 g" / "4.2 oz"). Storage is always grams. */
export function amount(grams: number | null | undefined): string {
  if (grams === null || grams === undefined) return "";
  return session.me.unit === "oz"
    ? `${num(grams / session.me.gramsPerOunce, 1)} ${t("unit_oz")}`
    : `${num(grams, 0)} ${t("unit_g")}`;
}

/** An amount typed in the user's unit → grams. */
export function toGrams(value: number): number {
  return session.me.unit === "oz" ? value * session.me.gramsPerOunce : value;
}

export function fromGrams(grams: number): number {
  return session.me.unit === "oz" ? grams / session.me.gramsPerOunce : grams;
}

export function unitLabel(): string {
  return session.me.unit === "oz" ? t("unit_oz") : t("unit_g");
}

/** "350 kcal · P 20 · F 10 · C 40" (lite mode: kcal and protein only, as /today in the chat). */
export function nutrients(n: Nutrients | null | undefined): string {
  if (!n) return MISSING;
  // USDA "carbohydrate by difference" can be slightly negative; show such values as 0 (the stored data stays as is).
  const pos = (v: number | null) => (v === null ? null : Math.max(0, v));
  n = { kcal: pos(n.kcal), protein: pos(n.protein), fat: pos(n.fat), carbs: pos(n.carbs) };
  const parts = [`${num(n.kcal)} ${t("kcal")}`, `${t("protein_short")} ${num(n.protein, 1)}`];
  if (!lite()) parts.push(`${t("fat_short")} ${num(n.fat, 1)}`, `${t("carbs_short")} ${num(n.carbs, 1)}`);
  return parts.join(" · ");
}

/** Parses a typed number ("12,5" too); NaN when empty or invalid. */
export function parseNumber(text: string): number {
  const cleaned = text.trim().replace(",", ".");
  return cleaned === "" ? NaN : Number(cleaned);
}
