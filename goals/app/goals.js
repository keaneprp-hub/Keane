// ภาพใหญ่ as boards: a list for every month, a card for every week or routine.
import { html, useState } from '../lib/vendor.js';
import * as D from './dates.js';
import { hundred, occurrences, span } from './tree.js';
import { Lanes, bringForward } from './board.js';
import { Bar, Icon, Sheet, Slot, Strip, failed, pct, side } from './parts.js';
import { repeatText } from './today.js';
import * as store from './store.js';

const finish = (g, me) =>
  store.editGoal(g.id, g.done_at ? { done_at: null, done_by: null } : { done_at: new Date().toISOString(), done_by: me.id }).catch(failed);

/** The cover: a hundred places, one magnet for every percent, in the colour of whoever got it there. */
function Cover({ value, members, label }) {
  const cells = hundred(value, members);
  const said = members.filter((x) => value.by[x.id]).map((x) => `${label(x.id)} ${Math.round(value.by[x.id] * 100)}%`).join(' ');
  return html`
    <span class="cover" role="img" aria-label=${`ทำแล้ว ${pct(value)} ${said}`}>
      ${cells.map((slot) => html`<i class=${slot ? 'p' + slot : ''}></i>`)}
    </span>`;
}

export function Boards({ s, m, label, open }) {
  return html`
    <div class="page">
      <header class="bar-top">
        <div class="grow">
          <h1>ภาพใหญ่</h1>
          <p>${m.bigs.length ? 'แม่เหล็กหนึ่งเม็ดคือ 1% ที่ทำไปแล้ว' : 'เรื่องที่อยากไปถึงด้วยกัน'}</p>
        </div>
      </header>
      <div class="tiles">
        ${m.bigs.map((g) => {
          const v = m.progress(g);
          return html`
            <a class="tile" key=${g.id} href=${'#/big/' + g.id}>
              <${Cover} value=${v} members=${s.members} label=${label} />
              <span class="tile-text">
                <span class="grow">
                  <${Strip} members=${s.members} id=${g.owner_id} />
                  <strong>${g.title}</strong>
                  <span class="meta">ภายใน ${D.fmtMonth(g.period, true)}</span>
                </span>
                <b>${pct(v)}</b>
              </span>
            </a>`;
        })}
        ${!m.bigs.length && html`
          <div class="tile">
            <${Cover} value=${{ p: 0, by: {} }} members=${s.members} label=${label} />
            <p class="tile-text">ตั้งเรื่องใหญ่ก่อนหนึ่งเรื่อง แล้วค่อยแบ่งเป็นเดือน สัปดาห์ และงานรายวัน ทำไปเท่าไร แม่เหล็กของแต่ละคนจะขึ้นบนปกนี้</p>
          </div>`}
        <button type="button" class="tile-add" onClick=${() => open({ kind: 'big' })}><${Icon} name="plus" />เพิ่มภาพใหญ่</button>
      </div>
    </div>`;
}

/** Every planned day of some tasks as small magnets: who did it, or nobody yet. */
function Spots({ tasks, from, to, s, m }) {
  const all = tasks.flatMap((t) => occurrences(t, from, to).map((d) => ({ d, by: m.doneOn(t, d)?.done_by }))).sort((a, b) => a.d.localeCompare(b.d));
  if (!all.length) return null;
  const done = all.filter((x) => x.by).length;
  return html`
    <span class="meta"><span class="at"><${Icon} name="tasks" size=${16} />${done}/${all.length}</span>
      ${all.length <= 14 && html`<span class="spots">${all.map((x) => html`<i class=${x.by ? side(s.members, x.by) : ''}></i>`)}</span>`}</span>`;
}

function WeekCard({ w, s, m, me, open }) {
  const [from, to] = span(w);
  const leaf = m.isLeaf(w);
  return html`
    <li class="card ${w.done_at || m.progress(w).p === 1 ? 'done' : ''}">
      <button type="button" class="card-main" onClick=${() => open({ kind: 'card', id: w.id })}>
        <${Strip} members=${s.members} id=${w.owner_id} />
        <span class="meta top">${D.fmtWeek(w.period)}${w.period === D.monday(s.today) && html` <b>สัปดาห์นี้</b>`}</span>
        <span class="card-title">${w.title}</span>
        <${Spots} tasks=${m.tasksOf(w.id)} ...${{ from, to, s, m }} />
      </button>
      ${leaf && html`<${Slot} by=${w.done_at && side(s.members, w.done_by)} owner=${side(s.members, w.owner_id)} title=${w.title} onTick=${() => finish(w, me)} />`}
    </li>`;
}

function MonthList({ g, s, m, me, open }) {
  const [from, to] = span(g);
  const v = m.progress(g);
  const leaf = m.isLeaf(g);
  const live = to >= s.today;
  return html`
    <section class="lane" data-lane=${g.id} aria-label=${g.title}>
      <header class="lane-head two-line">
        <span class="grow"><span class="meta">${D.fmtMonth(g.period, true)}</span><h2>${g.title}</h2></span>
        <b>${pct(v)}</b>
        <button type="button" class="icon-btn" aria-label=${'แก้ไข ' + g.title} onClick=${() => open({ kind: 'month', goal: g })}><${Icon} name="pen" /></button>
      </header>
      <${Bar} value=${v} members=${s.members} />
      <ul class="cards">
        ${m.tasksOf(g.id).map((t) => html`
          <li class="card" key=${t.id}>
            <button type="button" class="card-main" onClick=${() => open({ kind: 'task', task: t })}>
              <${Strip} members=${s.members} id=${t.owner_id} />
              <span class="meta top"><span class="at"><${Icon} name="repeat" size=${16} />${repeatText(t) || D.fmtFull(t.start_on)}</span></span>
              <span class="card-title">${t.title}</span>
              <${Spots} tasks=${[t]} ...${{ from, to, s, m }} />
            </button>
          </li>`)}
        ${m.kids(g.id).map((w) => html`<${WeekCard} key=${w.id} ...${{ w, s, m, me, open }} />`)}
        ${leaf && html`
          <li class="none">แบ่งเป็นสัปดาห์หรือเพิ่มงานประจำ แล้วเปอร์เซ็นต์จะขยับตามที่ทำ
            <button type="button" class="link" onClick=${() => finish(g, me)}>${g.done_at ? 'ยังไม่เสร็จ' : 'ทำสำเร็จแล้ว'}</button></li>`}
      </ul>
      ${live && html`
        <div class="add-two">
          <button type="button" class="add" onClick=${() => open({ kind: 'week', parent: g.id })}><${Icon} name="plus" />สัปดาห์</button>
          <button type="button" class="add" onClick=${() => open({ kind: 'task', parent: g.id })}><${Icon} name="plus" />งานประจำ</button>
        </div>`}
    </section>`;
}

/** One big goal. `focus` is a month to start on; otherwise the first one still running. */
export function GoalBoard({ id, focus, ...common }) {
  const { s, m, open } = common;
  const g = m.goal(id);
  const months = g ? m.kids(id) : [];
  const [at, setAt] = useState(() => focus ?? (months.find((x) => span(x)[1] >= s.today) ?? months.at(-1))?.id);
  if (!g) return html`<div class="page"><section class="blank"><p>ไม่พบเป้าหมายนี้ อาจถูกลบไปแล้ว</p><a class="btn" href="#/big">กลับไปภาพใหญ่</a></section></div>`;
  const v = m.progress(g);
  const addMonth = () => open({ kind: 'month', parent: id });
  const here = months.some((x) => x.id === at) ? at : months[0]?.id;
  return html`
    <div class="board">
      <header class="bar-top">
        <a class="icon-btn back" href="#/big" aria-label="กลับไปภาพใหญ่"><${Icon} name="left" /></a>
        <div class="grow">
          <h1>${g.title}</h1>
          <p>ภายใน ${D.fmtMonth(g.period, true)} · ทำแล้ว ${pct(v)}</p>
        </div>
        <button type="button" class="icon-btn" aria-label=${'แก้ไข ' + g.title} onClick=${() => open({ kind: 'big', goal: g })}><${Icon} name="pen" /></button>
      </header>
      ${months.length > 1 && html`
        <nav class="tabs-top" aria-label="เดือน">
          ${months.map((x) => html`
            <button type="button" key=${x.id} class="tab" aria-current=${x.id === here ? 'true' : undefined}
              aria-label=${`${D.fmtMonth(x.period, true)} ${x.title}`} onClick=${() => { setAt(x.id); bringForward(x.id); }}>
              <span>${D.fmtMonth(x.period)} <b>${pct(m.progress(x))}</b></span><small>${x.title}</small>
            </button>`)}
        </nav>`}
      <${Lanes} at=${here} onAt=${setAt}>
        ${months.map((x) => html`<${MonthList} key=${x.id} ...${common} g=${x} />`)}
        ${months.length
          ? html`<button type="button" class="lane-end" onClick=${addMonth}><${Icon} name="plus" />เพิ่มเป้าหมายเดือน</button>`
          : html`
            <section class="lane">
              <p class="none">แบ่งเรื่องนี้เป็นเดือนก่อน หนึ่งเดือนคือหนึ่งลิสต์ ข้างในมีการ์ดของแต่ละสัปดาห์</p>
              <button type="button" class="add" onClick=${addMonth}><${Icon} name="plus" />เพิ่มเป้าหมายเดือน</button>
            </section>`}
      <//>
    </div>`;
}

/** The back of a week card: its tasks, with a place for a magnet on every day. */
export function CardSheet({ id, s, m, me, label, open, close }) {
  const w = m.goal(id);
  if (!w) return null;
  const [from, to] = span(w);
  const v = m.progress(w);
  const back = { kind: 'card', id };
  const tasks = m.tasksOf(id);
  return html`
    <${Sheet} title=${w.title} onClose=${close}>
      <div class="sheet-meta">
        <${Strip} members=${s.members} id=${w.owner_id}>${w.owner_id ? label(w.owner_id) : 'ทั้งคู่'}<//>
        <span class="grow">${D.fmtWeek(w.period)}</span><b>${pct(v)}</b>
      </div>
      <${Bar} value=${v} members=${s.members} />
      <ul class="checklist">
        ${tasks.map((t) => {
          const mine = !t.owner_id || t.owner_id === me.id;
          const owner = side(s.members, t.owner_id);
          return html`
            <li key=${t.id}>
              <button type="button" class="check-head" onClick=${() => open({ kind: 'task', task: t, back })}>
                <${Strip} members=${s.members} id=${t.owner_id} /><span class="grow">${t.title}</span><${Icon} name="pen" size=${16} />
              </button>
              <div class="slots">
                ${occurrences(t, from, to).map((d) => {
                  const c = m.doneOn(t, d);
                  return html`<${Slot} key=${d} by=${c && side(s.members, c.done_by)} owner=${owner} text=${D.DAYS[D.weekday(d) - 1]}
                    title=${`${t.title} ${D.fmtFull(d)}`} onTick=${mine && d <= s.today ? () => store.tick(t, d).catch(failed) : null} />`;
                })}
              </div>
            </li>`;
        })}
        ${!tasks.length && html`<li class="none">ยังไม่มีงาน จะติ๊กทั้งการ์ดเลยก็ได้ หรือเพิ่มงานเป็นรายวัน</li>`}
      </ul>
      <div class="two">
        ${to >= s.today && html`<button type="button" class="btn ghost" onClick=${() => open({ kind: 'task', parent: id, back })}><${Icon} name="plus" />เพิ่มงาน</button>`}
        <button type="button" class="btn ghost" onClick=${() => open({ kind: 'week', goal: w, back })}><${Icon} name="pen" />แก้ไขการ์ด</button>
      </div>
    <//>`;
}
