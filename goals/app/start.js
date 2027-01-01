// First open on a phone: put it on the Home Screen, enter the code, say a name.
import { html, useEffect, useState } from '../lib/vendor.js';
import { Disc, Icon } from './parts.js';
import * as push from './push.js';
import * as store from './store.js';

let installPrompt = null;
window.addEventListener('beforeinstallprompt', (e) => {
  e.preventDefault();
  installPrompt = e;
  window.dispatchEvent(new Event('can-install'));
});

const Cover = ({ title, children }) => html`
  <main class="start">
    <${Disc} a=${0.62} b=${0.8} size=${120} />
    <h1>${title}</h1>
    ${children}
  </main>`;

function Install({ skip }) {
  const [ready, setReady] = useState(!!installPrompt);
  useEffect(() => {
    const on = () => setReady(true);
    window.addEventListener('can-install', on);
    return () => window.removeEventListener('can-install', on);
  }, []);
  return html`
    <${Cover} title="วางไว้ที่หน้าจอโฮมก่อน">
      <p>เปิดจากไอคอนได้เหมือนแอพทั่วไป และรับแจ้งเตือนได้</p>
      ${push.isIOS ? html`
        <ol class="steps">
          <li>แตะปุ่มแชร์ <${Icon} name="share" size=${18} /> ใน Safari</li>
          <li>เลือก “เพิ่มไปยังหน้าจอโฮม”</li>
          <li>เปิด Goals จากไอคอน แล้วใส่รหัส</li>
        </ol>`
      : ready ? html`<button type="button" class="btn wide" onClick=${() => installPrompt.prompt()}>ติดตั้ง</button>`
      : html`
        <ol class="steps">
          <li>แตะเมนู ⋮ ของ Chrome</li>
          <li>เลือก “ติดตั้งแอป” หรือ “เพิ่มลงในหน้าจอหลัก”</li>
          <li>เปิด Goals จากไอคอน แล้วใส่รหัส</li>
        </ol>`}
      <button type="button" class="link" onClick=${skip}>ใช้ในเบราว์เซอร์ไปก่อน</button>
    <//>`;
}

const pretty = (v) => {
  const c = v.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 10);
  return c.length > 5 ? c.slice(0, 5) + '-' + c.slice(5) : c;
};

function Code() {
  const [code, setCode] = useState('');
  const [problem, setProblem] = useState('');
  const [busy, setBusy] = useState(false);
  async function go(e) {
    e.preventDefault();
    if (code.length < 11) return setProblem('รหัสมี 10 ตัว');
    setBusy(true);
    try { await store.link(code); } catch (err) { setProblem(err.message); setBusy(false); }
  }
  return html`
    <${Cover} title="Goals ของเรา">
      <p>ใส่รหัสของคุณเพื่อเชื่อมเครื่องนี้ ทำครั้งเดียว</p>
      <form onSubmit=${go}>
        <input class="code-in" type="text" inputmode="text" autocapitalize="characters" autocomplete="one-time-code" autocorrect="off" spellcheck=${false}
          aria-label="รหัส" placeholder="XXXXX-XXXXX" value=${code} onInput=${(e) => { setProblem(''); setCode(pretty(e.currentTarget.value)); e.currentTarget.value = pretty(e.currentTarget.value); }} />
        <p class="problem" role="alert">${problem}</p>
        <button type="submit" class="btn wide" disabled=${busy}>${busy ? 'กำลังเชื่อม' : 'เชื่อมเครื่องนี้'}</button>
      </form>
    <//>`;
}

export function Start() {
  const [skipped, setSkipped] = useState(() => push.installed() || !push.isPhone);
  return skipped ? html`<${Code} />` : html`<${Install} skip=${() => setSkipped(true)} />`;
}

export function Name({ me }) {
  const [name, setName] = useState('');
  const save = (e) => { e.preventDefault(); if (name.trim()) store.editMe({ name: name.trim() }).catch(() => {}); };
  return html`
    <${Cover} title="ให้เรียกคุณว่าอะไร">
      <p>ชื่อนี้จะขึ้นในแจ้งเตือนของอีกคน และ <span class="dot p${me.slot}"></span> คือสีของคุณ</p>
      <form onSubmit=${save}>
        <input type="text" maxlength="30" aria-label="ชื่อ" placeholder="ชื่อเล่น" value=${name} onInput=${(e) => setName(e.currentTarget.value)} />
        <button type="submit" class="btn wide">เริ่มเลย</button>
      </form>
    <//>`;
}
