// node --test goals/tests/*.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import * as D from '../app/dates.js';
import { hundred, key, model, occurs, takeBack } from '../app/tree.js';

let n = 0;
const task = (o) => ({ id: 't' + ++n, goal_id: null, owner_id: null, end_on: null, weekdays: [1, 2, 3, 4, 5, 6, 7], remind_at: null, created_at: String(n).padStart(4, '0'), title: 'x', ...o });
const goal = (level, id, parent_id, period, o) => ({ id, level, parent_id, period, title: id, done_at: null, done_by: null, created_at: id, ...o });
const ticks = (...rows) => new Map(rows.map(([t, day, by]) => [key(t.id, day), { task_id: t.id, day, done_by: by }]));

test('dates', () => {
  assert.equal(D.monday('2026-11-08'), '2026-11-02');
  assert.equal(D.weekday('2026-11-08'), 7);
  assert.equal(D.addDays('2026-12-31', 1), '2027-01-01');
  assert.equal(D.monthEnd('2028-02-01'), '2028-02-29');
  assert.equal(D.addMonths('2026-11-01', 3), '2027-02-01');
  assert.equal(D.fmtWeek('2026-11-02'), '2–8 พ.ย.');
  assert.equal(D.fmtWeek('2026-11-30'), '30 พ.ย. – 6 ธ.ค.');
  assert.equal(D.todayIn('Asia/Bangkok', new Date('2026-12-31T17:30:00Z')), '2027-01-01');
});

test('every week belongs to exactly one month', () => {
  assert.deepEqual(D.weeksOfMonth('2026-11-01'), ['2026-11-02', '2026-11-09', '2026-11-16', '2026-11-23']);
  const seen = [];
  for (let m = '2026-01-01'; m < '2030-01-01'; m = D.addMonths(m, 1)) seen.push(...D.weeksOfMonth(m));
  seen.slice(1).forEach((w, i) => assert.equal(D.diffDays(seen[i], w), 7));
});

test('repeating tasks', () => {
  const t = task({ start_on: '2027-01-04', end_on: '2027-01-31', weekdays: [1, 3, 5] });
  assert.equal(occurs(t, '2027-01-04'), true);
  assert.equal(occurs(t, '2027-01-05'), false);
  assert.equal(occurs(t, '2027-01-01'), false);
  assert.equal(occurs(t, '2027-02-01'), false);
});

test('percentages roll up the way the draft shows them: 80 → 20 → 10', () => {
  const goals = [
    goal('big', 'house', null, '2027-12-01'),
    goal('month', 'nov', 'house', '2026-11-01'), goal('month', 'dec', 'house', '2026-12-01'), goal('month', 'jan', 'house', '2027-01-01'),
    ...D.weeksOfMonth('2026-11-01').map((w, i) => goal('week', 'w' + i, 'nov', w)),
    ...D.weeksOfMonth('2026-12-01').slice(0, 2).map((w, i) => goal('week', 'd' + i, 'dec', w)),
  ];
  const days = ['2026-11-02', '2026-11-03', '2026-11-04', '2026-11-05', '2026-11-08'];
  const tasks = days.map((d) => task({ goal_id: 'w0', start_on: d, end_on: d }));
  const dec = Array.from({ length: 5 }, () => task({ goal_id: 'd0', start_on: '2026-12-01', end_on: '2026-12-01' }));
  const m = model({
    goals, tasks: [...tasks, ...dec],
    completions: ticks([tasks[0], days[0], 'a'], [tasks[1], days[1], 'a'], [tasks[2], days[2], 'b'], [tasks[3], days[3], 'a'], [dec[0], '2026-12-01', 'b']),
  });
  const pct = (id) => Math.round(m.progress(m.goal(id)).p * 100);
  assert.equal(pct('w0'), 80);
  assert.equal(pct('nov'), 20);
  assert.equal(pct('dec'), 10);
  assert.equal(pct('house'), 10);
  const { p, by } = m.progress(m.goal('house'));
  assert.ok(Math.abs(by.a + by.b - p) < 1e-9, 'shares add up to the whole');
  const nov = m.progress(m.goal('nov')).by;
  assert.deepEqual([nov.a.toFixed(2), nov.b.toFixed(2)], ['0.15', '0.05']);
});

test('a goal with nothing under it is ticked by hand', () => {
  const m = model({ goals: [goal('big', 'g', null, '2027-01-01'), goal('month', 'm', 'g', '2027-01-01', { done_at: 'x', done_by: 'a' })], tasks: [], completions: new Map() });
  assert.deepEqual(m.progress(m.goal('g')), { p: 1, by: { a: 1 } });
});

test('a one-off moved out of its week still counts for that week', () => {
  const t = task({ goal_id: 'w', start_on: '2027-01-12', end_on: '2027-01-12' });
  const m = model({
    goals: [goal('big', 'g', null, '2027-01-01'), goal('month', 'm', 'g', '2027-01-01'), goal('week', 'w', 'm', '2027-01-04')],
    tasks: [t], completions: ticks([t, '2027-01-12', 'a']),
  });
  assert.equal(m.progress(m.goal('w')).p, 1);
});

test('a day seen from each person', () => {
  const mine = task({ owner_id: 'a', start_on: '2027-01-01' });
  const both = task({ start_on: '2027-01-01' });
  const m = model({ goals: [], tasks: [mine, both], completions: ticks([both, '2027-01-02', 'b']) });
  assert.equal(m.dayOf('a', '2027-01-02'), 0.5);
  assert.equal(m.dayOf('b', '2027-01-02'), 1);
  assert.equal(m.dayOf('a', '2026-12-31'), null);
  assert.equal(m.week(['2027-01-01', '2027-01-02']), 25);
});

test('overdue is mine or ours, one-off, recent and open', () => {
  const rows = [
    task({ owner_id: 'a', start_on: '2027-01-02', end_on: '2027-01-02' }),
    task({ owner_id: 'b', start_on: '2027-01-02', end_on: '2027-01-02' }),
    task({ start_on: '2027-01-01', end_on: '2027-01-01' }),
    task({ start_on: '2026-12-01', end_on: '2026-12-01' }),
    task({ start_on: '2027-01-01' }),
  ];
  const m = model({ goals: [], tasks: rows, completions: new Map() });
  assert.deepEqual(m.overdue('a', '2027-01-03').map((t) => t.id), [rows[2].id, rows[0].id]);
});

test('a refused write takes back its own rows and nothing else', () => {
  const [a, b, c] = ['a', 'b', 'c'].map((id) => ({ id, title: id }));
  const later = { id: 'later', title: 'from the other phone' };
  // added b
  assert.deepEqual(takeBack([a, b, later], [a], [a, b]), [a, later]);
  // changed a, order kept
  const a2 = { ...a, title: 'new' };
  assert.deepEqual(takeBack([a2, b, later], [a, b], [a2, b]), [a, b, later]);
  // removed b and c
  assert.deepEqual(takeBack([a, later], [a, b, c], [a]), [a, later, b, c]);
});

test('a hundred magnets always match the percentage and who did it', () => {
  const pair = [{ id: 'a', slot: 1 }, { id: 'b', slot: 2 }];
  const n = (p, by) => { const c = hundred({ p, by }, pair); return [c.length, c.filter((x) => x === 1).length, c.filter((x) => x === 2).length]; };
  assert.deepEqual(n(0, {}), [100, 0, 0]);
  assert.deepEqual(n(1, { a: 1 }), [100, 100, 0]);
  assert.deepEqual(n(1, { a: 1 / 3, b: 2 / 3 }), [100, 33, 67]);
  assert.deepEqual(n(0.1, { a: 0.055, b: 0.045 }), [100, 6, 4]);
  for (let i = 1; i <= 60; i++) { const a = i / 97; const b = i / 211; const [, x, y] = n(a + b, { a, b }); assert.equal(x + y, Math.round((a + b) * 100)); }
});
