import { html, render, useEffect, useErrorBoundary, useMemo, useState } from '../lib/vendor.js';
import * as store from './store.js';
import * as push from './push.js';
import { model } from './tree.js';
import { Icon, Toasts } from './parts.js';
import { Today } from './today.js';
import { Boards, CardSheet, GoalBoard } from './goals.js';
import { Editor } from './edit.js';
import { Settings, usePush } from './settings.js';
import { Name, Start } from './start.js';

function useStore() {
  const [s, set] = useState(store.get());
  useEffect(() => {
    set(store.get()); // something may have arrived between the first paint and now
    return store.subscribe(set);
  }, []);
  return s;
}
function useToday(tz) {
  const [day, set] = useState(store.today());
  useEffect(() => {
    const check = () => set(store.today());
    check();
    const timer = setInterval(check, 30000);
    document.addEventListener('visibilitychange', check);
    return () => { clearInterval(timer); document.removeEventListener('visibilitychange', check); };
  }, [tz]);
  return day;
}
function useRoute() {
  const [hash, set] = useState(location.hash);
  useEffect(() => {
    const on = () => set(location.hash);
    window.addEventListener('hashchange', on);
    return () => window.removeEventListener('hashchange', on);
  }, []);
  return hash.replace(/^#\/?/, '').split('/');
}

const HUSH = 'goals-hide-push';

function Home({ s }) {
  const [page, id] = useRoute();
  const [sheet, setSheet] = useState(null);
  const [hushed, setHushed] = useState(() => !!localStorage.getItem(HUSH));
  const pushState = usePush();
  const m = useMemo(() => model(s), [s.goals, s.tasks, s.completions]);
  const me = s.members.find((x) => x.user_id === s.uid);
  const partner = s.members.find((x) => x !== me);
  const label = (who) => (who === me.id ? 'ฉัน' : who ? s.members.find((x) => x.id === who)?.name || 'แฟน' : 'ทั้งคู่');
  useEffect(() => { push.keepFresh().catch(() => {}); }, []);
  if (!me.name) return html`<${Name} me=${me} />`;

  const common = { s, m, me, partner, label, open: (x) => setSheet({ ...x, n: Date.now() }) };
  // A form opened from the back of a card returns there.
  const close = () => setSheet((was) => (was?.back ? { ...was.back, n: Date.now() } : null));
  const big = page === 'goal' ? m.goal(id)?.parent_id : page === 'big' && id;
  const at = page === 'settings' ? page : page === 'big' || page === 'goal' ? 'big' : 'today';
  const ask = pushState.state === 'off' && !hushed;
  const banner = (ask || s.offline) && html`
    <section class="banner">
      ${s.offline ? html`<p>ไม่มีอินเทอร์เน็ต กำลังแสดงข้อมูลล่าสุดที่มี</p>` : html`
        <p>เปิดแจ้งเตือน จะได้รู้เมื่อ ${label(partner.id)} ทำเสร็จ</p>
        <div class="two">
          <button type="button" class="btn" onClick=${pushState.turnOn}>เปิดแจ้งเตือน</button>
          <button type="button" class="btn ghost" onClick=${() => { localStorage.setItem(HUSH, '1'); setHushed(true); }}>ไว้ก่อน</button>
        </div>`}
    </section>`;

  const tabs = [['today', '#/', 'lists', 'วันนี้'], ['big', '#/big', 'dots', 'ภาพใหญ่'], ['settings', '#/settings', 'gear', 'ตั้งค่า']];
  return html`
    <main class="screen" key=${at + (big || '')}>
      ${at === 'settings' ? html`<${Settings} ...${common} pushState=${pushState} />`
        : big ? html`<${GoalBoard} ...${common} id=${big} focus=${page === 'goal' ? id : undefined} />`
        : at === 'big' ? html`<${Boards} ...${common} />`
        : html`<${Today} ...${common} banner=${banner} />`}
    </main>
    <nav class="nav" aria-label="เมนูหลัก">
      ${tabs.map(([key, href, icon, text]) => html`<a href=${href} aria-current=${at === key ? 'page' : undefined}><${Icon} name=${icon} />${text}</a>`)}
    </nav>
    ${sheet?.kind === 'card' ? html`<${CardSheet} key=${sheet.n} ...${common} id=${sheet.id} close=${close} />`
      : sheet && html`<${Editor} key=${sheet.n} ...${common} draft=${sheet} close=${close} />`}`;
}

function App() {
  const raw = useStore();
  const today = useToday(raw.tz);
  const s = useMemo(() => ({ ...raw, today }), [raw, today]);
  const [error] = useErrorBoundary((e) => console.error(e));
  if (error) return html`<main class="start"><h1>มีบางอย่างผิดพลาด</h1><button type="button" class="btn" onClick=${() => location.reload()}>เปิดใหม่</button></main>`;
  const linked = s.status === 'ready' && s.members.some((x) => x.user_id === s.uid);
  return html`
    ${s.status === 'out' ? html`<${Start} />` : linked ? html`<${Home} s=${s} />`
      : html`<main class="start"><p>${s.offline ? 'ต่ออินเทอร์เน็ตไม่ได้ จะลองใหม่เมื่อมีสัญญาณ' : 'กำลังเปิด'}</p></main>`}
    <${Toasts} />`;
}

store.start();
render(html`<${App} />`, document.getElementById('app'));
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch((e) => console.warn('sw', e));
