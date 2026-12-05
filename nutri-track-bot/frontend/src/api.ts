import { initData } from "./telegram";

export class ApiError extends Error {
  constructor(public status: number, public code: string) {
    super(code);
  }
}

const BASE = "/api/miniapp";

/** Every call carries the raw initData; the server validates its HMAC signature and age on each request. */
async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Authorization: `tma ${initData()}` };
  let payload: BodyInit | undefined;
  if (body instanceof FormData) {
    payload = body;
  } else if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    payload = JSON.stringify(body);
  }
  let response: Response;
  try {
    response = await fetch(BASE + path, { method, headers, body: payload });
  } catch {
    throw new ApiError(0, "network");
  }
  if (response.status === 204) return undefined as T;
  const text = await response.text();
  let json: unknown = undefined;
  try {
    json = text ? JSON.parse(text) : undefined;
  } catch {
    json = undefined;
  }
  if (!response.ok) {
    const code = (json as { error?: string } | undefined)?.error ?? "server";
    throw new ApiError(response.status, code);
  }
  return json as T;
}

export const api = {
  get: <T>(path: string) => request<T>("GET", path),
  post: <T>(path: string, body?: unknown) => request<T>("POST", path, body ?? {}),
  put: <T>(path: string, body: unknown) => request<T>("PUT", path, body),
  del: <T>(path: string) => request<T>("DELETE", path),
  upload: <T>(path: string, form: FormData) => request<T>("POST", path, form),
};

// --- API shapes (see MiniAppDto.java) ---------------------------------------------------------------

export interface Nutrients {
  kcal: number | null;
  protein: number | null;
  fat: number | null;
  carbs: number | null;
}

export interface Me {
  userId: number;
  firstName: string | null;
  lang: "en" | "ru";
  langOverride: string | null;
  timeZone: string;
  unit: "g" | "oz";
  trackingMode: "full" | "lite";
  today: string;
  gramsPerOunce: number;
  zones: { id: string; label: string }[];
  texts: Record<string, string>;
}

export interface DayTotal extends Nutrients {
  date: string;
  entries: number;
  incomplete: boolean;
}

export interface Month {
  month: string;
  today: string;
  days: DayTotal[];
}

export interface Entry extends Nutrients {
  id: number;
  meal: "breakfast" | "lunch" | "dinner" | "snack";
  description: string;
  grams: number | null;
  servings: number | null;
  source: string;
  quickAdd: boolean;
}

export interface Day {
  date: string;
  totals: Nutrients & { incomplete: boolean };
  entries: Entry[];
}

export interface Ingredient {
  id: number;
  foodId: number;
  name: string;
  state: string | null;
  grams: number;
  per100: Nutrients;
  values: Nutrients;
}

export interface Version {
  id: number;
  recipeId: number;
  recipeName: string;
  versionNo: number;
  status: "draft" | "cooking" | "ready";
  weightOnly: boolean;
  rawTotalGrams: number | null;
  cookedWeightGrams: number | null;
  cookwareId: number | null;
  grossWeightGrams: number | null;
  tareGrams: number | null;
  totals: Nutrients | null;
  per100Cooked: Nutrients | null;
  ingredients: Ingredient[] | null;
}

export interface Recipes {
  recipes: { id: number; name: string; latest: Version }[];
  draft: Version | null;
}

export interface RecipeDetail {
  id: number;
  name: string;
  archived: boolean;
  versions: Version[];
  draft: Version | null;
}

export interface Food {
  id: number;
  name: string;
  brand: string | null;
  state: string | null;
  basisUnit: string;
  source: string;
  per100: Nutrients;
}

/** A line of the "Add food" search (MiniAppDto.SearchItem). */
export interface SearchItem {
  kind: "food" | "recipe";
  ref: string | null;
  recipeId: number | null;
  name: string;
  brand: string | null;
  state: string | null;
  basisUnit: string;
  source: string | null;
  per100: Nutrients | null;
  lastGrams: number | null;
}

export interface Cookware {
  id: number;
  name: string;
  tareGrams: number;
}

export interface ProductCard {
  found: boolean;
  gtin: string | null;
  ref: string | null;
  name: string | null;
  brand: string | null;
  source: string | null;
  confidence: number;
  basisUnit: string | null;
  per100: Nutrients | null;
  serving: { size: number; unit: string; description: string | null; perServing: Nutrients } | null;
  packageSize: number | null;
  attribution: string | null;
}
