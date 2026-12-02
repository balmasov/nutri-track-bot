import { api, type Me } from "../api";
import { clear, h, session, showError, t } from "../app";
import { haptic } from "../telegram";

/** Language, time zone, units and tracking mode: the same settings as /settings in the chat. */
export function renderSettings(view: HTMLElement, onSaved: (me: Me) => void): void {
  const me = session.me;
  const choice = (name: string, options: [string, string][], current: string | null) =>
    h("div", { class: "segmented", role: "radiogroup" }, ...options.map(([value, label]) =>
      h("label", {}, h("input", { type: "radio", name, value, checked: value === current }), h("span", {}, label))));

  const zones = me.zones.some((z) => z.id === me.timeZone) ? me.zones : [...me.zones, { id: me.timeZone, label: me.timeZone }];
  const zone = h("select", { name: "timeZone", "aria-label": t("settings_timezone") },
    ...zones.map((z) => h("option", { value: z.id, selected: z.id === me.timeZone }, z.label)));
  const otherZone = h("input", { type: "text", name: "otherZone", placeholder: "Europe/Berlin", "aria-label": t("settings_timezone_other") });

  const form = h("form", { class: "settings", onsubmit: (e: Event) => { e.preventDefault(); void save(); } },
    h("h2", {}, t("tab_settings")),
    h("h3", {}, t("settings_language")),
    choice("lang", [["en", t("lang_en")], ["ru", t("lang_ru")]], me.langOverride ?? me.lang),
    h("h3", {}, t("settings_timezone")), zone,
    h("label", { class: "small muted" }, t("settings_timezone_other")), otherZone,
    h("h3", {}, t("settings_units")),
    choice("unit", [["g", t("unit_g")], ["oz", t("unit_oz")]], me.unit),
    h("h3", {}, t("settings_tracking")),
    choice("trackingMode", [["full", t("mode_full")], ["lite", t("mode_lite")]], me.trackingMode),
    h("button", { type: "submit", class: "primary wide" }, t("save")),
    h("p", { class: "muted small" }, t("chat_primary")));
  clear(view, form);

  async function save(): Promise<void> {
    const value = (name: string) => (form.querySelector(`input[name=${name}]:checked`) as HTMLInputElement | null)?.value;
    try {
      const updated = await api.put<Me>("/settings", {
        lang: value("lang"),
        timeZone: otherZone.value.trim() || zone.value,
        unit: value("unit"),
        trackingMode: value("trackingMode"),
      });
      haptic("success");
      onSaved(updated);
      renderSettings(view, onSaved);
      const saved = h("p", { class: "notice", role: "status" }, t("saved"));
      view.querySelector("form")?.prepend(saved);
    } catch (e) {
      showError(e);
    }
  }
}
