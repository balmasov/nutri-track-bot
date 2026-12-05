import { api, type Nutrients, type ProductCard, type SearchItem } from "../api";
import { amount, clear, fromGrams, h, loading, num, nutrients, parseNumber, showError, t, toGrams, unitLabel } from "../app";
import { haptic } from "../telegram";

const MEALS = ["breakfast", "lunch", "dinner", "snack"] as const;
type Meal = (typeof MEALS)[number];
const DEBOUNCE_MS = 250;
const MIN_QUERY = 2;

/** Meal by the time of day (as the chat's default meal); only a hint, the user picks. */
function mealByClock(): Meal {
  const minutes = new Date().getHours() * 60 + new Date().getMinutes();
  if (minutes < 10 * 60 + 30) return "breakfast";
  if (minutes < 15 * 60) return "lunch";
  if (minutes < 21 * 60) return "dinner";
  return "snack";
}

function scale(n: Nutrients | null, grams: number): Nutrients | null {
  if (!n) return null;
  const f = grams / 100;
  const s = (v: number | null) => (v === null ? null : v * f);
  return { kcal: s(n.kcal), protein: s(n.protein), fat: s(n.fat), carbs: s(n.carbs) };
}

/**
 * "Add food" of the calendar: meal, live search (the user's recipes first, then foods; the recent foods while the
 * query is empty), then an amount in the user's unit (or 1 label serving) → logged to {@code date}. Stays open after
 * logging so several foods can be added in a row.
 */
export function renderAddFood(panel: HTMLElement, date: string, title: string, isToday: boolean,
                              onLogged: () => Promise<void>, onClose: () => void): void {
  let meal: Meal = isToday ? mealByClock() : "snack";
  let seq = 0;
  let timer: number | undefined;

  const mealGroup = h("div", { class: "segmented", role: "radiogroup", "aria-label": t("add_food_meal") },
    ...MEALS.map((m) => h("label", {},
      h("input", { type: "radio", name: "add-meal", value: m, checked: m === meal, onchange: () => { meal = m; } }),
      h("span", {}, t(`meal_${m}`)))));
  const search = h("input", { type: "search", class: "food-search", placeholder: t("add_food_search"),
    "aria-label": t("add_food_search"), autocomplete: "off", enterkeyhint: "search", "data-testid": "add-food-search" });
  const status = h("p", { class: "small logged-status", role: "status" });
  const body = h("div", { class: "add-body" });

  search.addEventListener("input", () => {
    window.clearTimeout(timer);
    timer = window.setTimeout(() => void find(), DEBOUNCE_MS);
  });
  search.addEventListener("keydown", (e) => {
    if ((e as KeyboardEvent).key === "Enter") {
      e.preventDefault();
      window.clearTimeout(timer);
      void find();
    }
  });

  clear(panel,
    h("div", { class: "row between" },
      h("h3", { class: "add-title" }, t("add_food_title", title)),
      h("button", { class: "icon", "aria-label": t("add_food_close"), onclick: onClose }, "✕")),
    mealGroup, h("div", { class: "row" }, search), status, body);

  async function find(): Promise<void> {
    const query = search.value.trim();
    const mine = ++seq;
    if (query.length === 0) {
      await showRecent(mine);
      return;
    }
    if (query.length < MIN_QUERY) {
      clear(body, h("p", { class: "muted small" }, t("add_food_min")));
      return;
    }
    if (!body.querySelector(".results")) clear(body, loading());
    try {
      const items = await api.get<SearchItem[]>(`/foods/search?q=${encodeURIComponent(query)}`);
      if (mine !== seq) return; // a newer query is on its way
      clear(body, items.length ? list(items) : h("p", { class: "muted" }, t("no_results")));
    } catch (e) {
      if (mine === seq) {
        clear(body);
        showError(e);
      }
    }
  }

  async function showRecent(mine: number): Promise<void> {
    clear(body, loading());
    try {
      const items = await api.get<SearchItem[]>("/foods/recent");
      if (mine !== seq) return;
      clear(body,
        h("h4", {}, t("add_food_recent")),
        items.length ? list(items) : h("p", { class: "muted small" }, t("add_food_recent_empty")));
    } catch (e) {
      if (mine === seq) {
        clear(body);
        showError(e);
      }
    }
  }

  function list(items: SearchItem[]): HTMLElement {
    return h("ul", { class: "list results", "data-testid": "add-food-results" }, ...items.map((item) =>
      h("li", {}, h("button", { class: "list-item", onclick: () => void choose(item) },
        h("div", {}, item.name),
        h("div", { class: "muted small" }, [
          item.brand,
          item.kind === "recipe" ? t("add_food_recipe") : null,
          item.per100?.kcal != null ? `${num(item.per100.kcal)} ${t("kcal")} ${t(item.basisUnit === "ml" ? "per100ml_suffix" : "per100_suffix")}` : null,
          item.lastGrams ? t("add_food_last", amount(item.lastGrams)) : null,
        ].filter(Boolean).join(" · "))))));
  }

  async function choose(item: SearchItem): Promise<void> {
    seq++;
    let card: ProductCard | null = null;
    if (item.kind === "food" && item.ref) {
      clear(body, loading());
      try {
        card = await api.get<ProductCard>(`/foods/product?ref=${encodeURIComponent(item.ref)}`);
      } catch (e) {
        showError(e);
        void find();
        return;
      }
    }
    showForm(item, card);
  }

  function showForm(item: SearchItem, card: ProductCard | null): void {
    const per100 = card?.per100 ?? item.per100;
    const unit = (card?.basisUnit ?? item.basisUnit) === "ml" ? "ml" : unitLabel();
    const input = h("input", { type: "text", inputmode: "decimal", class: "amount", placeholder: unit, "aria-label": unit,
      "data-testid": "add-food-amount" });
    if (item.lastGrams) input.value = String(Math.round(fromGrams(item.lastGrams) * 10) / 10);
    const preview = h("p", { class: "totals", "aria-live": "polite" });
    const grams = () => {
      const value = parseNumber(input.value);
      return value > 0 ? (unit === "ml" ? value : toGrams(value)) : NaN;
    };
    const update = () => {
      const g = grams();
      clear(preview, g > 0 ? nutrients(scale(per100, g)) : "");
    };
    input.addEventListener("input", update);
    update();
    const serving = card?.serving ?? null;
    clear(body, h("div", { class: "chosen", "data-testid": "add-food-chosen" },
      h("button", { class: "secondary", onclick: () => void find() }, t("add_food_back")),
      h("h3", {}, item.name),
      item.brand ? h("p", { class: "muted small" }, item.brand) : null,
      h("p", { class: "small" }, `${nutrients(per100)} ${t(unit === "ml" ? "per100ml_suffix" : "per100_suffix")}`),
      serving ? h("p", { class: "small" }, `${t("serving")}: ${serving.description ?? amount(serving.size)} · ${nutrients(serving.perServing)}`) : null,
      card?.attribution ? h("p", { class: "muted small attribution" }, card.attribution) : null,
      h("label", {}, t(item.kind === "recipe" ? "add_food_cooked_amount" : "add_food_amount")),
      h("form", { class: "row", onsubmit: (e: Event) => {
        e.preventDefault();
        const g = grams();
        if (g > 0) void log(item, { grams: g });
        else input.focus();
      } }, input, h("span", { class: "muted" }, unit), h("button", { type: "submit", class: "primary grow" }, t("log_amount"))),
      preview,
      serving ? h("button", { class: "secondary wide", onclick: () => void log(item, { servings: 1 }) }, t("log_serving")) : null));
    input.focus();
  }

  async function log(item: SearchItem, how: { grams?: number; servings?: number }): Promise<void> {
    const request = item.kind === "recipe"
      ? { recipeId: item.recipeId, grams: how.grams, meal, date }
      : { ref: item.ref, ...how, meal, date };
    try {
      await api.post("/diary/entries", request);
      haptic("success");
      clear(status, t("add_food_logged", item.name));
      search.value = "";
      await onLogged();
      void find();
      search.focus();
    } catch (e) {
      showError(e);
    }
  }

  void find();
  search.focus();
}
