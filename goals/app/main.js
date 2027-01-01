import { html, render, useEffect, useErrorBoundary, useMemo, useState } from '../lib/vendor.js';
import * as store from './store.js';
import * as push from './push.js';
import { model } from './tree.js';
import { Icon, Toasts } from './parts.js';
import { Today } from './today.js';
import { BigPicture, MonthView } from './goals.js';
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
    const on = () => { set(location.hash); document.querySelector('.screen')?.scrollTo(0, 0); };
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
  const close = () => setSheet(null);
  const at = page === 'big' || page === 'goal' ? 'big' : 'today';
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

  return html`
    <main class="screen">
      ${page === 'goal' ? html`<${MonthView} ...${common} id=${id} />`
        : at === 'big' ? html`<${BigPicture} ...${common} />`
        : html`<${Today} ...${common} banner=${banner} />`}
    </main>
    <nav class="tabs" aria-label="เมนูหลัก">
      <a href="#/" aria-current=${at === 'today' ? 'page' : undefined}><${Icon} name="today" size=${24} />วันนี้</a>
      <button type="button" class="fab" aria-label="เพิ่ม"
        onClick=${() => common.open(page === 'goal' && m.goal(id) ? { kind: 'week', parent: id } : { kind: page === 'big' ? (m.bigs.length ? 'month' : 'big') : 'task' })}><${Icon} name="plus" size=${24} /></button>
      <a href="#/big" aria-current=${at === 'big' ? 'page' : undefined}><${Icon} name="big" size=${24} />ภาพใหญ่</a>
    </nav>
    ${sheet?.kind === 'settings' && html`<${Settings} ...${common} close=${close} pushState=${pushState} />`}
    ${sheet && sheet.kind !== 'settings' && html`<${Editor} key=${sheet.n} ...${common} draft=${sheet} close=${close} reopen=${common.open} />`}`;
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
