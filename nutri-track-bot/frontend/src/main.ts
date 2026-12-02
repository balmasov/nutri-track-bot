import "./style.css";
import { api, ApiError, type Me } from "./api";
import { clear, h, navigate, session, t } from "./app";
import { initData, setBack, webApp } from "./telegram";
import { renderDiary } from "./views/diary";
import { renderRecipes } from "./views/recipes";
import { renderScanner, stopScanner } from "./views/scanner";
import { renderSettings } from "./views/settings";

const root = document.getElementById("app")!;
const tabs = document.getElementById("tabs")!;

const TABS = [
  { route: "diary", icon: "📅" },
  { route: "recipes", icon: "🍲" },
  { route: "scan", icon: "▦" },
  { route: "settings", icon: "⚙" },
] as const;

function route(): string[] {
  const hash = location.hash.replace(/^#\/?/, "");
  return hash ? hash.split("/") : ["diary"];
}


function renderTabs(active: string): void {
  clear(
    tabs,
    ...TABS.map((tab) =>
      h(
        "button",
        { class: tab.route === active ? "tab active" : "tab", "data-route": tab.route, onclick: () => navigate(tab.route) },
        h("span", { class: "tab-icon", "aria-hidden": "true" }, tab.icon),
        h("span", {}, t(`tab_${tab.route}`)),
      ),
    ),
  );
  tabs.hidden = false;
}

function render(): void {
  const [screen, ...rest] = route();
  stopScanner();
  setBack(null);
  const view = h("main", { class: "view" });
  clear(root, view);
  renderTabs(screen);
  switch (screen) {
    case "recipes":
      renderRecipes(view, rest);
      break;
    case "scan":
      renderScanner(view);
      break;
    case "settings":
      renderSettings(view, (me: Me) => {
        session.me = me;
        document.documentElement.lang = me.lang;
        renderTabs(screen);
      });
      break;
    default:
      renderDiary(view, rest);
  }
}

function fatal(message: string): void {
  tabs.hidden = true;
  clear(root, h("main", { class: "view" }, h("p", { class: "notice" }, message)));
}

async function start(): Promise<void> {
  const app = webApp();
  app?.ready();
  app?.expand();
  if (!initData()) {
    // Opened outside Telegram: there is no signed user, so nothing can be shown.
    fatal("Open this app from the bot in Telegram. / Откройте приложение из бота в Telegram.");
    return;
  }
  try {
    session.me = await api.get<Me>("/me");
  } catch (e) {
    fatal(
      e instanceof ApiError && e.status === 401
        ? "Session expired: close and reopen the app. / Сессия устарела: закройте и откройте приложение снова."
        : "Could not connect. Try again later. / Нет связи. Попробуйте позже.",
    );
    return;
  }
  document.documentElement.lang = session.me.lang;
  window.addEventListener("hashchange", render);
  render();
}

void start();
