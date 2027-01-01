import { html, useState } from '../lib/vendor.js';
import * as D from './dates.js';
import { isOnce, occurrences, span } from './tree.js';
import { Bar, Icon, Tick, Who, failed, pct, side } from './parts.js';
import { repeatText } from './today.js';
import * as store from './store.js';

const finish = (g, me) =>
  store.editGoal(g.id, g.done_at ? { done_at: null, done_by: null } : { done_at: new Date().toISOString(), done_by: me.id }).catch(failed);

function BigCard({ g, s, m, label, open, startOpen }) {
  const [shown, setShown] = useState(startOpen);
  const months = m.kids(g.id);
  const v = m.progress(g);
  return html`
    <section class="card">
      <div class="card-head">
        <div class="grow">
          <h2>${g.title}</h2>
          <p class="sub">ภายใน ${D.fmtMonth(g.period, true)}</p>
        </div>
        <button type="button" class="icon-btn" aria-label=${'แก้ไข ' + g.title} onClick=${() => open({ kind: 'big', goal: g })}><${Icon} name="pen" size=${18} /></button>
      </div>
      <div class="meter"><${Bar} value=${v} members=${s.members} /><b>${pct(v)}</b></div>
      <div class="card-line">
        <${Who} members=${s.members} id=${g.owner_id} label=${label} />
        <button type="button" class="link" aria-expanded=${shown ? 'true' : 'false'} onClick=${() => setShown(!shown)}>
          ${months.length ? `${months.length} เป้าหมายรายเดือน` : 'แบ่งเป็นรายเดือน'}
          <span class="turn ${shown ? 'up' : ''}"><${Icon} name="down" size=${18} /></span>
        </button>
      </div>
      ${shown && html`
        <ul class="sub-list">
          ${months.map((k) => {
            const kv = m.progress(k);
            return html`
              <li key=${k.id}><a href=${'#/goal/' + k.id}>
                <span class="grow"><span class="month">${D.fmtMonth(k.period)}</span> ${k.title}<${Bar} value=${kv} members=${s.members} /></span>
                <span class="num">${pct(kv)}</span><${Icon} name="right" size=${18} />
              </a></li>`;
          })}
          <li><button type="button" class="add" onClick=${() => open({ kind: 'month', parent: g.id })}><${Icon} name="plus" size=${18} />เพิ่มเป้าหมายเดือน</button></li>
        </ul>`}
    </section>`;
}

export function BigPicture({ s, m, label, open }) {
  return html`
    <header class="page-head">
      <div>
        <p class="sub">${m.bigs.length ? `${m.bigs.length} เป้าหมายหลัก` : 'สิ่งที่อยากไปถึงด้วยกัน'}</p>
        <h1>ภาพใหญ่</h1>
      </div>
      ${m.bigs.length > 0 && html`<button type="button" class="link" onClick=${() => open({ kind: 'big' })}>เพิ่ม</button>`}
    </header>
    ${m.bigs.length
      ? html`<div class="stack">${m.bigs.map((g, i) => html`<${BigCard} key=${g.id} ...${{ g, s, m, label, open }} startOpen=${i === 0 || !m.kids(g.id).length} />`)}</div>`
      : html`
        <section class="empty">
          <p>ตั้งเรื่องใหญ่ก่อนสักเรื่อง แล้วค่อยแบ่งเป็นเดือน สัปดาห์ และงานรายวัน</p>
          <button type="button" class="btn" onClick=${() => open({ kind: 'big' })}>ตั้งเป้าหมายแรก</button>
        </section>`}`;
}

/** One task under a goal, with a mark for every day it is planned. */
function Plan({ t, from, to, s, m, open }) {
  const days = occurrences(t, from, to);
  const owner = side(s.members, t.owner_id);
  const short = days.length <= 7;
  const done = days.filter((d) => m.doneOn(t, d)).length;
  return html`
    <li><button type="button" class="plan" onClick=${() => open({ kind: 'task', task: t })}>
      <span class="grow"><span class="dot ${owner}"></span>${t.title}${!short && html`<small>${repeatText(t)}</small>`}</span>
      ${short
        ? html`<span class="marks">${days.map((d) => {
            const c = m.doneOn(t, d);
            return html`<span class="mark ${c ? 'on ' + side(s.members, c.done_by) : ''}" role="img"
              aria-label=${D.fmtFull(d) + (c ? ' เสร็จแล้ว' : ' ยังไม่เสร็จ')}>${D.DAYS[D.weekday(d) - 1]}</span>`;
          })}</span>`
        : html`<span class="num">${done}/${days.length}</span>`}
    </button></li>`;
}

function WeekCard({ w, s, m, me, label, open, startOpen }) {
  const [shown, setShown] = useState(startOpen);
  const v = m.progress(w);
  const current = w.period === D.monday(s.today);
  const tasks = m.tasksOf(w.id);
  const [from, to] = span(w);
  return html`
    <section class="card tight ${current ? 'current' : ''}">
      <div class="week-row">
        ${m.isLeaf(w) && html`<${Tick} on=${!!w.done_at} owner=${side(s.members, w.owner_id)} title=${w.title} onTick=${() => finish(w, me)} />`}
        <button type="button" class="grow plain" aria-expanded=${shown ? 'true' : 'false'} onClick=${() => setShown(!shown)}>
          <span class="sub">${D.fmtWeek(w.period)}${current && ' · สัปดาห์นี้'}</span>
          <span class="week-title">${w.title}</span>
        </button>
        <span class="num">${pct(v)}</span>
        <span class="turn ${shown ? 'up' : ''}"><${Icon} name="down" size=${18} /></span>
      </div>
      ${shown && html`
        <${Bar} value=${v} members=${s.members} />
        <ul class="sub-list">
          ${tasks.map((t) => html`<${Plan} key=${t.id} ...${{ t, from, to, s, m, open }} />`)}
          <li class="two">
            ${to >= s.today && html`<button type="button" class="add" onClick=${() => open({ kind: 'task', parent: w.id })}><${Icon} name="plus" size=${18} />เพิ่มงาน</button>`}
            <button type="button" class="add" onClick=${() => open({ kind: 'week', goal: w })}><${Icon} name="pen" size=${16} />แก้ไข</button>
          </li>
        </ul>`}
    </section>`;
}

export function MonthView({ id, s, m, me, label, open }) {
  const g = m.goal(id);
  if (!g) return html`<section class="empty"><p>ไม่พบเป้าหมายนี้ อาจถูกลบไปแล้ว</p><a class="btn" href="#/big">กลับไปภาพใหญ่</a></section>`;
  const v = m.progress(g);
  const weeks = m.kids(g.id);
  const routines = m.tasksOf(g.id);
  const [from, to] = span(g);
  const thisWeek = D.monday(s.today);
  return html`
    <a class="back" href="#/big"><${Icon} name="left" />${m.goal(g.parent_id)?.title}</a>
    <header class="page-head slim">
      <div class="grow">
        <p class="sub">เป้าหมายรายเดือน · ${D.fmtMonth(g.period, true)}</p>
        <h1>${g.title}</h1>
      </div>
      <button type="button" class="icon-btn" aria-label="แก้ไขเป้าหมาย" onClick=${() => open({ kind: 'month', goal: g })}><${Icon} name="pen" size=${18} /></button>
    </header>
    <div class="meter top"><${Who} members=${s.members} id=${g.owner_id} label=${label} /><${Bar} value=${v} members=${s.members} /><b>${pct(v)}</b></div>

    ${m.isLeaf(g) && html`
      <section class="empty small">
        <p>แบ่งเป็นรายสัปดาห์หรือเพิ่มงานประจำ แล้วเปอร์เซ็นต์จะขยับเองตามที่ติ๊ก</p>
        <button type="button" class="link" onClick=${() => finish(g, me)}>${g.done_at ? 'ยังไม่เสร็จ' : 'ทำสำเร็จแล้ว'}</button>
      </section>`}

    ${routines.length > 0 && html`
      <section class="group">
        <h2>งานของเดือนนี้</h2>
        <div class="card tight"><ul class="sub-list flush">
          ${routines.map((t) => html`<${Plan} key=${t.id} ...${{ t, from, to, s, m, open }} />`)}
        </ul></div>
      </section>`}

    ${weeks.length > 0 && html`
      <section class="group">
        <h2>รายสัปดาห์</h2>
        <div class="stack close">${weeks.map((w) => html`<${WeekCard} key=${w.id} ...${{ w, s, m, me, label, open }} startOpen=${w.period === thisWeek} />`)}</div>
      </section>`}

    ${to >= s.today && html`
      <div class="pair">
        <button type="button" class="btn ghost" onClick=${() => open({ kind: 'week', parent: g.id })}><${Icon} name="plus" size=${18} />สัปดาห์</button>
        <button type="button" class="btn ghost" onClick=${() => open({ kind: 'task', parent: g.id })}><${Icon} name="plus" size=${18} />งานประจำ</button>
      </div>`}`;
}
