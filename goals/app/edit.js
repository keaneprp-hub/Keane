// Add and edit, for all four levels: ภาพใหญ่ › เดือน › สัปดาห์ › งาน.
import { html, useState } from '../lib/vendor.js';
import * as D from './dates.js';
import { isOnce, occurrences, span } from './tree.js';
import { Choice, Icon, Sheet, failed, side, toast } from './parts.js';
import * as store from './store.js';

const ALL = [1, 2, 3, 4, 5, 6, 7];
const max = (a, b) => (a > b ? a : b);
const min = (a, b) => (a < b ? a : b);

const Select = ({ label, value, onPick, children }) => html`
  <label class="field"><span>${label}</span>
    <span class="select"><select value=${value} onChange=${(e) => onPick(e.currentTarget.value)}>${children}</select><${Icon} name="down" size=${18} /></span>
  </label>`;

/** Months from `from` on, always including `keep`. */
function monthOptions(from, count, keep) {
  const list = Array.from({ length: count }, (_, i) => D.addMonths(from, i));
  return keep && !list.includes(keep) ? [keep, ...list] : list;
}

function first(draft, s, m) {
  const g = draft.goal;
  const t = draft.task;
  const thisMonth = D.monthStart(s.today);
  const title = (t || g)?.title ?? '';
  const owner = (t || g) ? (t || g).owner_id : m.goal(draft.parent)?.owner_id ?? null;
  if (draft.kind === 'big') return { title, owner, period: g?.period ?? D.addMonths(thisMonth, 11) };
  if (draft.kind === 'month') {
    const parent = g?.parent_id ?? draft.parent ?? m.bigs[0]?.id;
    return { title, owner, parent, period: g?.period ?? nextFree(m.kids(parent), thisMonth) };
  }
  if (draft.kind === 'week') {
    const months = m.bigs.flatMap((b) => m.kids(b.id));
    const parent = g?.parent_id ?? draft.parent ?? (months.find((x) => x.period >= thisMonth) ?? months.at(-1))?.id;
    return { title, owner, parent, period: g?.period ?? firstWeek(m, parent, s.today), fill: false };
  }
  const once = !t || isOnce(t);
  return {
    title, owner,
    parent: t?.goal_id ?? draft.parent ?? '',
    when: t ? (once ? 'once' : t.weekdays.length === 7 ? 'daily' : 'days') : draft.parent ? 'days' : 'once',
    date: t && once ? t.start_on : draft.date ?? s.today,
    days: t && !once && t.weekdays.length < 7 ? t.weekdays : [],
    remind: t?.remind_at?.slice(0, 5) ?? '',
  };
}
function nextFree(kids, from) {
  let month = from;
  while (kids.some((k) => k.period === month)) month = D.addMonths(month, 1);
  return month;
}
function openWeeks(m, parentId, today) {
  const p = m.goal(parentId);
  return p ? D.weeksOfMonth(p.period).filter((w) => D.addDays(w, 6) >= today) : [];
}
function firstWeek(m, parentId, today) {
  const weeks = openWeeks(m, parentId, today);
  const taken = m.kids(parentId).map((k) => k.period);
  return weeks.find((w) => !taken.includes(w)) ?? weeks[0] ?? '';
}

/** start_on / end_on / weekdays from what the form says. */
function schedule(f, goal, today, old) {
  if (f.when === 'once') return { start_on: f.date, end_on: f.date, weekdays: ALL };
  const weekdays = f.when === 'daily' ? ALL : [...f.days].sort();
  if (old && !isOnce(old) && (old.goal_id ?? '') === f.parent) return { start_on: old.start_on, end_on: old.end_on, weekdays };
  if (!goal) return { start_on: today, end_on: null, weekdays };
  const [from, to] = span(goal);
  return { start_on: min(max(today, from), to), end_on: to, weekdays };
}

const KINDS = [['task', 'งาน'], ['week', 'สัปดาห์'], ['month', 'เดือน'], ['big', 'ภาพใหญ่']];

export function Editor({ draft, s, m, label, me, partner, close, reopen }) {
  const { kind } = draft;
  const old = draft.task || draft.goal;
  const [f, setF] = useState(() => first(draft, s, m));
  const [problem, setProblem] = useState('');
  const [asking, setAsking] = useState(false);
  const up = (patch) => { setProblem(''); setF({ ...f, ...patch }); };

  const months = m.bigs.flatMap((b) => m.kids(b.id));
  const missing = kind === 'month' && !m.bigs.length ? 'big' : kind === 'week' && !months.length ? (m.bigs.length ? 'month' : 'big') : null;
  const goal = m.goal(f.parent);
  const range = kind === 'task' && goal ? span(goal) : null;

  const pickParent = (parent) => {
    const g = m.goal(parent);
    if (kind === 'week') return up({ parent, period: firstWeek(m, parent, s.today) });
    if (kind === 'month') return up({ parent, period: old ? f.period : nextFree(m.kids(parent), D.monthStart(s.today)) });
    if (!g) return up({ parent });
    const [from, to] = span(g);
    up({ parent, date: min(max(f.date, from), to) });
  };

  async function save(e) {
    e.preventDefault();
    const title = f.title.trim();
    if (!title) return setProblem('ใส่ชื่อก่อนบันทึก');
    const base = { title, owner_id: f.owner };
    let work;
    if (kind === 'task') {
      if (f.when === 'days' && !f.days.length) return setProblem('เลือกวันอย่างน้อยหนึ่งวัน');
      if (f.when === 'once' && !f.date) return setProblem('เลือกวันที่');
      const plan = schedule(f, goal, s.today, draft.task);
      const probe = { ...plan, end_on: plan.end_on };
      if (!occurrences(probe, plan.start_on, plan.end_on ?? D.addDays(plan.start_on, 6)).length) {
        return setProblem('วันที่เลือกผ่านไปหมดแล้วในช่วงของเป้าหมายนี้');
      }
      const row = { ...base, ...plan, goal_id: f.parent || null, remind_at: f.remind || null };
      work = draft.task ? store.editTask(draft.task, row) : store.addTask({ id: crypto.randomUUID(), ...row });
    } else if (old) {
      work = store.editGoal(old.id, { ...base, period: f.period });
    } else {
      const periods = kind === 'week' && f.fill ? openWeeks(m, f.parent, s.today).filter((w) => w >= f.period) : [f.period];
      if (!periods[0]) return setProblem('เดือนนี้ไม่เหลือสัปดาห์ให้ตั้งแล้ว');
      work = store.saveGoals(periods.map((period) => ({
        ...base, id: crypto.randomUUID(), level: kind, parent_id: kind === 'big' ? null : f.parent, period,
      })));
    }
    close();
    work.catch(failed);
  }

  const act = (work, text) => { close(); work.then(() => toast(text), failed); };
  const running = draft.task && !isOnce(draft.task) && draft.task.start_on < s.today && (!draft.task.end_on || draft.task.end_on >= s.today);
  const under = draft.goal ? countUnder(m, draft.goal.id) : 0;
  const title = old ? { task: 'แก้ไขงาน', week: 'แก้ไขเป้าหมายสัปดาห์', month: 'แก้ไขเป้าหมายเดือน', big: 'แก้ไขภาพใหญ่' }[kind] : 'เพิ่ม';

  return html`
    <${Sheet} title=${title} onClose=${close}
      footer=${!missing && !asking && html`<button type="submit" form="editor" class="btn wide">บันทึก</button>`}>
      ${!old && html`<${Choice} name="kind" value=${kind} options=${KINDS} onPick=${(k) => reopen({ kind: k, parent: k === 'week' && goal?.level === 'month' ? goal.id : undefined })} />`}

      ${missing ? html`
        <div class="empty small">
          <p>${missing === 'big' ? 'ตั้งภาพใหญ่ก่อนหนึ่งเรื่อง แล้วค่อยแบ่งลงมา' : 'ตั้งเป้าหมายเดือนก่อน แล้วค่อยแบ่งเป็นสัปดาห์'}</p>
          <button type="button" class="btn" onClick=${() => reopen({ kind: missing })}>${missing === 'big' ? 'ตั้งภาพใหญ่' : 'ตั้งเป้าหมายเดือน'}</button>
        </div>`
      : asking ? html`
        <div class="ask">
          ${draft.task ? html`
            <p>${running ? `“${old.title}” เป็นงานที่ทำซ้ำ อยากให้จบแบบไหน` : `ลบ “${old.title}” ใช่ไหม`}</p>
            ${running && html`<button type="button" class="btn wide" onClick=${() => act(store.stopTask(old), 'เลิกแล้ว ที่เคยทำยังอยู่ครบ')}>เลิกตั้งแต่วันนี้ เก็บที่ทำไปแล้ว</button>`}
            <button type="button" class="btn wide danger" onClick=${() => act(store.removeTask(old.id), 'ลบแล้ว')}>${running ? 'ลบทั้งหมดรวมประวัติ' : 'ลบ'}</button>`
          : html`
            <p>ลบ “${old.title}” ใช่ไหม<small>${under ? `อีก ${under} รายการข้างใต้จะหายไปด้วย และ` : 'ลบแล้ว'}กู้คืนไม่ได้</small></p>
            <button type="button" class="btn wide danger" onClick=${() => { location.hash = '#/big'; act(store.removeGoal(old.id), 'ลบแล้ว'); }}>ลบ</button>`}
          <button type="button" class="btn wide ghost" onClick=${() => setAsking(false)}>ไม่ลบ</button>
        </div>`
      : html`
        <form id="editor" onSubmit=${save}>
          <label class="field"><span>ชื่อ</span>
            <input type="text" maxlength="120" autocomplete="off" enterkeyhint="done" value=${f.title} onInput=${(e) => up({ title: e.currentTarget.value })}
              placeholder=${{ task: 'เช่น วิ่ง 5 กม.', week: 'เช่น โอนเข้าบัญชีร่วม 7,500', month: 'เช่น เก็บเงินดาวน์ 30,000', big: 'เช่น บ้านหลังแรก' }[kind]} /></label>

          ${kind === 'task' && html`
            <${Select} label="อยู่ใต้เป้าหมาย" value=${f.parent} onPick=${pickParent}>
              <option value="">ไม่ผูกกับเป้าหมาย</option>
              ${m.bigs.map((b) => html`<optgroup label=${b.title}>${m.kids(b.id).flatMap((k) => [k, ...m.kids(k.id)])
                .filter((g) => span(g)[1] >= s.today || g.id === f.parent)
                .map((g) => html`<option value=${g.id}>${g.level === 'week' ? `สัปดาห์ ${D.fmtWeek(g.period)} · ` : `${D.fmtMonth(g.period)} · `}${g.title}</option>`)}</optgroup>`)}
            <//>
            <${Choice} legend="เมื่อไร" name="when" value=${f.when} onPick=${(when) => up({ when })}
              options=${[['once', 'วันเดียว'], ['daily', 'ทุกวัน'], ['days', 'เลือกวัน']]} />
            ${f.when === 'once' && html`
              <label class="field"><span>วันที่</span><input type="date" value=${f.date} min=${range?.[0]} max=${range?.[1]} onInput=${(e) => up({ date: e.currentTarget.value })} /></label>`}
            ${f.when === 'days' && html`
              <fieldset class="field"><legend>วันที่ทำ</legend><div class="seg seven">
                ${D.DAYS.map((d, i) => html`<label class="opt"><input type="checkbox" checked=${f.days.includes(i + 1)} aria-label=${D.DAY_NAMES[i]}
                  onChange=${() => up({ days: f.days.includes(i + 1) ? f.days.filter((x) => x !== i + 1) : [...f.days, i + 1] })} /><span>${d}</span></label>`)}
              </div></fieldset>`}
            ${f.when !== 'once' && html`<p class="hint">${goal ? `ทำซ้ำถึง ${D.fmtDay(span(goal)[1])} ตามช่วงของเป้าหมาย` : 'ทำซ้ำไปเรื่อย ๆ จนกว่าจะเลิก'}</p>`}`}

          ${kind === 'month' && html`
            ${!old && html`<${Select} label="อยู่ใต้ภาพใหญ่" value=${f.parent} onPick=${pickParent}>${m.bigs.map((b) => html`<option value=${b.id}>${b.title}</option>`)}<//>`}
            <${Select} label="เดือน" value=${f.period} onPick=${(period) => up({ period })}>
              ${monthOptions(D.monthStart(s.today), 24, f.period).map((p) => html`<option value=${p}>${D.fmtMonth(p, true)}</option>`)}<//>`}

          ${kind === 'week' && !old && html`
            <${Select} label="อยู่ใต้เป้าหมายเดือน" value=${f.parent} onPick=${pickParent}>
              ${m.bigs.map((b) => html`<optgroup label=${b.title}>${m.kids(b.id).filter((k) => span(k)[1] >= s.today || k.id === f.parent)
                .map((k) => html`<option value=${k.id}>${D.fmtMonth(k.period)} · ${k.title}</option>`)}</optgroup>`)}<//>
            <${Select} label="สัปดาห์" value=${f.period} onPick=${(period) => up({ period })}>
              ${openWeeks(m, f.parent, s.today).map((w) => html`<option value=${w}>${D.fmtWeek(w)}</option>`)}<//>
            ${openWeeks(m, f.parent, s.today).filter((w) => w > f.period).length > 0 && html`
              <label class="check"><input type="checkbox" checked=${f.fill} onChange=${(e) => up({ fill: e.currentTarget.checked })} />ใส่ให้ทุกสัปดาห์ที่เหลือของเดือนด้วย</label>`}`}

          ${kind === 'big' && html`
            <${Select} label="ภายใน" value=${f.period} onPick=${(period) => up({ period })}>
              ${monthOptions(D.monthStart(s.today), 120, f.period).map((p) => html`<option value=${p}>${D.fmtMonth(p, true)}</option>`)}<//>`}

          <${Choice} legend="ของใคร" name="owner" value=${f.owner} onPick=${(owner) => up({ owner })}
            options=${[[me.id, 'ฉัน', side(s.members, me.id)], [partner.id, label(partner.id), side(s.members, partner.id)], [null, kind === 'task' ? 'ด้วยกัน' : 'ทั้งคู่', 'both']]} />

          ${kind === 'task' && html`
            <label class="field"><span>เตือนตอน <small>เว้นว่างได้</small></span>
              <span class="time-row"><input type="time" value=${f.remind} onInput=${(e) => up({ remind: e.currentTarget.value })} />
              ${f.remind && html`<button type="button" class="link" onClick=${() => up({ remind: '' })}>ไม่เตือน</button>`}</span></label>`}

          <p class="problem" role="alert">${problem}</p>
          ${old && html`<button type="button" class="link danger" onClick=${() => setAsking(true)}>${kind === 'task' ? (running ? 'เลิกหรือลบงานนี้' : 'ลบงานนี้') : 'ลบเป้าหมายนี้'}</button>`}
        </form>`}
    <//>`;
}

function countUnder(m, id) {
  return m.tasksOf(id).length + m.kids(id).reduce((n, k) => n + 1 + countUnder(m, k.id), 0);
}
