// Days are plain 'YYYY-MM-DD' strings, so a phone abroad still agrees with the
// one at home. All arithmetic runs in UTC and never touches the local zone.

export const DAYS = ['จ', 'อ', 'พ', 'พฤ', 'ศ', 'ส', 'อา'];
export const DAY_NAMES = ['จันทร์', 'อังคาร', 'พุธ', 'พฤหัสบดี', 'ศุกร์', 'เสาร์', 'อาทิตย์'];
export const MONTHS = ['ม.ค.', 'ก.พ.', 'มี.ค.', 'เม.ย.', 'พ.ค.', 'มิ.ย.', 'ก.ค.', 'ส.ค.', 'ก.ย.', 'ต.ค.', 'พ.ย.', 'ธ.ค.'];

const utc = (day) => new Date(day + 'T00:00:00Z');
const str = (date) => date.toISOString().slice(0, 10);

export const todayIn = (tz, now = new Date()) => now.toLocaleDateString('sv-SE', { timeZone: tz });
export const timeIn = (tz, iso) =>
  new Date(iso).toLocaleTimeString('th-TH', { timeZone: tz, hour: '2-digit', minute: '2-digit', hour12: false });

export function addDays(day, n) {
  const d = utc(day);
  d.setUTCDate(d.getUTCDate() + n);
  return str(d);
}
/** 1 = Monday … 7 = Sunday */
export const weekday = (day) => utc(day).getUTCDay() || 7;
export const monday = (day) => addDays(day, 1 - weekday(day));
export const weekDays = (day) => Array.from({ length: 7 }, (_, i) => addDays(monday(day), i));
export const diffDays = (a, b) => Math.round((utc(b) - utc(a)) / 864e5);

export const monthStart = (day) => day.slice(0, 8) + '01';
export function addMonths(first, n) {
  const d = utc(first);
  d.setUTCMonth(d.getUTCMonth() + n);
  return str(d);
}
export const monthEnd = (first) => addDays(addMonths(first, 1), -1);

/** A week belongs to the month its Thursday falls in, so each has one home. */
export const monthOfWeek = (mon) => monthStart(addDays(mon, 3));
export function weeksOfMonth(first) {
  const out = [];
  for (let m = monday(first); m <= monthEnd(first); m = addDays(m, 7)) if (monthOfWeek(m) === first) out.push(m);
  return out;
}

const num = (day) => Number(day.slice(8));
const mon = (day) => MONTHS[Number(day.slice(5, 7)) - 1];

export const fmtDay = (day) => `${num(day)} ${mon(day)}`;
export const fmtFull = (day) => `${DAY_NAMES[weekday(day) - 1]} ${fmtDay(day)}`;
export const fmtMonth = (first, withYear = false) => mon(first) + (withYear ? ' ' + first.slice(0, 4) : '');
export function fmtWeek(m) {
  const end = addDays(m, 6);
  return mon(m) === mon(end) ? `${num(m)}–${num(end)} ${mon(end)}` : `${fmtDay(m)} – ${fmtDay(end)}`;
}
