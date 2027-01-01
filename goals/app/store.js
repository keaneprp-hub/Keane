// Rows from Supabase, kept in memory, mirrored to localStorage so the app opens
// at once (and offline), and kept fresh by realtime while it is on screen.
import { createClient } from '../lib/vendor.js';
import { addDays, todayIn } from './dates.js';
import { isOnce, key, takeBack } from './tree.js';

const URL = 'https://wnxgjllxnkeqmablgpoc.supabase.co';
// Publishable by design: it identifies the project, row level security does the guarding.
const KEY = 'sb_publishable_R0dAugkK9pfS-wIikfUdQg_eX1zOYXT';
const AUTH = 'goals-auth';
const CACHE = 'goals-cache-1';
const PAGE = 1000;

export const db = createClient(URL, KEY, { auth: { storageKey: AUTH, detectSessionInUrl: false } });

const empty = { uid: null, tz: 'Asia/Bangkok', members: [], goals: [], tasks: [], completions: new Map(), devices: {} };
let state = { ...empty, status: 'boot', offline: false };
const listeners = new Set();

export const get = () => state;
export const subscribe = (fn) => (listeners.add(fn), () => listeners.delete(fn));
export const today = () => todayIn(state.tz);
export const me = () => state.members.find((m) => m.user_id === state.uid);

let saving;
function set(patch) {
  state = { ...state, ...patch };
  listeners.forEach((fn) => fn(state));
  clearTimeout(saving);
  if (state.status === 'ready') saving = setTimeout(remember, 400);
}
function remember() {
  const { uid, tz, members, goals, tasks, completions, devices } = state;
  try {
    localStorage.setItem(CACHE, JSON.stringify({ uid, tz, members, goals, tasks, devices, completions: [...completions.values()] }));
  } catch { /* full or blocked: the next open just loads from the network */ }
}
const toMap = (rows) => new Map(rows.map((c) => [key(c.task_id, c.day), c]));

async function must(query) {
  const { data, error } = await query;
  if (error) throw error;
  return data;
}

// ---------------------------------------------------------------- reading

async function allCompletions(since) {
  const rows = [];
  for (let from = 0; ; from += PAGE) {
    let q = db.from('completions').select('task_id,day,done_by,done_at').order('day').order('task_id').range(from, from + PAGE - 1);
    if (since) q = q.gte('day', since);
    const page = await must(q);
    rows.push(...page);
    if (page.length < PAGE) return rows;
  }
}

let loading;
let fullyLoaded = false;
let rev = 0; // moves with every change made here or heard from the other phone
export function load() {
  if (loading) return loading;
  // A request that never answers must not block every later refresh.
  const giveUp = new Promise((_, no) => setTimeout(no, 20000, new Error('timeout')));
  loading = Promise.race([doLoad(), giveUp])
    .catch((e) => { console.warn('load', e); set({ offline: true }); })
    .finally(() => (loading = null));
  return loading;
}
async function doLoad(tries = 3) {
  await writes; // or rows still on their way out would vanish from the screen
  const seen = rev;
  const { data: { session }, error } = await db.auth.getSession();
  if (error) throw error;
  if (!session) return signedOut();
  // After the first full read, only recent days can have changed under us.
  const since = fullyLoaded ? addDays(today(), -45) : null;
  const [spaces, members, goals, tasks, recent, phones] = await Promise.all([
    must(db.from('spaces').select('tz')), must(db.from('members').select('*').order('slot')),
    must(db.from('goals').select('*')), must(db.from('tasks').select('*')),
    allCompletions(since), must(db.rpc('devices')),
  ]);
  if (!spaces.length) return signedOut();
  // Something changed while we were reading: this copy is already old.
  if (seen !== rev && tries > 1) return doLoad(tries - 1);
  const completions = since ? new Map([...state.completions].filter(([, c]) => c.day < since)) : new Map();
  for (const [k, c] of toMap(recent)) completions.set(k, c);
  fullyLoaded = true;
  set({
    status: 'ready', offline: false, uid: session.user.id, tz: spaces[0].tz, members, goals, tasks, completions,
    devices: Object.fromEntries(phones.map((d) => [d.member_id, d.phones])),
  });
  listen();
}

let channel;
function listen() {
  if (channel) return;
  // Read again on every (re)connect, for whatever happened while nobody was listening.
  channel = db.channel('us').on('postgres_changes', { event: '*', schema: 'public' }, onChange)
    .subscribe((s) => s === 'SUBSCRIBED' && load());
}
function onChange({ table, eventType, new: row, old }) {
  rev++;
  if (table === 'completions') {
    const completions = new Map(state.completions);
    if (eventType === 'DELETE') completions.delete(key(old.task_id, old.day));
    else completions.set(key(row.task_id, row.day), row);
    return set({ completions });
  }
  if (!['members', 'goals', 'tasks'].includes(table)) return;
  set({ [table]: eventType === 'DELETE' ? without(state[table], old.id) : upsert(state[table], row) });
}
const without = (rows, id) => rows.filter((r) => r.id !== id);
function upsert(rows, row) {
  const i = rows.findIndex((r) => r.id === row.id);
  return i < 0 ? [...rows, row] : rows.map((r, j) => (j === i ? { ...r, ...row } : r));
}

function signedOut() {
  clearTimeout(saving);
  localStorage.removeItem(CACHE);
  if (channel) db.removeChannel(channel);
  channel = null;
  fullyLoaded = false;
  set({ ...empty, status: 'out', offline: false });
}

export function start() {
  let cached;
  try { cached = JSON.parse(localStorage.getItem(CACHE)); } catch { /* unreadable cache is no cache */ }
  if (!localStorage.getItem(AUTH)) set({ status: 'out' });
  else if (cached) set({ ...empty, ...cached, completions: toMap(cached.completions), status: 'ready' });
  db.auth.onAuthStateChange((event) => { if (event === 'SIGNED_OUT') signedOut(); });
  if (state.status !== 'out') load();
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && state.status !== 'out') load();
  });
  window.addEventListener('offline', () => set({ offline: true }));
  window.addEventListener('online', () => state.status !== 'out' && load());
}

// ---------------------------------------------------------------- this phone

export async function link(code) {
  let res;
  try {
    res = await fetch(URL + '/functions/v1/link', {
      method: 'POST', headers: { apikey: KEY, 'content-type': 'application/json' }, body: JSON.stringify({ code }),
    });
  } catch { throw new Error('ต่ออินเทอร์เน็ตไม่ได้ ลองใหม่อีกครั้ง'); }
  const body = await res.json().catch(() => ({}));
  if (res.status === 400) throw new Error('รหัสไม่ถูกต้อง ถูกใช้ไปแล้ว หรือหมดอายุ');
  if (!res.ok) throw new Error('ระบบขัดข้อง รออีกสักครู่แล้วลองใหม่');
  await must(db.auth.verifyOtp({ type: 'magiclink', token_hash: body.token_hash }));
  await load();
}
export const unlink = () => db.auth.signOut({ scope: 'local' }).finally(signedOut);
export const makeCode = (memberId) => must(db.rpc('create_link_code', { target: memberId }));

// ---------------------------------------------------------------- writing

let writes = Promise.resolve();
/** One write at a time, in the order they were made: a month must not overtake the big goal it belongs to. */
function inTurn(query) {
  const mine = writes.then(() => must(query().abortSignal(AbortSignal.timeout(12000))));
  writes = mine.catch(() => {});
  return mine;
}

/** Show the change now, take it back if the server says no. */
async function optimistic(patch, query) {
  const before = state;
  rev++;
  set(patch);
  try {
    const data = await inTurn(query);
    rev++;
    return data;
  } catch (e) {
    rev++;
    set(Object.fromEntries(Object.keys(patch).map((k) => [k, takeBack(state[k], before[k], patch[k])])));
    load(); // the other phone may have changed the same rows meanwhile
    throw e;
  }
}

export async function tick(task, day) {
  const k = key(task.id, day);
  const was = state.completions.get(k);
  const show = (row) => {
    rev++;
    const completions = new Map(state.completions);
    row ? completions.set(k, row) : completions.delete(k);
    set({ completions });
  };
  show(was ? null : { task_id: task.id, day, done_by: me().id, done_at: new Date().toISOString() });
  try {
    await inTurn(() => (was
      ? db.from('completions').delete().match({ task_id: task.id, day })
      : db.from('completions').insert({ task_id: task.id, day })));
    rev++;
  } catch (e) {
    if (e.code === '23505') return void load(); // the other phone ticked it first, which is fine
    show(was);
    load();
    throw e;
  }
}

export const nudge = (task) => must(db.rpc('nudge', { task: task.id }));

const now = () => new Date().toISOString();

export function saveGoals(rows) {
  const full = rows.map((r) => ({ done_at: null, done_by: null, created_at: now(), ...r }));
  return optimistic({ goals: [...state.goals, ...full] }, () => db.from('goals').insert(rows));
}
export const editGoal = (id, patch) =>
  optimistic({ goals: upsert(state.goals, { id, ...patch }) }, () => db.from('goals').update(patch).eq('id', id));
export function removeGoal(id) {
  const dead = new Set([id]);
  for (let grew = true; grew;) {
    grew = false;
    for (const g of state.goals) if (dead.has(g.parent_id) && !dead.has(g.id)) grew = !!dead.add(g.id);
  }
  return optimistic(
    { goals: state.goals.filter((g) => !dead.has(g.id)), tasks: state.tasks.filter((t) => !dead.has(t.goal_id)) },
    () => db.from('goals').delete().eq('id', id),
  );
}

export const addTask = (row) =>
  optimistic({ tasks: [...state.tasks, { created_at: now(), ...row }] }, () => db.from('tasks').insert(row));
export const removeTask = (id) =>
  optimistic({ tasks: without(state.tasks, id) }, () => db.from('tasks').delete().eq('id', id));
const patchTask = (id, patch) =>
  optimistic({ tasks: upsert(state.tasks, { id, ...patch }) }, () => db.from('tasks').update(patch).eq('id', id));

/** Ends a repeating task as of yesterday, so what was done stays on record. */
export const stopTask = (task) => patchTask(task.id, { end_on: addDays(today(), -1) });

export async function editTask(old, patch) {
  const t = today();
  const sameDays = String(old.weekdays) === String(patch.weekdays);
  const used = [...state.completions.values()].some((c) => c.task_id === old.id && c.day < t);
  if (!isOnce(old) && old.start_on < t && used && (!sameDays || isOnce({ ...old, ...patch }))) {
    // New days from today on. The old schedule keeps its history.
    await addTask({
      id: crypto.randomUUID(), goal_id: old.goal_id, title: old.title, owner_id: old.owner_id, remind_at: old.remind_at,
      ...patch, start_on: patch.start_on < t ? t : patch.start_on,
    });
    return stopTask(old);
  }
  return patchTask(old.id, patch);
}

export const editMe = (patch) => {
  const { id } = me();
  return optimistic({ members: upsert(state.members, { id, ...patch }) }, () => db.from('members').update(patch).eq('id', id));
};

export async function refreshDevices() {
  const phones = await must(db.rpc('devices'));
  set({ devices: Object.fromEntries(phones.map((d) => [d.member_id, d.phones])) });
}
