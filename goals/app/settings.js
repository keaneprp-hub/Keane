import { html, useEffect, useState } from '../lib/vendor.js';
import { Icon, Switch, failed, side, toast } from './parts.js';
import * as push from './push.js';
import * as store from './store.js';

/** Notification state of this phone, and the one button that changes it. */
export function usePush() {
  const [state, setState] = useState(null);
  useEffect(() => { push.status().then(setState); }, []);
  const turnOn = () => push.enable().then((r) => {
    setState(r);
    if (r === 'on') store.get().status === 'ready' && push.test().catch(() => {});
    else if (r === 'blocked') toast('เครื่องนี้ปิดแจ้งเตือนไว้ เปิดได้ในการตั้งค่าของเครื่อง');
  }).catch((e) => { console.warn(e); toast('เปิดแจ้งเตือนไม่ได้ ลองใหม่อีกครั้ง'); });
  const turnOff = () => push.disable().then(() => setState('off')).catch(failed);
  return { state, turnOn, turnOff };
}

const WHY = {
  install: 'บน iPhone ต้องเพิ่มแอพไว้ที่หน้าจอโฮมก่อน: แตะปุ่มแชร์ใน Safari แล้วเลือก “เพิ่มไปยังหน้าจอโฮม”',
  blocked: 'เครื่องนี้ปิดแจ้งเตือนของแอพไว้ เปิดได้ในการตั้งค่าของเครื่อง',
  none: 'เบราว์เซอร์นี้ไม่รองรับแจ้งเตือน',
};

const Time = ({ label, value, onPick }) => html`
  <input type="time" class="time" aria-label=${label} value=${value.slice(0, 5)} onChange=${(e) => e.currentTarget.value && onPick(e.currentTarget.value)} />`;

export function Settings({ s, me, partner, label, pushState }) {
  const [name, setName] = useState(me.name);
  const [code, setCode] = useState(null);
  const [leaving, setLeaving] = useState(false);
  const save = (patch) => store.editMe(patch).catch(failed);
  const on = pushState.state === 'on';
  const them = label(partner.id);

  const make = (id) => store.makeCode(id).then((text) => setCode({ id, text })).catch(failed);
  const url = new URL('.', location.href).href.split('#')[0];
  const send = () => {
    const text = `Goals ของเรา\n1. เปิด ${url} ในมือถือ\n2. เพิ่มไว้ที่หน้าจอโฮม แล้วเปิดจากไอคอน\n3. ใส่รหัส ${code.text} (ใช้ได้ครั้งเดียว ภายใน 24 ชั่วโมง)`;
    if (navigator.share) navigator.share({ text }).catch(() => {});
    else navigator.clipboard.writeText(text).then(() => toast('คัดลอกแล้ว'), () => {});
  };

  return html`
    <div class="page">
      <header class="bar-top"><div class="grow"><h1>ตั้งค่า</h1><p>ของเครื่องนี้และของเราสองคน</p></div></header>
      <section class="panel">
        <label class="field"><span>ชื่อที่ ${them} จะเห็น</span>
          <input type="text" maxlength="30" value=${name} onInput=${(e) => setName(e.currentTarget.value)}
            onBlur=${() => name.trim() && name.trim() !== me.name && save({ name: name.trim() })} /></label>
        <p class="hint"><i class="strip ${side(s.members, me.id)}"></i>สีแม่เหล็กของคุณ</p>
      </section>

      <section class="panel">
        <h2>แจ้งเตือนเครื่องนี้</h2>
        ${on
          ? html`<div class="two"><button type="button" class="btn ghost" onClick=${() => push.test().then(() => toast('ส่งแล้ว รอสักครู่'), failed)}>ลองส่ง</button>
              <button type="button" class="btn ghost" onClick=${pushState.turnOff}>ปิด</button></div>`
          : WHY[pushState.state]
            ? html`<p class="hint">${WHY[pushState.state]}</p>`
            : html`<button type="button" class="btn wide" onClick=${pushState.turnOn}>เปิดแจ้งเตือน</button>`}
      </section>

      <section class="panel">
        <h2>เตือนเรื่องอะไรบ้าง</h2>
        <${Switch} label=${`เมื่อ ${them} ทำเสร็จ`} checked=${me.notify_done} onChange=${(v) => save({ notify_done: v })} />
        <div class="with-time">
          <${Switch} label="เช้า" note="วันนี้มีอะไรบ้าง" checked=${me.morning_on} onChange=${(v) => save({ morning_on: v })} />
          ${me.morning_on && html`<${Time} label="เวลาเตือนเช้า" value=${me.morning_at} onPick=${(v) => save({ morning_at: v })} />`}
        </div>
        <div class="with-time">
          <${Switch} label="เย็น" note="ใครเสร็จแล้ว ใครยังเหลือ" checked=${me.evening_on} onChange=${(v) => save({ evening_on: v })} />
          ${me.evening_on && html`<${Time} label="เวลาเตือนเย็น" value=${me.evening_at} onPick=${(v) => save({ evening_at: v })} />`}
        </div>
      </section>

      <section class="panel">
        <h2>เครื่องของเรา</h2>
        <p class="hint">${!partner.user_id ? `${them} ยังไม่ได้เชื่อมเครื่อง สร้างรหัสแล้วส่งให้ได้เลย`
          : s.devices[partner.id] ? `${them} เปิดแจ้งเตือนแล้ว` : `${them} เชื่อมเครื่องแล้ว แต่ยังไม่ได้เปิดแจ้งเตือน`}</p>
        ${code && html`
          <div class="code">
            <span>รหัสของ ${code.id === me.id ? 'ฉัน' : them}</span><output>${code.text}</output>
            <button type="button" class="link" onClick=${send}><${Icon} name="share" size=${18} />ส่งวิธีเข้าใช้</button>
            <small>ใช้ได้ครั้งเดียว ภายใน 24 ชั่วโมง</small>
          </div>`}
        <div class="two">
          <button type="button" class="btn ghost" onClick=${() => make(partner.id)}>รหัสให้ ${them}</button>
          <button type="button" class="btn ghost" onClick=${() => make(me.id)}>รหัสเครื่องใหม่ของฉัน</button>
        </div>
      </section>

      ${leaving
        ? html`<div class="panel ask"><p>ออกแล้วต้องใช้รหัสใหม่เพื่อกลับเข้ามา ข้อมูลยังอยู่ครบ</p>
            <button type="button" class="btn wide danger" onClick=${async () => { await push.disable().catch(() => {}); store.unlink(); }}>ออกจากเครื่องนี้</button>
            <button type="button" class="btn wide ghost" onClick=${() => setLeaving(false)}>อยู่ต่อ</button></div>`
        : html`<button type="button" class="link danger" onClick=${() => setLeaving(true)}>ออกจากเครื่องนี้</button>`}
    </div>`;
}
