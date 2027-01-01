// Everything the screens need to know, worked out from the raw rows.
import { addDays, monthEnd, weekday } from './dates.js';

export const key = (taskId, day) => taskId + '|' + day;
export const isOnce = (t) => t.start_on === t.end_on;

export const occurs = (t, day) =>
  day >= t.start_on && (!t.end_on || day <= t.end_on) && t.weekdays.includes(weekday(day));

/** First and last day a goal covers. */
export function span(goal) {
  if (goal.level === 'week') return [goal.period, addDays(goal.period, 6)];
  return [goal.period, monthEnd(goal.period)];
}

export function occurrences(t, from, to) {
  if (isOnce(t)) return [t.start_on];
  const out = [];
  const last = t.end_on && t.end_on < to ? t.end_on : to;
  for (let d = t.start_on > from ? t.start_on : from; d <= last; d = addDays(d, 1)) if (occurs(t, d)) out.push(d);
  return out;
}

const byTime = (a, b) =>
  (a.remind_at || '99').localeCompare(b.remind_at || '99') || a.created_at.localeCompare(b.created_at);
const byPeriod = (a, b) => a.period.localeCompare(b.period) || a.created_at.localeCompare(b.created_at);

/**
 * data: { members, goals, tasks, completions: Map(key -> row) }
 * Progress is { p, by: { [memberId]: share } } where the shares add up to p,
 * so a bar can show how far along and who got it there.
 */
export function model(data) {
  const goals = new Map(data.goals.map((g) => [g.id, g]));
  const children = new Map();
  const tasksOf = new Map();
  const push = (map, id, v) => (map.get(id) || map.set(id, []).get(id)).push(v);
  for (const g of data.goals) push(children, g.parent_id, g);
  for (const t of data.tasks) push(tasksOf, t.goal_id, t);
  for (const list of children.values()) list.sort(byPeriod);
  for (const list of tasksOf.values()) list.sort(byTime);

  const doneOn = (t, day) => data.completions.get(key(t.id, day));

  function count(tasks, from, to) {
    let total = 0;
    const by = {};
    for (const t of tasks)
      for (const day of occurrences(t, from, to)) {
        total++;
        const c = doneOn(t, day);
        if (c) by[c.done_by] = (by[c.done_by] || 0) + 1;
      }
    return { total, by, done: Object.values(by).reduce((a, b) => a + b, 0) };
  }
  const ratio = ({ total, by, done }) => ({
    p: total ? done / total : 0,
    by: Object.fromEntries(Object.entries(by).map(([m, n]) => [m, n / total])),
  });
  function average(parts) {
    const out = { p: 0, by: {} };
    for (const part of parts) {
      out.p += part.p / parts.length;
      for (const [m, v] of Object.entries(part.by)) out.by[m] = (out.by[m] || 0) + v / parts.length;
    }
    return out;
  }

  const cache = new Map();
  function progress(goal) {
    if (cache.has(goal.id)) return cache.get(goal.id);
    const [from, to] = span(goal);
    const kids = children.get(goal.id) || [];
    const own = tasksOf.get(goal.id) || [];
    let r;
    if (!kids.length && !own.length) {
      r = goal.done_at ? { p: 1, by: goal.done_by ? { [goal.done_by]: 1 } : {} } : { p: 0, by: {} };
    } else if (goal.level === 'week') {
      r = ratio(count(own, from, to));
    } else {
      r = average([...kids.map(progress), ...own.map((t) => ratio(count([t], from, to)))]);
    }
    cache.set(goal.id, r);
    return r;
  }

  const onDay = (day) => data.tasks.filter((t) => occurs(t, day)).sort(byTime);

  return {
    goal: (id) => goals.get(id),
    kids: (id) => children.get(id) || [],
    tasksOf: (id) => tasksOf.get(id) || [],
    isLeaf: (g) => !(children.get(g.id) || []).length && !(tasksOf.get(g.id) || []).length,
    bigs: children.get(null) || [],
    doneOn,
    progress,
    onDay,
    count,

    path(t) {
      const names = [];
      for (let g = goals.get(t.goal_id); g; g = goals.get(g.parent_id)) names.unshift(g.title);
      return names;
    },

    /** How one person's day went, 0–1, or null when nothing was planned for them. */
    dayOf(member, day) {
      const mine = onDay(day).filter((t) => !t.owner_id || t.owner_id === member);
      return mine.length ? mine.filter((t) => doneOn(t, day)).length / mine.length : null;
    },

    week(days) {
      let total = 0;
      let done = 0;
      for (const d of days) for (const t of onDay(d)) (total++, doneOn(t, d) && done++);
      return total ? Math.round((done / total) * 100) : null;
    },

    /** One-off things from the last two weeks that nobody got to. */
    overdue: (me, today) =>
      data.tasks
        .filter((t) => isOnce(t) && t.start_on < today && t.start_on >= addDays(today, -14)
          && (!t.owner_id || t.owner_id === me) && !doneOn(t, t.start_on))
        .sort((a, b) => a.start_on.localeCompare(b.start_on)),
  };
}

/** `now` without what one write did to it. `was` and `wrote` are the lists before and after that write. */
export function takeBack(now, was, wrote) {
  const old = new Map(was.map((r) => [r.id, r]));
  const neu = new Map(wrote.map((r) => [r.id, r]));
  const touched = new Set([...old.keys(), ...neu.keys()].filter((id) => old.get(id) !== neu.get(id)));
  const here = new Set(now.map((r) => r.id));
  return [
    ...now.filter((r) => !touched.has(r.id) || old.has(r.id)).map((r) => (touched.has(r.id) ? old.get(r.id) : r)),
    ...was.filter((r) => touched.has(r.id) && !here.has(r.id)),
  ];
}

/** Progress as a hundred places: the slot number of whoever earned each percent, 0 where nobody has yet. */
export function hundred(value, members) {
  const total = Math.round(value.p * 100);
  const parts = members.map((x) => ({ slot: x.slot, raw: (value.by[x.id] || 0) * 100 })).map((x) => ({ ...x, n: Math.floor(x.raw + 1e-9) }));
  // Hand out what rounding left over, largest remainder first.
  let rest = total - parts.reduce((n, x) => n + x.n, 0);
  for (const x of [...parts].sort((a, b) => (b.raw - b.n) - (a.raw - a.n))) if (rest > 0 && x.raw > 0) (x.n++, rest--);
  const cells = parts.flatMap((x) => Array(x.n).fill(x.slot));
  return [...cells, ...Array(100 - cells.length).fill(0)];
}
