import { api, type Day, type DayTotal, type Month } from "../api";
import { amount, clear, h, loading, num, nutrients, session, showError, t } from "../app";
import { confirm, haptic } from "../telegram";
import { renderAddFood } from "./addfood";

const MEALS = ["breakfast", "lunch", "dinner", "snack"] as const;
const SVG = "http://www.w3.org/2000/svg";

/** "2026-12" ± n months. */
function shiftMonth(month: string, delta: number): string {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(Date.UTC(y, m - 1 + delta, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, "0")}`;
}

function daysIn(month: string): number {
  const [y, m] = month.split("-").map(Number);
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

function iso(month: string, day: number): string {
  return `${month}-${String(day).padStart(2, "0")}`;
}

function monthTitle(month: string): string {
  const [y, m] = month.split("-").map(Number);
  return new Intl.DateTimeFormat(session.me.lang, { month: "long", year: "numeric", timeZone: "UTC" })
    .format(new Date(Date.UTC(y, m - 1, 1)));
}

function dayTitle(date: string): string {
  const [y, m, d] = date.split("-").map(Number);
  return new Intl.DateTimeFormat(session.me.lang, { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" })
    .format(new Date(Date.UTC(y, m - 1, d)));
}

/** US users: weeks start on Sunday; Russian: on Monday. */
function weekStart(): number {
  return session.me.lang === "ru" ? 1 : 0;
}

/** Route: #/diary[/<YYYY-MM-DD>] — the month of the date (default today) with that day selected. */
export function renderDiary(view: HTMLElement, rest: string[]): void {
  const selected = /^\d{4}-\d{2}-\d{2}$/.test(rest[0] ?? "") ? rest[0] : session.me.today;
  const state = { month: selected.slice(0, 7), selected };
  const header = h("div", { class: "row between" });
  const calendar = h("div", { class: "calendar" });
  const chart = h("div", { class: "chart" });
  const detail = h("section", { class: "card" });
  const adder = h("section", { class: "card add-food", "data-testid": "add-food" });
  adder.hidden = true;
  clear(view, header, calendar, adder, detail, chart);

  async function loadMonth(): Promise<void> {
    clear(header,
      h("button", { class: "icon", "aria-label": t("prev_month"), onclick: () => { state.month = shiftMonth(state.month, -1); void loadMonth(); } }, "‹"),
      h("h2", { class: "month-title" }, monthTitle(state.month)),
      h("button", { class: "icon", "aria-label": t("next_month"), onclick: () => { state.month = shiftMonth(state.month, 1); void loadMonth(); } }, "›"));
    clear(calendar, loading());
    clear(chart);
    try {
      const month = await api.get<Month>(`/diary/month?month=${state.month}`);
      drawCalendar(month);
      drawChart(month);
    } catch (e) {
      clear(calendar);
      showError(e);
    }
  }

  function select(date: string): void {
    if (state.selected !== date) closeAdder(false);
    state.selected = date;
    calendar.querySelectorAll(".day").forEach((el) => el.classList.toggle("selected", el.getAttribute("data-date") === date));
    chart.querySelectorAll("path.bar").forEach((el) => el.classList.toggle("selected", el.getAttribute("data-date") === date));
    void loadDay();
  }

  function drawCalendar(month: Month): void {
    const byDate = new Map(month.days.map((d) => [d.date, d]));
    const [y, m] = state.month.split("-").map(Number);
    const first = new Date(Date.UTC(y, m - 1, 1)).getUTCDay();
    const offset = (first - weekStart() + 7) % 7;
    const weekdayFormat = new Intl.DateTimeFormat(session.me.lang, { weekday: "narrow", timeZone: "UTC" });
    const cells: HTMLElement[] = [];
    for (let i = 0; i < 7; i++) {
      // 2023-01-01 was a Sunday.
      cells.push(h("div", { class: "weekday" }, weekdayFormat.format(new Date(Date.UTC(2023, 0, 1 + ((weekStart() + i) % 7))))));
    }
    for (let i = 0; i < offset; i++) cells.push(h("div", { class: "blank" }));
    for (let d = 1; d <= daysIn(state.month); d++) {
      const date = iso(state.month, d);
      const total = byDate.get(date);
      const classes = ["day"];
      if (total) classes.push("logged");
      if (date === month.today) classes.push("today");
      if (date === state.selected) classes.push("selected");
      if (date > month.today) classes.push("future");
      cells.push(h("button", { class: classes.join(" "), "data-date": date, onclick: () => select(date) },
        h("span", { class: "day-no" }, String(d)),
        h("span", { class: "day-kcal" }, total ? num(total.kcal) : "")));
    }
    clear(calendar, ...cells);
  }

  /** Daily kcal of the month: one series (no legend; the title names it), thin bars, tap = select the day. */
  function drawChart(month: Month): void {
    const days = daysIn(state.month);
    const byDate = new Map<string, DayTotal>(month.days.map((d) => [d.date, d]));
    const max = Math.max(0, ...month.days.map((d) => d.kcal ?? 0));
    if (max === 0) {
      clear(chart, h("p", { class: "muted small" }, t("chart_empty")));
      return;
    }
    const width = 320, height = 120, top = 14, bottom = 16, left = 4, right = 4;
    const step = (width - left - right) / days;
    const barWidth = Math.max(2, step - 2); // 2px surface gap between bars
    const scale = (height - top - bottom) / max;
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", `0 0 ${width} ${height}`);
    svg.setAttribute("role", "img");
    svg.setAttribute("aria-label", t("chart_title"));
    const baseline = document.createElementNS(SVG, "line");
    baseline.setAttribute("x1", String(left));
    baseline.setAttribute("x2", String(width - right));
    baseline.setAttribute("y1", String(height - bottom));
    baseline.setAttribute("y2", String(height - bottom));
    baseline.setAttribute("class", "axis");
    svg.append(baseline);
    const maxLabel = document.createElementNS(SVG, "text");
    maxLabel.setAttribute("x", String(left));
    maxLabel.setAttribute("y", "10");
    maxLabel.setAttribute("class", "axis-label");
    maxLabel.textContent = `${num(max)} ${t("kcal")}`;
    svg.append(maxLabel);
    for (let d = 1; d <= days; d++) {
      const date = iso(state.month, d);
      const total = byDate.get(date);
      const x = left + (d - 1) * step + (step - barWidth) / 2;
      if (d === 1 || d % 5 === 0) {
        const label = document.createElementNS(SVG, "text");
        label.setAttribute("x", String(x + barWidth / 2));
        label.setAttribute("y", String(height - 4));
        label.setAttribute("text-anchor", "middle");
        label.setAttribute("class", "axis-label");
        label.textContent = String(d);
        svg.append(label);
      }
      if (!total || !total.kcal) continue;
      const barHeight = Math.max(2, total.kcal * scale);
      // Hit target: the whole column, larger than the bar.
      const hit = document.createElementNS(SVG, "rect");
      hit.setAttribute("x", String(left + (d - 1) * step));
      hit.setAttribute("y", String(top));
      hit.setAttribute("width", String(step));
      hit.setAttribute("height", String(height - top - bottom));
      hit.setAttribute("class", "hit");
      hit.addEventListener("click", () => select(date));
      const bar = document.createElementNS(SVG, "path");
      const y0 = height - bottom;
      const r = Math.min(2, barWidth / 2, barHeight);
      // Rounded data end (top), square at the baseline.
      bar.setAttribute("d", `M${x},${y0} V${y0 - barHeight + r} Q${x},${y0 - barHeight} ${x + r},${y0 - barHeight}`
        + ` H${x + barWidth - r} Q${x + barWidth},${y0 - barHeight} ${x + barWidth},${y0 - barHeight + r} V${y0} Z`);
      bar.setAttribute("class", date === state.selected ? "bar selected" : "bar");
      bar.setAttribute("data-date", date);
      const title = document.createElementNS(SVG, "title");
      title.textContent = `${dayTitle(date)}: ${num(total.kcal)} ${t("kcal")}`;
      hit.append(title);
      svg.append(bar, hit);
    }
    clear(chart, h("h3", { class: "small muted" }, t("chart_title")), svg);
  }

  async function loadDay(): Promise<void> {
    clear(detail, loading());
    try {
      const day = await api.get<Day>(`/diary/day?date=${state.selected}`);
      drawDay(day);
    } catch (e) {
      clear(detail);
      showError(e);
    }
  }

  function openAdder(): void {
    const date = state.selected;
    adder.hidden = false;
    renderAddFood(adder, date, dayTitle(date), date === session.me.today, async () => {
      await loadMonth();
      await loadDay();
    }, () => closeAdder());
    adder.scrollIntoView({ behavior: "smooth", block: "start" });
    void loadDay();
  }

  function closeAdder(reload = true): void {
    if (adder.hidden) return;
    adder.hidden = true;
    clear(adder);
    if (reload) void loadDay();
  }

  function drawDay(day: Day): void {
    const canAdd = day.date <= session.me.today && adder.hidden;
    const parts: (Node | null)[] = [
      h("div", { class: "row between" },
        h("h2", {}, dayTitle(day.date)),
        canAdd ? h("button", { class: "primary", "data-testid": "add-food-open", onclick: openAdder }, t("add_food")) : null),
      day.entries.length ? h("p", { class: "totals", "data-testid": "day-totals" }, nutrients(day.totals)) : null,
      day.totals.incomplete ? h("p", { class: "muted small" }, t("incomplete")) : null,
    ];
    if (!day.entries.length) parts.push(h("p", { class: "muted" }, t("day_empty")));
    for (const meal of MEALS) {
      const entries = day.entries.filter((e) => e.meal === meal);
      if (!entries.length) continue;
      parts.push(h("h3", {}, t(`meal_${meal}`)));
      parts.push(h("ul", { class: "list" }, ...entries.map((e) =>
        h("li", { class: "entry" },
          h("div", { class: "grow" },
            h("div", {}, e.description),
            h("div", { class: "muted small" }, [amount(e.grams), nutrients(e)].filter(Boolean).join(" · "))),
          h("button", { class: "icon danger", "aria-label": t("delete"), onclick: () => void remove(e.id) }, "✕")))));
    }
    clear(detail, ...parts);
  }

  async function remove(id: number): Promise<void> {
    if (!(await confirm(t("delete_confirm")))) return;
    try {
      await api.del(`/diary/entries/${id}`);
      haptic("success");
      await loadMonth();
      await loadDay();
    } catch (e) {
      showError(e);
    }
  }

  void loadMonth();
  void loadDay();
}
