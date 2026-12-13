/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const MONTH_DAYS = [31,28,31,30,31,30,31,31,30,31,30,31];
const WEEKDAY_SHIFT = [0,3,2,5,0,3,5,1,4,6,2,4];
const MIN = '0001-01-01', MAX = '9999-12-31';
const EN_MONTHS = ['January','February','March','April','May','June','July','August',
  'September','October','November','December'];
const EN_WEEKDAYS = ['Su','Mo','Tu','We','Th','Fr','Sa'];
const FIELDS = new Set(['year','month','firstDay','min','max','selected','rangeStart','rangeEnd',
  'focus','disabled','disabledDates']);

function integer(value, min, max, label) {
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new TypeError(`${label} must be an integer in [${min}, ${max}].`);
  }
  return value;
}

function monthFields(year, month) {
  integer(year, 1, 9999, 'Year');
  integer(month, 1, 12, 'Month');
}

function daysInMonth(year, month) {
  monthFields(year, month);
  return MONTH_DAYS[month - 1] + Number(month === 2 && year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0));
}

function dateKey(year, month, day) {
  integer(day, 1, daysInMonth(year, month), 'Day');
  return `${String(year).padStart(4,'0')}-${String(month).padStart(2,'0')}-${String(day).padStart(2,'0')}`;
}

function parseDate(key) {
  if (typeof key !== 'string' || key.length !== 10 || !/^\d{4}-\d{2}-\d{2}$/.test(key)) {
    throw new TypeError('Date must be a canonical Gregorian YYYY-MM-DD key.');
  }
  const year = Number(key.slice(0,4)), month = Number(key.slice(5,7)), day = Number(key.slice(8));
  if (dateKey(year, month, day) !== key) throw new TypeError('Invalid date key.');
  return Object.freeze({ year, month, day });
}

function optionalDate(key) {
  if (key === undefined || key === null) return null;
  parseDate(key);
  return key;
}

function weekday(year, month, day) {
  integer(day, 1, daysInMonth(year, month), 'Day');
  const y = month < 3 ? year - 1 : year;
  return (y + Math.floor(y / 4) - Math.floor(y / 100) + Math.floor(y / 400) + WEEKDAY_SHIFT[month - 1] + day) % 7;
}

function shiftMonth(year, month, delta) {
  monthFields(year, month);
  if (!Number.isSafeInteger(delta)) throw new TypeError('Month delta must be a safe integer.');
  const index = (year - 1) * 12 + month - 1 + delta;
  if (index < 0 || index >= 9999 * 12) return null;
  return Object.freeze({ year: Math.floor(index / 12) + 1, month: index % 12 + 1 });
}

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}

/** A bounded month projection. Date identities are civil dates, not instants or window ordinals. */
function project(options) {
  record(options, 'Calendar options');
  for (const key of Reflect.ownKeys(options)) {
    if (!FIELDS.has(key)) throw new TypeError(`Unknown calendar option: ${String(key)}`);
  }
  const { year, month, firstDay = 1, min = MIN, max = MAX, selected,
    rangeStart, rangeEnd, focus, disabled = false, disabledDates = [] } = options;
  const days = daysInMonth(year, month);
  integer(firstDay, 0, 6, 'First weekday');
  parseDate(min); parseDate(max);
  if (min > max) throw new RangeError('Calendar minimum must not exceed maximum.');
  const chosen = optionalDate(selected), start = optionalDate(rangeStart), end = optionalDate(rangeEnd);
  const focused = optionalDate(focus);
  if (typeof disabled !== 'boolean') throw new TypeError('Calendar disabled must be boolean.');
  if (!Array.isArray(disabledDates)) throw new TypeError('Disabled dates must be an array.');
  const excluded = new Set();
  for (const key of disabledDates) { parseDate(key); excluded.add(key); }
  const low = start !== null && end !== null ? (start < end ? start : end) : null;
  const high = low !== null ? (start > end ? start : end) : null;
  const previous = shiftMonth(year, month, -1), next = shiftMonth(year, month, 1);
  const offset = (weekday(year, month, 1) - firstDay + 7) % 7;
  const cells = new Array(days);
  for (let day = 1; day <= days; day++) {
    const key = dateKey(year, month, day), slot = offset + day - 1;
    cells[day - 1] = Object.freeze({ key, day, row: Math.floor(slot / 7), column: slot % 7,
      disabled: disabled || key < min || key > max || excluded.has(key),
      selected: key === chosen || key === start || key === end,
      rangeStart: key === start, rangeEnd: key === end,
      inRange: low !== null && key > low && key < high, focused: key === focused });
  }
  return Object.freeze({ year, month, firstDay, offset, cells: Object.freeze(cells), previous, next,
    previousDisabled: disabled || previous === null || dateKey(previous.year, previous.month,
      daysInMonth(previous.year, previous.month)) < min,
    nextDisabled: disabled || next === null || dateKey(next.year, next.month, 1) > max });
}

/** Locale formatting is separate from date arithmetic. Explicit locales require Intl support. */
function labels(year, month, firstDay = 1, locale = undefined) {
  monthFields(year, month);
  integer(firstDay, 0, 6, 'First weekday');
  if (locale === undefined) {
    return Object.freeze({ title: `${EN_MONTHS[month - 1]} ${year}`,
      weekdays: Object.freeze(Array.from({ length: 7 }, (_, i) => EN_WEEKDAYS[(firstDay + i) % 7])) });
  }
  if (typeof locale !== 'string' || !locale.trim()) throw new TypeError('Calendar locale must be nonblank.');
  if (typeof Intl === 'undefined' || typeof Intl.DateTimeFormat !== 'function' ||
      Intl.DateTimeFormat.supportedLocalesOf([locale]).length !== 1) {
    throw new RangeError(`Unsupported calendar locale: ${locale}`);
  }
  const common = { calendar: 'gregory', timeZone: 'UTC' };
  const heading = new Intl.DateTimeFormat(locale, { ...common, month: 'long', year: 'numeric' });
  const dayName = new Intl.DateTimeFormat(locale, { ...common, weekday: 'short' });
  const date = new Date(0);
  date.setUTCFullYear(year, month - 1, 1);
  return Object.freeze({ title: heading.format(date), weekdays: Object.freeze(Array.from({ length: 7 },
    (_, i) => dayName.format(Date.UTC(2024, 0, 7 + (firstDay + i) % 7)))) });
}

/** Host-supplied locale labels are accepted even on runtimes without Intl. */
function hostLabels(value) {
  record(value, 'Calendar labels');
  const keys = Reflect.ownKeys(value);
  if (keys.length !== 2 || !keys.includes('title') || !keys.includes('weekdays') ||
      typeof value.title !== 'string' || !value.title.trim() || !Array.isArray(value.weekdays) ||
      value.weekdays.length !== 7) throw new TypeError('Calendar labels require title and seven ordered weekdays.');
  const weekdays = Array.from(value.weekdays);
  if (weekdays.some(day => typeof day !== 'string' || !day.trim())) throw new TypeError('Invalid weekday label.');
  return Object.freeze({ title: value.title, weekdays: Object.freeze(weekdays) });
}

export const calendar = Object.freeze({ dateKey, parseDate, daysInMonth, weekday, shiftMonth,
  project, labels, hostLabels });
