# Prompt 05 — Barcode scanning from a photo

> Prerequisites: prompts 01–03 merged (04 recommended). Read `docs/prompts/00-conventions.md` first.

## Goal
The user sends a photo of a product barcode (or types the digits), the bot finds the product and logs it in ≤ 2 taps. Unknown products can be added once from the label and are remembered. **Never paywall this.**

## Why this design
- Telegram's native `showScanQrPopup` is documented for QR codes only; live camera scanning inside Mini Apps is unreliable (Android camera-input bug, `BarcodeDetector` disabled on iOS WebKit). Server-side decoding of a photo works on every client. A Mini App live scanner is a later, optional add-on (prompt 08).

## Requirements

### 1. Decoding
- Download the largest photo size via `getFile`; also accept images sent as documents.
- Decode with ZXing (`com.google.zxing:core` + `javase`): `MultiFormatReader` with hints `TRY_HARDER`, `POSSIBLE_FORMATS = EAN_13, EAN_8, UPC_A, UPC_E`. If decoding fails, retry on rotated (90/180/270) and grayscale/contrast-enhanced variants, and on a center crop.
- Normalize to GTIN (UPC-E → UPC-A expansion, UPC-A ↔ EAN-13 with leading zero) using the prompt-02 normalizer.
- If no barcode is found: reply with a tip ("move closer, barcode horizontal, good light") and a "type the digits" button.
- Process images in memory; do not persist user photos.

### 2. Lookup
- Order: `food_barcode` (FDC Branded) → user-added products (section 3) → `off_product` → last-resort live OFF single-product call (rate-limited, cached). Reuse the prompt-02 lookup.
- Show the product card: name, brand, per serving (label values) and per 100 g, source and confidence; OFF results show ODbL attribution and a "lower confidence" tag.
- Buttons: **1 serving**, **½ serving**, **2 servings**, **enter grams/oz**, **whole package** (if package size is known) → creates a prompt-03 diary draft → ✅.
- Barcodes are remembered in Recent like any food.

### 3. Unknown product
- "Not found — add it from the label?" → guided entry: name, serving size (g/ml/oz), kcal, protein, fat, carbs **per serving as printed on the US Nutrition Facts label** (also accept per 100 g).
- Validate with an Atwater check: |4P + 4C + 9F − kcal| ≤ max(15% of kcal, 20 kcal); if it fails, ask the user to double-check before saving (allow saving anyway with a "user-confirmed" flag).
- Save as `food(source = user, confidence = user)` + `food_barcode` link **scoped to the user** (`food_barcode_user(user_id, gtin, food_id)`); other users don't see it.
- Leave an extension point (interface, disabled) to contribute new products to Open Food Facts later; do not implement the upload now.

## Tests
- Unit: GTIN normalization incl. UPC-E expansion; Atwater check; image decoding on committed fixture photos (sharp, rotated, blurry-but-decodable, no barcode).
- Integration: photo → found in Branded → log 1 serving; photo → not found → add from label → second scan finds the user's product.

## Acceptance criteria
- A typical phone photo of a US grocery barcode is decoded and logged in ≤ 2 taps after the photo.
- Typing `012345678905` or the EAN-13 form finds the same product.
- Unknown products can be added once and are found on the next scan by the same user.
