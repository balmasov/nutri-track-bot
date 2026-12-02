// The subset of Telegram.WebApp (https://core.telegram.org/bots/webapps) this app uses.
export interface TelegramWebApp {
  initData: string;
  initDataUnsafe: { user?: { id: number; first_name?: string; language_code?: string } };
  colorScheme: "light" | "dark";
  platform: string;
  version: string;
  ready(): void;
  expand(): void;
  close(): void;
  isVersionAtLeast(version: string): boolean;
  showAlert(message: string, callback?: () => void): void;
  showConfirm(message: string, callback: (ok: boolean) => void): void;
  onEvent(event: string, handler: () => void): void;
  BackButton: { show(): void; hide(): void; onClick(cb: () => void): void; offClick(cb: () => void): void };
  HapticFeedback?: { notificationOccurred(type: "error" | "success" | "warning"): void };
}

declare global {
  interface Window {
    Telegram?: { WebApp?: TelegramWebApp };
  }
}

export function webApp(): TelegramWebApp | undefined {
  return window.Telegram?.WebApp;
}

/** initData is empty when the page is opened outside Telegram (e.g. in a normal browser). */
export function initData(): string {
  return webApp()?.initData ?? "";
}

function supports(version: string): boolean {
  const app = webApp();
  return !!app && typeof app.isVersionAtLeast === "function" && app.isVersionAtLeast(version);
}

/** Telegram popups exist from Bot API 6.2; older clients and plain browsers fall back to window dialogs. */
export function alert(message: string): void {
  const app = webApp();
  if (app && supports("6.2")) app.showAlert(message);
  else window.alert(message);
}

export function confirm(message: string): Promise<boolean> {
  const app = webApp();
  if (app && supports("6.2")) return new Promise((resolve) => app.showConfirm(message, resolve));
  return Promise.resolve(window.confirm(message));
}

export function haptic(type: "error" | "success" | "warning"): void {
  if (supports("6.1")) webApp()?.HapticFeedback?.notificationOccurred(type);
}

let backHandler: (() => void) | null = null;

/** Telegram's back button (6.1+) for nested screens; null hides it. */
export function setBack(handler: (() => void) | null): void {
  const app = webApp();
  if (!app || !supports("6.1")) return;
  if (backHandler) app.BackButton.offClick(backHandler);
  backHandler = handler;
  if (handler) {
    app.BackButton.onClick(handler);
    app.BackButton.show();
  } else {
    app.BackButton.hide();
  }
}
