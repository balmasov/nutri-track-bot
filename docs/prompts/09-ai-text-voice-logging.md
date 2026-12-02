# Prompt 09 — AI foundation: free-text logging, voice logging, conversational correction

> Prerequisites: prompts 01–04 merged. Read `docs/prompts/00-conventions.md` first (especially "AI rules").

## Goal
Let users log meals by writing or speaking naturally ("2 eggs, 30 g cheddar and a slice of toast", "гречка с курицей 250 и кофе с молоком"), and correct drafts conversationally ("no, it was 200 g"). **The LLM only parses; numbers come from the database** (prompt-02 foods, the user's own products and prompt-04 recipes).

## Architecture

### 1. AI module
- Package `ai` with a single `ClaudeClient` wrapper around the official Anthropic Java SDK (`com.anthropic:anthropic-java`, client via `AnthropicOkHttpClient.fromEnv()`, key from `ANTHROPIC_API_KEY`). Before writing SDK code, read the Claude API skill / official Java SDK docs; do not guess class or method names.
- Config: `ai.enabled` (default false), `ai.model` (default `claude-opus-5-5`), `ai.effort` (start at `low` for parsing; tune after the eval), per-user daily request quota, global monthly budget guard.
- Use **structured outputs** (`outputConfig(Class)` with Java records, or a JSON schema) for every parse. Check `stop_reason` before reading content; handle `refusal` and `max_tokens` explicitly with a friendly fallback ("I couldn't parse that — try 'food amount'").
- For `claude-opus-5-5`, enable the server-side refusal fallback (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`) as recommended by the SDK docs — verify the exact Java builder calls in the SDK examples.
- Do not send assistant prefill (unsupported on current models). Do not set `temperature`/`top_p`.
- Prompt caching: keep the system prompt and tool/schema definitions byte-stable and first; put per-request content last.
- Log every AI call (`ai_call(id, user_id, feature, model, input_tokens, output_tokens, cache_read_tokens, latency_ms, stop_reason, created_at)`), no message content in logs by default.

### 2. Parse schema
```
ParsedMeal { items: [ { name: string, lang: "en"|"ru",
  amount: number|null, unit: "g"|"oz"|"ml"|"fl_oz"|"piece"|"cup"|"tbsp"|"tsp"|"slice"|"serving"|null,
  state: "raw"|"dry"|"cooked"|"unknown", cooking_method: string|null,
  brand: string|null, matches_user_recipe: string|null, confidence: "high"|"medium"|"low" } ],
  meal: "breakfast"|"lunch"|"dinner"|"snack"|null,
  notes_for_user: string|null }
```
- The system prompt gives the model the user's recipe names and the 30 most recent foods (names only) so it can map "my buckwheat with chicken" to the user's recipe. Keep this block after the stable part for caching.

### 3. Resolution (deterministic code, not the model)
For each parsed item:
1. user's recipes (exact/fuzzy name) → 2. user's products → 3. `FoodSearchService` generic foods (respecting `state`) → 4. branded if a brand is given.
- Amount conversion: g/oz/ml directly; `piece/cup/tbsp/slice/serving` via `food_portion` or branded serving; if no portion is known, ask.
- If nothing matches: create a flagged `ai_estimate` item **only** after asking the model for an estimate in a separate structured call, and show it with a ⚠️ marker. Never auto-log estimates.
- Result: a **draft card** listing items with grams and kcal, each with buttons (change match / ± grams / remove), plus "add oil/butter/sauce?" quick buttons and ✅ Log all.

### 4. Conversational correction
- While a draft is open, any text/voice reply is treated as a correction: send the current draft (as JSON) + the user's correction to the model with a `DraftPatch` schema (`set_amount`, `replace_item`, `remove_item`, `add_item`, `set_meal`), apply the patch in code, re-resolve changed items, re-render the card.
- Also works on the last logged entry for 5 minutes ("actually it was 200 g").

### 5. Voice logging
- Claude does not transcribe audio. Add a `SpeechToText` interface with one implementation that calls an **OpenAI-compatible `/v1/audio/transcriptions` endpoint** configured by `stt.base-url`, `stt.model`, `stt.api-key`. This works both with a hosted provider and with a self-hosted Whisper server (e.g. a faster-whisper container added to Docker Compose under an optional profile). The owner chooses in config; document both options and their privacy trade-off in the README.
- Flow: voice message → download OGG/Opus via `getFile` → transcribe (language hint from profile) → show the transcript in the draft card → same pipeline as text.
- Cap voice length (e.g. 60 s) and per-user daily minutes.

### 6. Routing
- Free text that the prompt-03 regex parser handles confidently stays on the non-AI path (cheaper, instant). Only multi-item or unparseable text goes to AI (when `ai.enabled`).

### 7. Evaluation before enabling
- Build `src/test/resources/ai-eval/meals.jsonl` with 60–100 realistic meal descriptions in English and Russian (US foods, home recipes, brands, oz/cups), each with expected items, matched foods and grams. Include the owner's own recipes.
- An opt-in eval runner (`mvn -Pai-eval verify`, needs `ANTHROPIC_API_KEY`, never in CI by default) reports item recall/precision, amount error, kcal error vs expected, cost and latency per model/effort. Use it to choose `ai.model` and `ai.effort`; record the results in `docs/ai/eval-results.md`.

## Safety
- Follow the AI rules in conventions. The parser prompt must not give dietary advice; it only extracts.
- If the input expresses intent to purge or severely restrict, do not parse it as a meal; respond with neutral, supportive wording.

## Tests
- Unit: resolution logic with a stubbed `ClaudeClient` (fixtures of model JSON), patch application, routing decision, quota/budget guards, refusal and max_tokens handling.
- Integration: text → draft → correction → log, with the AI client stubbed; voice with the STT client stubbed.

## Acceptance criteria
- With AI enabled, "2 eggs, 30g cheddar, slice of whole wheat toast" produces a correct 3-item draft whose numbers come from the DB.
- "no, 2 slices" updates the draft correctly.
- With `ai.enabled=false` the bot works exactly as before.
- Eval results documented; cost per parsed meal reported.
