// The week as a board: a list for every day, a card for every task.
import { html, useEffect, useMemo, useRef, useState } from '../lib/vendor.js';
import * as D from './dates.js';
import { isOnce } from './tree.js';
import { Lanes, bringForward, carryCards } from './board.js';
import { Disc, Icon, Slot, Strip, failed, side, toast } from './parts.js';
import * as store from './store.js';

export const repeatText = (t) =>
  isOnce(t) ? '' : t.weekdays.length === 7 ? 'ทุกวัน' : 'ทุก ' + [...t.weekdays].sort().map((d) => D.DAYS[d - 1]).join(' ');

export const ALL = [1, 2, 3, 4, 5, 6, 7];

function Card({ t, day, s, m, me, label, open, late }) {
  const done = m.doneOn(t, day);
  const mine = !t.owner_id || t.owner_id === me.id;
  const poke = () => store.nudge(t).then((r) => toast({
    sent: `สะกิด ${label(t.owner_id)} แล้ว`,
    already: 'เพิ่งสะกิดไป รออีกสักพัก',
    no_device: `${label(t.owner_id)} ยังไม่ได้เปิดแจ้งเตือน`,
    not_due: 'งานนี้เสร็จไปแล้ว',
  }[r]), failed);
  const where = m.path(t).slice(-2).join(' › ') || repeatText(t);
  return html`
    <li class="card ${done ? 'done' : ''}" data-card=${isOnce(t) && !done ? t.id : undefined}>
      <button type="button" class="card-main" onClick=${() => open({ kind: 'task', task: t })}>
        <${Strip} members=${s.members} id=${t.owner_id} />
        <span class="card-title">${t.title}</span>
        ${done ? html`<span class="meta">${!t.owner_id && label(done.done_by) + ' '}${D.timeIn(s.tz, done.done_at)}</span>`
          : (late || t.remind_at || where) && html`
            <span class="meta">
              ${late && html`<span class="late">ค้างจาก${D.DAY_NAMES[D.weekday(day) - 1]} ${D.fmtDay(day)}</span>`}
              ${!late && t.remind_at && html`<span class="at"><${Icon} name="clock" size=${16} />${t.remind_at.slice(0, 5)}</span>`}
              ${!late && where && html`<span class="where">${where}</span>`}
            </span>`}
      </button>
      ${late && html`<button type="button" class="side-btn" onClick=${() => store.editTask(t, { start_on: s.today, end_on: s.today }).catch(failed)}>ย้ายมาวันนี้</button>`}
      ${!mine && !done && day === s.today
        ? html`<button type="button" class="side-btn" onClick=${poke}><${Icon} name="bell" size=${16} />สะกิด</button>`
        : html`<${Slot} by=${done && side(s.members, done.done_by)} owner=${side(s.members, t.owner_id)} title=${t.title}
            onTick=${mine && day <= s.today ? () => store.tick(t, day).catch(failed) : null} />`}
    </li>`;
}

/** Type a name, press add, type the next one. Everything else can wait for the full form. */
function QuickAdd({ day, s, me, partner, label, open }) {
  const [f, setF] = useState(null);
  const input = useRef();
  const showing = !!f;
  useEffect(() => { if (showing) { input.current.focus(); input.current.scrollIntoView({ block: 'nearest' }); } }, [showing]);
  if (!f) return html`<button type="button" class="add" onClick=${() => setF({ title: '', owner: me.id })}><${Icon} name="plus" size=${20} />เพิ่มการ์ด</button>`;

  const title = f.title.trim();
  const save = (e) => {
    e.preventDefault();
    input.current.focus();
    if (!title) return;
    store.addTask({
      id: crypto.randomUUID(), title, owner_id: f.owner, goal_id: null, start_on: day, end_on: day, weekdays: ALL, remind_at: null,
    }).catch(failed);
    setF({ ...f, title: '' });
  };
  return html`
    <form class="quick" onSubmit=${save} onKeyDown=${(e) => e.key === 'Escape' && setF(null)}>
      <input type="text" ref=${input} maxlength="120" autocomplete="off" enterkeyhint="done" aria-label="ชื่อการ์ด" placeholder="จะทำอะไร"
        value=${f.title} onInput=${(e) => setF({ ...f, title: e.currentTarget.value })} />
      <div class="seg" role="radiogroup" aria-label="ของใคร">
        ${[[me.id, 'ฉัน'], [partner.id, label(partner.id)], [null, 'ด้วยกัน']].map(([id, text]) => html`
          <label class="opt"><input type="radio" name=${'who' + day} checked=${f.owner === id} onChange=${() => setF({ ...f, owner: id })} />
            <span><i class="strip ${side(s.members, id)}"></i>${text}</span></label>`)}
      </div>
      <div class="quick-foot">
        <button type="submit" class="btn">เพิ่ม</button>
        <button type="button" class="link" onClick=${() => { setF(null); open({ kind: 'task', date: day, title, owner: f.owner }); }}>ตั้งเวลา ทำซ้ำ</button>
        <button type="button" class="icon-btn" aria-label="ปิดช่องเพิ่ม" onClick=${() => setF(null)}><${Icon} name="close" /></button>
      </div>
    </form>`;
}

function DayList({ day, ...common }) {
  const { s, m, me, partner, label } = common;
  const tasks = m.onDay(day);
  const groups = [me.id, null, partner.id].map((id) => [id, tasks.filter((t) => (t.owner_id ?? null) === id)]);
  const left = (list) => list.filter((t) => !m.doneOn(t, day)).length;
  const late = day === s.today ? m.overdue(me.id, s.today) : [];
  const near = { '-1': 'เมื่อวาน', 0: 'วันนี้', 1: 'พรุ่งนี้' }[D.diffDays(s.today, day)];
  const open = day >= s.today;
  return html`
    <section class="lane" data-lane=${day} data-day=${open ? day : undefined} aria-label=${D.fmtFull(day)}>
      <header class="lane-head">
        <h2>${near ?? D.DAY_NAMES[D.weekday(day) - 1]}</h2>
        <span class="grow">${near ? D.fmtFull(day) : D.fmtDay(day)}</span>
        ${tasks.length > 0 && html`<b>${left(tasks) ? `${open ? 'เหลือ' : 'ไม่ได้ทำ'} ${left(tasks)}` : 'ครบแล้ว'}</b>`}
      </header>
      ${tasks.length > 0 && html`
        <p class="tally">${groups.map(([id, list]) => list.length > 0 && html`
          <${Strip} members=${s.members} id=${id}>${id ? label(id) : 'ด้วยกัน'} <span class="num">${list.length - left(list)}/${list.length}</span><//>`)}</p>`}
      <ul class="cards">
        ${late.map((t) => html`<${Card} key=${t.id} ...${common} t=${t} day=${t.start_on} late />`)}
        ${groups.flatMap(([, list]) => list).map((t) => html`<${Card} key=${t.id} ...${common} t=${t} day=${day} />`)}
        ${!tasks.length && !late.length && html`<li class="none">${open ? 'ยังไม่มีการ์ด' : 'ไม่มีงานที่ตั้งไว้'}</li>`}
      </ul>
      ${open && html`<${QuickAdd} key=${day} ...${common} day=${day} />`}
    </section>`;
}

export function Today({ banner, ...common }) {
  const { s, m } = common;
  const [day, setDay] = useState(s.today);
  const root = useRef();
  const days = useMemo(() => D.weekDays(day), [D.monday(day)]);
  const [one, two] = s.members;
  const done = m.week(days);
  const week = { '-7': 'สัปดาห์ก่อน', 0: 'สัปดาห์นี้', 7: 'สัปดาห์หน้า' }[D.diffDays(D.monday(s.today), days[0])] ?? days[0].slice(0, 4);
  const show = (d) => { setDay(d); bringForward(d); };

  const first = useRef(true);
  useEffect(() => { // past midnight, move on with the day
    if (first.current) first.current = false; else show(s.today);
  }, [s.today]);

  const now = useRef();
  now.current = common;
  useEffect(() => carryCards(root.current, (id, to) => {
    const t = now.current.s.tasks.find((x) => x.id === id);
    if (!t) return;
    store.editTask(t, { start_on: to, end_on: to }).then(() => toast(`ย้ายไป${D.fmtFull(to)}แล้ว`), failed);
  }), []);

  return html`
    <div class="board" ref=${root}>
      <header class="bar-top">
        <div class="grow">
          <h1>${D.fmtWeek(days[0])}</h1>
          <p>${week}${done != null && ` · ทำแล้ว ${done}%`}</p>
        </div>
        ${day !== s.today && html`<button type="button" class="link" onClick=${() => show(s.today)}>กลับมาวันนี้</button>`}
        <button type="button" class="icon-btn" aria-label="สัปดาห์ก่อน" onClick=${() => setDay(D.addDays(day, -7))}><${Icon} name="left" /></button>
        <button type="button" class="icon-btn" aria-label="สัปดาห์ถัดไป" onClick=${() => setDay(D.addDays(day, 7))}><${Icon} name="right" /></button>
      </header>
      ${banner}
      <nav class="tabs-top seven" aria-label="วัน">
        ${days.map((d, i) => html`
          <button type="button" key=${d} class="tab ${d === s.today ? 'now' : ''}" data-day=${d >= s.today ? d : undefined}
            aria-current=${d === day ? 'true' : undefined} aria-label=${D.fmtFull(d)} onClick=${() => show(d)}>
            <span>${D.DAYS[i]}</span>
            <${Disc} a=${m.dayOf(one.id, d)} b=${m.dayOf(two.id, d)} />
            <b>${Number(d.slice(8))}</b>
          </button>`)}
      </nav>
      <${Lanes} key=${days[0]} at=${day} onAt=${setDay}>
        ${days.map((d) => html`<${DayList} key=${d} day=${d} ...${common} />`)}
        <button type="button" class="lane-end" onClick=${() => setDay(D.addDays(days[0], 7))}>สัปดาห์ถัดไป<${Icon} name="right" /></button>
      <//>
    </div>`;
}
