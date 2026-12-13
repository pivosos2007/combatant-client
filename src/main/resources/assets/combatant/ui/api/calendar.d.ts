/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Gregorian YYYY-MM-DD, year 0001..9999; validated at runtime. */
export type UiDateKey = string;
/** Sunday=0, Saturday=6; independent of the host time zone. */
export type UiWeekday = 0 | 1 | 2 | 3 | 4 | 5 | 6;
export type UiCalendarMonth = Readonly<{ year: number; month: number }>;
export type UiCivilDate = UiCalendarMonth & Readonly<{ day: number }>;
export type UiCalendarOptions = UiCalendarMonth & Readonly<{
  firstDay?: UiWeekday;
  min?: UiDateKey;
  max?: UiDateKey;
  selected?: UiDateKey | null;
  rangeStart?: UiDateKey | null;
  rangeEnd?: UiDateKey | null;
  focus?: UiDateKey | null;
  disabled?: boolean;
  disabledDates?: readonly UiDateKey[];
}>;
export type UiCalendarCell = Readonly<{
  key: UiDateKey; day: number; row: number; column: number;
  disabled: boolean; selected: boolean; rangeStart: boolean; rangeEnd: boolean;
  inRange: boolean; focused: boolean;
}>;
export type UiCalendarProjection = UiCalendarMonth & Readonly<{
  firstDay: UiWeekday; offset: number; cells: readonly UiCalendarCell[];
  previous: UiCalendarMonth | null; next: UiCalendarMonth | null;
  previousDisabled: boolean; nextDisabled: boolean;
}>;
/** Weekdays are already ordered by the requested first day. */
export type UiCalendarLabels = Readonly<{
  title: string; weekdays: readonly [string, string, string, string, string, string, string];
}>;
export declare const calendar: Readonly<{
  dateKey(year: number, month: number, day: number): UiDateKey;
  parseDate(key: UiDateKey): UiCivilDate;
  daysInMonth(year: number, month: number): number;
  weekday(year: number, month: number, day: number): UiWeekday;
  /** Returns null beyond the supported civil-year domain. */
  shiftMonth(year: number, month: number, delta: number): UiCalendarMonth | null;
  /** Project a host snapshot; no selection, focus or model mutation. Reversed range anchors are preserved. */
  project(options: UiCalendarOptions): UiCalendarProjection;
  /** Default English labels are stable. Explicit locale requires Intl and uses UTC Gregorian formatting. */
  labels(year: number, month: number, firstDay?: UiWeekday, locale?: string): UiCalendarLabels;
  /** Copies validated labels supplied by the host, independent of Intl availability. */
  hostLabels(value: UiCalendarLabels): UiCalendarLabels;
}>;
