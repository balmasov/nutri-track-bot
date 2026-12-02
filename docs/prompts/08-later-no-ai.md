# Prompt 08 — Later features without AI (run one section per session)

> Prerequisites: prompts 01–05 merged. Read `docs/prompts/00-conventions.md` first. **Implement only the section named in the session request** (e.g. "Do prompt 08, section C"). Each section is independent.

## Section A — Inline-mode food search
- Enable inline mode (BotFather `/setinline`, document it in README).
- `answerInlineQuery`: typing `@<bot> rice cooked` in any chat returns up to 10 foods (generic + the user's own recipes) as article results with kcal/protein/fat/carbs per 100 g; selecting one posts a short nutrition card. Cache results briefly (`cache_time`, `is_personal = true` because user recipes are included).
- Debounce: ignore queries shorter than 2 characters.

## Section B — Data export (free forever)
- `/export` → choose period (last 30 days / this year / all) and format (CSV / XLSX) → file sent with `sendDocument`.
- Contents: diary entries (date, meal, item, grams, kcal, protein, fat, carbs, source), recipes with versions and ingredients, user products.
- Use Apache Commons CSV and Apache POI. Stream rows for large histories; cap file size and split if needed.
- Include an attribution line for Open Food Facts–derived rows (ODbL) and note FDC is public domain.

## Section C — Mini App companion
- A Telegram Mini App served by the Spring Boot app (static SPA under `/app`, HTTPS required in production; document the reverse-proxy setup, e.g. Caddy in Docker Compose).
- Validate `initData` on every API call (HMAC with the bot token, check `auth_date` freshness).
- Screens: diary calendar with daily charts; recipe editor (ingredients table, cooked weight, versions); live barcode scanner using a WASM decoder (`zxing-wasm` or `zbar-wasm`) with **photo upload fallback**; settings.
- Chat flows remain the primary path; the Mini App must never be required for any core action.
- Test on Telegram iOS, Android and Desktop; list any client where the camera does not work in the README.

## Section D — Telegram Stars monetization (only if the owner decides to charge)
- Only AI features (prompts 09–11) may be paid. Logging, barcode, recipes, export stay free.
- Implement Stars (`XTR`) invoices: `sendInvoice` with empty provider token, `pre_checkout_query` handling, `successful_payment` → grant entitlement (e.g. monthly AI quota). Refunds via `refundStarPayment`.
- `entitlement(user_id, kind, valid_until, quota_remaining)`; feature flags read it.
- Clear pricing message, no dark patterns, cancel/refund instructions in `/help`.
