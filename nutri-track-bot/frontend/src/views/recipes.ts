import { api, ApiError, type Cookware, type Food, type RecipeDetail, type Recipes, type Version } from "../api";
import { amount, clear, fromGrams, h, loading, navigate, num, nutrients, parseNumber, showError, t, toGrams, unitLabel } from "../app";
import { confirm, haptic, setBack } from "../telegram";

/** Routes: #/recipes (list) and #/recipes/<id> (versions + the draft editor). */
export function renderRecipes(view: HTMLElement, rest: string[]): void {
  const id = Number(rest[0]);
  if (rest[0] && Number.isInteger(id) && id > 0) renderRecipe(view, id);
  else void renderList(view);
}

async function renderList(view: HTMLElement): Promise<void> {
  clear(view, loading());
  let data: Recipes;
  try {
    data = await api.get<Recipes>("/recipes");
  } catch (e) {
    clear(view);
    showError(e);
    return;
  }
  const name = h("input", { type: "text", maxlength: 64, placeholder: t("new_recipe_name"), "aria-label": t("new_recipe_name") });
  const create = h("form", { class: "row", onsubmit: (e: Event) => { e.preventDefault(); void createRecipe(name.value); } },
    name, h("button", { type: "submit", class: "primary" }, t("create")));
  clear(view,
    h("h2", {}, t("tab_recipes")),
    data.draft ? h("button", { class: "card banner", onclick: () => navigate(`recipes/${data.draft!.recipeId}`) },
      t("draft_in_progress", data.draft.recipeName)) : null,
    data.recipes.length
      ? h("ul", { class: "list" }, ...data.recipes.map((r) => h("li", {},
        h("button", { class: "list-item", onclick: () => navigate(`recipes/${r.id}`) },
          h("div", {}, r.name),
          h("div", { class: "muted small" }, r.latest.weightOnly ? t("weight_only")
            : `${t("per100_cooked")}: ${nutrients(r.latest.per100Cooked)}`)))))
      : h("p", { class: "muted" }, t("recipes_empty")),
    h("h3", {}, t("new_recipe")),
    create);
}

async function createRecipe(name: string): Promise<void> {
  if (!name.trim()) return;
  try {
    const draft = await api.post<Version>("/recipes", { name: name.trim() });
    haptic("success");
    navigate(`recipes/${draft.recipeId}`);
  } catch (e) {
    showError(e);
  }
}

function renderRecipe(view: HTMLElement, id: number): void {
  setBack(() => navigate("recipes"));
  async function reload(): Promise<void> {
    clear(view, loading());
    try {
      const [recipe, cookware] = await Promise.all([
        api.get<RecipeDetail>(`/recipes/${id}`),
        api.get<Cookware[]>("/recipes/cookware"),
      ]);
      draw(recipe, cookware);
    } catch (e) {
      clear(view);
      showError(e);
    }
  }

  function draw(recipe: RecipeDetail, cookware: Cookware[]): void {
    const latest = recipe.versions[0];
    clear(view,
      h("h2", {}, recipe.name),
      recipe.draft
        ? draftEditor(recipe.draft, cookware, reload)
        : latest ? h("button", { class: "primary wide", onclick: () => void edit() }, t("edit")) : null,
      recipe.versions.length ? h("h3", {}, t("versions")) : null,
      ...recipe.versions.map((v) => versionCard(v, cookware)),
    );
  }

  async function edit(): Promise<void> {
    try {
      await api.post(`/recipes/${id}/edit`);
      haptic("success");
      await reload();
    } catch (e) {
      showError(e);
    }
  }

  void reload();
}

function weights(v: Version, cookware: Cookware[]): string {
  const parts: string[] = [];
  if (v.rawTotalGrams !== null) parts.push(`${t("raw_total")}: ${amount(v.rawTotalGrams)}`);
  if (v.cookedWeightGrams !== null) parts.push(`${t("cooked_total")}: ${amount(v.cookedWeightGrams)}`);
  const pot = cookware.find((c) => c.id === v.cookwareId);
  if (pot) parts.push(`${t("cookware")}: ${pot.name}`);
  return parts.join(" · ");
}

/** A ready version: read-only (immutable); ingredients load on demand. */
function versionCard(v: Version, cookware: Cookware[]): HTMLElement {
  const body = h("div");
  const details = h("details", { class: "card version", "data-version": v.versionNo },
    h("summary", {}, `${t("version", v.versionNo)} · `, v.weightOnly ? t("weight_only") : nutrients(v.per100Cooked),
      v.weightOnly ? "" : ` ${t("per100_suffix")}`),
    body);
  details.addEventListener("toggle", async () => {
    if (!details.open || body.childElementCount) return;
    clear(body, loading());
    try {
      const full = await api.get<Version>(`/recipes/${v.recipeId}/versions/${v.id}`);
      clear(body,
        h("p", { class: "muted small" }, weights(full, cookware)),
        full.totals ? h("p", { class: "small" }, `${t("totals")}: ${nutrients(full.totals)}`) : null,
        ingredientTable(full, null),
        h("p", { class: "muted small" }, t("ready_readonly")));
    } catch (e) {
      clear(body);
      showError(e);
    }
  });
  return details;
}

/** Ingredients; with {@code onChange} the amounts are editable (the unfinished version only). */
function ingredientTable(v: Version, onChange: ((version: Version) => void) | null): HTMLElement {
  const ingredients = v.ingredients ?? [];
  if (!ingredients.length) return h("p", { class: "muted small" }, t(v.weightOnly ? "weight_only" : "no_ingredients"));
  return h("table", { class: "ingredients" },
    h("thead", {}, h("tr", {}, h("th", {}, t("ingredient")), h("th", { class: "num" }, unitLabel()), h("th", { class: "num" }, t("kcal")),
      onChange ? h("th", {}) : null)),
    h("tbody", {}, ...ingredients.map((i) => {
      let cell: Node | string = amount(i.grams);
      if (onChange) {
        const input = h("input", { type: "text", inputmode: "decimal", class: "amount", value: num(fromGrams(i.grams), 1).replace(/[\s  ]/g, ""),
          "aria-label": `${i.name} ${unitLabel()}` });
        input.addEventListener("change", async () => {
          const value = parseNumber(input.value);
          if (!(value > 0)) { showError(new ApiError(400, "bad_amount")); return; }
          try {
            onChange(await api.put<Version>(`/recipes/draft/ingredients/${i.id}`, { grams: toGrams(value) }));
          } catch (e) {
            showError(e);
          }
        });
        cell = input;
      }
      return h("tr", {},
        h("td", {}, i.name),
        h("td", { class: "num" }, cell),
        h("td", { class: "num" }, num(i.values.kcal)),
        onChange ? h("td", {}, h("button", { class: "icon danger", "aria-label": t("remove"), onclick: async () => {
          try {
            onChange(await api.del<Version>(`/recipes/draft/ingredients/${i.id}`));
          } catch (e) {
            showError(e);
          }
        } }, "✕")) : null);
    })));
}

/** The unfinished version: ingredients, ingredient search, cookware + cooked weight → ready. */
function draftEditor(initial: Version, cookware: Cookware[], reload: () => Promise<void>): HTMLElement {
  const box = h("section", { class: "card draft", "data-testid": "draft" });
  let v = initial;

  function draw(): void {
    const search = h("input", { type: "search", placeholder: t("search_food"), "aria-label": t("search_food") });
    const results = h("ul", { class: "list results" });
    let timer = 0;
    search.addEventListener("input", () => {
      window.clearTimeout(timer);
      timer = window.setTimeout(() => void find(search.value, results), 300);
    });

    const pot = h("select", { "aria-label": t("cookware") },
      h("option", { value: "" }, t("cookware_none")),
      ...cookware.map((c) => h("option", { value: c.id, selected: c.id === v.cookwareId }, `${c.name} (${amount(c.tareGrams)})`)));
    const weight = h("input", { type: "text", inputmode: "decimal", "aria-label": t("cooked_weight") });
    const weightLabel = h("label", {}, t("cooked_weight_net", unitLabel()));
    const updateLabel = () => clear(weightLabel, pot.value ? t("cooked_weight_gross", unitLabel()) : t("cooked_weight_net", unitLabel()));
    pot.addEventListener("change", updateLabel);
    updateLabel();
    const needsRaw = !(v.ingredients ?? []).length;
    const raw = h("input", { type: "text", inputmode: "decimal", "aria-label": t("raw_weight") });

    clear(box,
      h("h3", {}, `${t("version", v.versionNo)} · ${t(`status_${v.status}`)}`),
      ingredientTable(v, (next) => { v = next; draw(); }),
      h("h4", {}, t("add_ingredient")),
      search, results,
      h("h4", {}, t("finish_title")),
      needsRaw ? h("label", {}, t("raw_weight", unitLabel())) : null,
      needsRaw ? raw : null,
      h("label", {}, t("cookware")), pot,
      weightLabel, weight,
      h("div", { class: "row" },
        h("button", { class: "primary", onclick: () => void cook(pot.value, weight.value, raw.value) }, t("finish")),
        h("button", { class: "secondary", onclick: () => void discard() }, t("cancel_draft"))),
      h("p", { class: "muted small" }, t("draft_note")));
  }

  async function find(query: string, results: HTMLElement): Promise<void> {
    if (query.trim().length < 2) { clear(results); return; }
    try {
      const foods = await api.get<Food[]>(`/recipes/foods?q=${encodeURIComponent(query.trim())}`);
      clear(results, ...(foods.length ? foods.map((f) => h("li", {}, foodPicker(f))) : [h("li", { class: "muted" }, t("no_results"))]));
    } catch (e) {
      showError(e);
    }
  }

  function foodPicker(f: Food): HTMLElement {
    const qty = h("input", { type: "text", inputmode: "decimal", class: "amount", placeholder: unitLabel(), "aria-label": `${f.name} ${unitLabel()}` });
    return h("form", { class: "row food", onsubmit: async (e: Event) => {
      e.preventDefault();
      const value = parseNumber(qty.value);
      if (!(value > 0)) { qty.focus(); return; }
      try {
        v = await api.post<Version>("/recipes/draft/ingredients", { foodId: f.id, grams: toGrams(value) });
        haptic("success");
        draw();
      } catch (err) {
        showError(err);
      }
    } },
    h("div", { class: "grow" }, h("div", {}, f.name), h("div", { class: "muted small" }, `${nutrients(f.per100)} ${t("per100_suffix")}`)),
    qty, h("button", { type: "submit", class: "primary" }, "+"));
  }

  async function cook(potId: string, weightText: string, rawText: string): Promise<void> {
    const weight = parseNumber(weightText);
    if (!(weight > 0)) { showError(new ApiError(400, "bad_amount")); return; }
    const rawValue = parseNumber(rawText);
    try {
      await api.post<Version>("/recipes/draft/cook", {
        weightGrams: toGrams(weight),
        cookwareId: potId ? Number(potId) : null,
        rawGrams: rawValue > 0 ? toGrams(rawValue) : null,
      });
      haptic("success");
      await reload();
    } catch (e) {
      showError(e);
    }
  }

  async function discard(): Promise<void> {
    if (!(await confirm(t("cancel_confirm")))) return;
    try {
      await api.del("/recipes/draft");
      navigate("recipes"); // a new recipe without a ready version is gone with its draft
    } catch (e) {
      showError(e);
    }
  }

  draw();
  return box;
}
