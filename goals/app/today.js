import { html, useState } from '../lib/vendor.js';
import * as D from './dates.js';
import { isOnce } from './tree.js';
import { Disc, Icon, Tick, failed, side, toast } from './parts.js';
import * as store from './store.js';

export const repeatText = (t) =>
  isOnce(t) ? '' : t.weekdays.length === 7 ? 'ทุกวัน' : 'ทุก ' + [...t.weekdays].sort().map((d) => D.DAYS[d - 1]).join(' ');

function Row({ t, day, s, m, me, label, open }) {
  const done = m.doneOn(t, day);
  const mine = !t.owner_id || t.owner_id === me.id;
  const isToday = day === s.today;
  const where = m.path(t).slice(-2).join(' › ') || repeatText(t);
  const tick = () => store.tick(t, day).catch(failed);
  const poke = () => store.nudge(t).then((r) => toast({
    sent: `สะกิด ${label(t.owner_id)} แล้ว`,
    already: 'เพิ่งสะกิดไป รออีกสักพัก',
    no_device: `${label(t.owner_id)} ยังไม่ได้เปิดแจ้งเตือน`,
    not_due: 'งานนี้เสร็จไปแล้ว',
  }[r]), failed);
  return html`
    <li class="row ${done ? 'done' : ''}">
      <${Tick} on=${!!done} owner=${side(s.members, t.owner_id)} title=${t.title} onTick=${mine && day <= s.today ? tick : null} />
      <button type="button" class="row-main" onClick=${() => open({ kind: 'task', task: t })}>
        <span class="row-title">${t.title}</span>
        ${where && html`<span class="row-sub">${where}</span>`}
      </button>
      ${done
        ? html`<span class="row-end">${!t.owner_id && label(done.done_by) + ' '}${D.timeIn(s.tz, done.done_at)}</span>`
        : !mine && isToday
          ? html`<button type="button" class="poke" onClick=${poke}><${Icon} name="bell" size=${16} />สะกิด</button>`
          : t.remind_at && html`<span class="row-end"><${Icon} name="clock" size=${14} />${t.remind_at.slice(0, 5)}</span>`}
    </li>`;
}

export function Today({ s, m, me, partner, label, open, banner }) {
  const [picked, setPicked] = useState(null);
  const day = picked ?? s.today;
  const pick = (d) => setPicked(d === s.today ? null : d);
  const days = D.weekDays(day);
  const [one, two] = s.members;
  const tasks = m.onDay(day);
  const groups = [
    ['ของฉัน', tasks.filter((t) => t.owner_id === me.id)],
    ['ทำด้วยกัน', tasks.filter((t) => !t.owner_id)],
    ['ของ' + label(partner.id), tasks.filter((t) => t.owner_id === partner.id)],
  ];
  const left = (list) => list.filter((t) => !m.doneOn(t, day)).length;
  const late = day === s.today ? m.overdue(me.id, s.today) : [];
  const weekPct = m.week(days);
  const near = { '-1': 'เมื่อวาน', 0: 'วันนี้', 1: 'พรุ่งนี้' }[D.diffDays(s.today, day)];
  const move = (t) => store.editTask(t, { start_on: s.today, end_on: s.today }).catch(failed);

  return html`
    <header class="page-head">
      <div>
        <p class="sub">${near ? D.fmtFull(day) : day.slice(0, 4)}</p>
        <h1>${near ?? D.fmtFull(day)}</h1>
      </div>
      ${picked && html`<button type="button" class="link" onClick=${() => setPicked(null)}>กลับมาวันนี้</button>`}
      <button type="button" class="icon-btn" aria-label="ตั้งค่า" onClick=${() => open({ kind: 'settings' })}><${Icon} name="gear" size=${22} /></button>
    </header>

    ${banner}

    <section class="week" aria-label="สัปดาห์">
      <div class="week-head">
        <button type="button" class="icon-btn" aria-label="สัปดาห์ก่อน" onClick=${() => pick(D.addDays(day, -7))}><${Icon} name="left" size=${18} /></button>
        <span>${D.fmtWeek(days[0])}${weekPct != null && html` · ทำได้ ${weekPct}%`}</span>
        <button type="button" class="icon-btn" aria-label="สัปดาห์ถัดไป" onClick=${() => pick(D.addDays(day, 7))}><${Icon} name="right" size=${18} /></button>
      </div>
      <div class="days">
        ${days.map((d, i) => html`
          <button type="button" key=${d} class="day ${d === day ? 'picked' : ''} ${d === s.today ? 'now' : ''}"
            aria-pressed=${d === day ? 'true' : 'false'} aria-label=${D.fmtFull(d)} onClick=${() => pick(d)}>
            <span>${D.DAYS[i]}</span>
            <${Disc} a=${m.dayOf(one.id, d)} b=${m.dayOf(two.id, d)} size=${28} />
            <b>${Number(d.slice(8))}</b>
          </button>`)}
      </div>
    </section>

    ${tasks.length > 0 && html`
      <section class="sum" aria-label="สรุปของวัน">
        <${Disc} a=${m.dayOf(one.id, day)} b=${m.dayOf(two.id, day)} size=${92} />
        <div class="grow">
          <p class="sum-head">${left(tasks) ? html`เหลืออีก <b>${left(tasks)}</b> จาก ${tasks.length}` : 'ครบแล้วทั้งคู่'}</p>
          <dl>
            ${[[me.id, groups[0][1]], [partner.id, groups[2][1]], [null, groups[1][1]]].map(([id, list]) => list.length > 0 && html`
              <div><dt><span class="dot ${side(s.members, id)}"></span>${id ? label(id) : 'ด้วยกัน'}</dt><dd>${list.length - left(list)}/${list.length}</dd></div>`)}
          </dl>
        </div>
      </section>`}

    ${groups.map(([name, list]) => list.length > 0 && html`
      <section class="group" key=${name}>
        <h2>${name}</h2>
        <ul class="rows">${list.map((t) => html`<${Row} key=${t.id + day} ...${{ t, day, s, m, me, label, open }} />`)}</ul>
      </section>`)}

    ${late.length > 0 && html`
      <section class="group">
        <h2>ค้างจากวันก่อน</h2>
        <ul class="rows">
          ${late.map((t) => html`
            <li class="row" key=${t.id}>
              <${Tick} on=${false} owner=${side(s.members, t.owner_id)} title=${t.title} onTick=${() => store.tick(t, t.start_on).catch(failed)} />
              <button type="button" class="row-main" onClick=${() => open({ kind: 'task', task: t })}>
                <span class="row-title">${t.title}</span><span class="row-sub">${D.fmtFull(t.start_on)}</span>
              </button>
              <button type="button" class="poke" onClick=${() => move(t)}>ย้ายมาวันนี้</button>
            </li>`)}
        </ul>
      </section>`}

    ${!tasks.length && html`
      <section class="empty">
        <p>${day < s.today ? 'วันนั้นไม่มีงานที่ตั้งไว้' : near ? `${near}ยังไม่มีงาน` : 'วันนี้ในปฏิทินยังว่าง'}</p>
        ${day >= s.today && html`<button type="button" class="btn" onClick=${() => open({ kind: 'task', date: day })}>เพิ่มงาน</button>`}
      </section>`}`;
}
