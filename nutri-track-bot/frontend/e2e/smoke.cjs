// Smoke test of the Mini App in Chromium against a running app, with a stubbed Telegram.WebApp.
//
//   APP_URL=http://localhost:8080 BOT_TOKEN=<the app's BOT_TOKEN> npm run smoke
//
// Needs Playwright with Chromium (resolved locally or from the global node_modules; not a dependency of the
// build). The database should contain the FDC fixtures (buckwheat) and the Open Food Facts rows 70000000031 and
// 41143051603 (see README "Mini App" → "Smoke test"). Screenshots go to SCREENSHOT_DIR (default e2e/screenshots).
// The live camera is Chromium's fake device playing an MJPEG made of a barcode fixture photo, so the zxing-wasm
// decoder runs for real.
const crypto = require("node:crypto");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { execSync } = require("node:child_process");

function playwright() {
  try {
    return require("playwright");
  } catch {
    return require(path.join(execSync("npm root -g").toString().trim(), "playwright"));
  }
}

const APP_URL = (process.env.APP_URL || "http://localhost:8080").replace(/\/$/, "");
const TOKEN = process.env.BOT_TOKEN;
const SHOTS = process.env.SCREENSHOT_DIR || path.join(__dirname, "screenshots");
const FIXTURES = process.env.FIXTURE_DIR || path.join(__dirname, "../../src/test/resources/barcodes");
if (!TOKEN) {
  console.error("Set BOT_TOKEN to the token the app runs with.");
  process.exit(2);
}

/** initData as Telegram builds it: URL-encoded fields + hash = HMAC(HMAC("WebAppData", token), data_check_string). */
function initData(token, userId, languageCode, authDate = Math.floor(Date.now() / 1000)) {
  const fields = {
    query_id: "AAHsmoke",
    user: JSON.stringify({ id: userId, first_name: "Smoke", username: "smoke_test", language_code: languageCode }),
    auth_date: String(authDate),
  };
  const check = Object.keys(fields).sort().map((k) => `${k}=${fields[k]}`).join("\n");
  const secret = crypto.createHmac("sha256", "WebAppData").update(token).digest();
  const hash = crypto.createHmac("sha256", secret).update(check).digest("hex");
  return new URLSearchParams({ ...fields, hash }).toString();
}

/** Replaces telegram-web-app.js: the API surface the app uses, a dark theme, popups auto-confirmed. */
function telegramStub(data) {
  return `
    (function () {
      var root = document.documentElement.style;
      var theme = { "bg-color": "#18222d", "secondary-bg-color": "#131415", "text-color": "#ffffff",
        "hint-color": "#b1c3d5", "link-color": "#62bcf9", "button-color": "#2ea6ff", "button-text-color": "#ffffff",
        "section-bg-color": "#18222d", "destructive-text-color": "#ef5b5b" };
      Object.keys(theme).forEach(function (k) { root.setProperty("--tg-theme-" + k, theme[k]); });
      window.__alerts = [];
      window.Telegram = { WebApp: {
        initData: ${JSON.stringify(data)}, initDataUnsafe: {}, colorScheme: "dark", platform: "tdesktop", version: "8.0",
        ready: function () { window.__ready = true; }, expand: function () {}, close: function () {},
        isVersionAtLeast: function () { return true; },
        showAlert: function (m, cb) { window.__alerts.push(m); if (cb) cb(); },
        showConfirm: function (m, cb) { window.__alerts.push(m); cb(true); },
        onEvent: function () {},
        BackButton: { show: function () { window.__back = true; }, hide: function () { window.__back = false; },
          onClick: function (cb) { window.__backHandler = cb; }, offClick: function () {} },
        HapticFeedback: { notificationOccurred: function () {} }
      } };
    })();`;
}

let failures = 0;
function check(condition, message) {
  console.log(`${condition ? "ok  " : "FAIL"} ${message}`);
  if (!condition) failures++;
}

async function openApp(browser, data, options = {}) {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, ...options });
  if (options.permissions === undefined) await context.grantPermissions(["camera"], { origin: APP_URL });
  await context.route("https://telegram.org/js/telegram-web-app.js", (route) =>
    route.fulfill({ contentType: "application/javascript", body: telegramStub(data) }));
  const page = await context.newPage();
  const errors = [];
  page.on("pageerror", (e) => errors.push(String(e)));
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()); });
  await page.goto(`${APP_URL}/app/`);
  return { context, page, errors };
}

async function main() {
  fs.mkdirSync(SHOTS, { recursive: true });
  // Fake camera: an MJPEG of the UPC-A fixture photo (041143051603).
  const frame = fs.readFileSync(path.join(FIXTURES, "upca-sharp.jpg"));
  const mjpeg = path.join(os.tmpdir(), "miniapp-smoke-camera.mjpeg");
  fs.writeFileSync(mjpeg, Buffer.concat(Array(30).fill(frame)));
  const { chromium } = playwright();
  const browser = await chromium.launch({
    args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream", `--use-file-for-fake-video-capture=${mjpeg}`],
  });
  const user = 900000000 + Math.floor(Math.random() * 1000000);
  try {
    // 1. Outside Telegram / bad signature.
    {
      const { context, page } = await openApp(browser, initData("1:wrong-token", user, "en"));
      await page.waitForSelector(".notice");
      check((await page.textContent(".notice")).includes("Session expired"), "initData signed with another token is refused");
      await context.close();
    }

    const { context, page, errors } = await openApp(browser, initData(TOKEN, user, "en"));
    // 2. Diary (empty) with theme colors.
    await page.waitForSelector(".calendar .day");
    check(await page.evaluate(() => window.__ready === true), "Telegram.WebApp.ready() called");
    check((await page.locator(".tab").allTextContents()).join("|").includes("Diary"), "tab bar in English");
    check((await page.locator(".calendar .day").count()) >= 28, "month calendar rendered");
    const bg = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
    check(bg === "rgb(19, 20, 21)", `Telegram theme applied (body ${bg})`);

    // 3. Scan: typed digits → OFF product with attribution → log 1 serving.
    await page.click(".tab[data-route=scan]");
    await page.fill("input[inputmode=numeric]", "0070000000031");
    await page.click("button:text-is('Look up')");
    await page.waitForSelector("[data-testid=product]");
    const card = await page.textContent("[data-testid=product]");
    check(card.includes("Test oat bites") && card.includes("Open Food Facts (ODbL)"), "OFF product card with ODbL attribution");
    await page.screenshot({ path: path.join(SHOTS, "scan-product.png") });
    await page.click("button:text-is('Log 1 serving')");
    await page.waitForSelector("text=Logged.");
    check(true, "logged 1 serving from the scanner");

    // 4. Photo fallback: upload → server decoder.
    await page.setInputFiles("input[type=file]", path.join(FIXTURES, "upca-sharp.jpg"));
    await page.waitForSelector("[data-testid=product] >> text=Golden raisins (smoke)", { timeout: 20000 });
    check(true, "photo upload decoded on the server (041143051603)");

    // 5. Live camera with the WASM decoder.
    await page.click("button:text-is('Start camera')");
    await page.waitForSelector("[data-testid=product]", { state: "detached" }); // the previous card is cleared
    try {
      await page.waitForSelector("[data-testid=product] >> text=Golden raisins (smoke)", { timeout: 20000 });
      check(await page.locator("video.camera").isHidden(), "live scan found the barcode with zxing-wasm and stopped the camera");
    } catch {
      check(false, "live scan with zxing-wasm");
    }
    await page.screenshot({ path: path.join(SHOTS, "scan-live.png") });

    // 6. Diary shows today's entry, chart and totals.
    await page.click(".tab[data-route=diary]");
    await page.waitForSelector("[data-testid=day-totals]");
    check((await page.textContent("[data-testid=day-totals]")).includes("120 kcal"), "day totals: 120 kcal");
    check((await page.locator(".chart path.bar").count()) === 1, "chart has one bar");
    await page.screenshot({ path: path.join(SHOTS, "diary.png"), fullPage: true });

    // 7. Recipes: new recipe → add buckwheat → cook → ready; edit → version 2.
    await page.click(".tab[data-route=recipes]");
    await page.fill("input[maxlength='64']", "Smoke buckwheat");
    await page.click("button:text-is('Create')");
    await page.waitForSelector("[data-testid=draft]");
    await page.fill("input[type=search]", "buckwheat");
    await page.waitForSelector(".results form.food");
    await page.locator(".results form.food input").first().fill("150");
    await page.locator(".results form.food button").first().click();
    await page.waitForSelector("table.ingredients tbody tr");
    const weight = page.locator("[data-testid=draft] input[aria-label='Cooked weight']");
    await weight.fill("450");
    await page.screenshot({ path: path.join(SHOTS, "recipe-draft.png"), fullPage: true });
    await page.click("button:text-is('Done')");
    await page.waitForSelector("details.version");
    check((await page.locator("details.version").count()) === 1, "recipe version 1 ready");
    await page.click("button:text-is('Edit (creates a new version)')");
    await page.waitForSelector("[data-testid=draft] table.ingredients input.amount");
    const amount = page.locator("[data-testid=draft] table.ingredients input.amount").first();
    check((await amount.inputValue()) === "150", "draft version 2 copied the ingredients");
    await amount.fill("200");
    await amount.dispatchEvent("change");
    await page.waitForTimeout(500);
    await page.locator("[data-testid=draft] input[aria-label='Cooked weight']").fill("600");
    await page.click("button:text-is('Done')");
    await page.waitForFunction(() => document.querySelectorAll("details.version").length === 2);
    await page.locator("details.version[data-version='1'] summary").click();
    await page.waitForSelector("details.version[data-version='1'] table.ingredients");
    check((await page.textContent("details.version[data-version='1'] table.ingredients")).includes("150 g"),
      "version 1 unchanged (150 g)");
    await page.screenshot({ path: path.join(SHOTS, "recipe-versions.png"), fullPage: true });

    // 8. Settings: Russian + ounces.
    await page.click(".tab[data-route=settings]");
    await page.click("text=Русский");
    await page.click(".segmented >> text=oz");
    await page.click("button[type=submit]");
    await page.waitForSelector("text=Сохранено.");
    check((await page.locator(".tab").allTextContents()).join("|").includes("Дневник"), "UI switched to Russian");
    await page.screenshot({ path: path.join(SHOTS, "settings-ru.png") });
    await page.click(".tab[data-route=recipes]");
    await page.locator(".list-item").first().click();
    await page.locator("details.version[data-version='2'] summary").click();
    await page.waitForSelector("details.version[data-version='2'] table.ingredients");
    check((await page.textContent("details.version[data-version='2'] table.ingredients")).includes("7,1 oz"),
      "amounts shown in ounces (200 g = 7,1 oz)");

    check(errors.length === 0, `no page errors ${errors.length ? JSON.stringify(errors) : ""}`);
    await context.close();
  } catch (e) {
    for (const ctx of browser.contexts()) for (const p of ctx.pages()) await p.screenshot({ path: path.join(SHOTS, "failure.png"), fullPage: true });
    throw e;
  } finally {
    await browser.close();
  }
  console.log(failures ? `${failures} check(s) failed` : "all smoke checks passed");
  process.exit(failures ? 1 : 0);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
