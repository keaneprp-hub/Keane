// Small pieces every screen uses.
import { html, useEffect, useRef, useState } from '../lib/vendor.js';

const PATHS = {
  lists: '<rect x="4" y="4.5" width="6.5" height="15" rx="1.5"/><rect x="13.5" y="4.5" width="6.5" height="9" rx="1.5"/>',
  dots: '<circle cx="6" cy="6" r="1.5"/><circle cx="12" cy="6" r="1.5"/><circle cx="18" cy="6" r="1.5"/><circle cx="6" cy="12" r="1.5"/><circle cx="12" cy="12" r="1.5"/><circle cx="18" cy="12" r="1.5"/><circle cx="6" cy="18" r="1.5"/><circle cx="12" cy="18" r="1.5"/><circle cx="18" cy="18" r="1.5"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  left: '<path d="M15 5l-7 7 7 7"/>',
  right: '<path d="M9 5l7 7-7 7"/>',
  down: '<path d="M5 9l7 7 7-7"/>',
  close: '<path d="M6 6l12 12M18 6L6 18"/>',
  check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
  tasks: '<path d="M4 7l1.5 1.5L8.5 5.5M4 17l1.5 1.5L8.5 15.5M12.5 7H20M12.5 17H20"/>',
  bell: '<path d="M6 9a6 6 0 0112 0c0 6 2.5 7 2.5 7h-17S6 15 6 9M10 20a2.2 2.2 0 004 0"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/>',
  repeat: '<path d="M4 11V9a3 3 0 013-3h12M16 3l3 3-3 3M20 13v2a3 3 0 01-3 3H5M8 21l-3-3 3-3"/>',
  gear: '<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>',
  pen: '<path d="M4 20l1-4L16.5 4.5a2 2 0 013 3L8 19l-4 1zM14.5 6.5l3 3"/>',
  share: '<path d="M12 15V4M8.5 7L12 3.5 15.5 7M7 11H5.5v9h13v-9H17"/>',
};
export const Icon = ({ name, size = 20 }) => html`
  <svg class="icon" width=${size} height=${size} viewBox="0 0 24 24" aria-hidden="true"
    dangerouslySetInnerHTML=${{ __html: PATHS[name] }}></svg>`;

/** A day in one mark: one half each, filling from the bottom. null = nothing planned. */
export const Disc = ({ a, b }) => html`
  <span class="disc" aria-hidden="true">
    ${[a, b].map((v, i) => html`
      <span class="half p${i + 1} ${v == null ? 'free' : ''}"><i style=${{ transform: `scaleY(${v || 0})` }}></i></span>`)}
  </span>`;

/** Who something belongs to, as a class: p1, p2 or both. */
export const side = (members, id) => {
  const m = members.find((x) => x.id === id);
  return m ? 'p' + m.slot : 'both';
};
/** The coloured strip on top of a card, and the same strip with a name next to it. */
export const Strip = ({ members, id, children }) => html`
  <span class="tag"><i class="strip ${side(members, id)}"></i>${children}</span>`;

/** How far, and how much of it each person did. */
export const Bar = ({ value, members }) => html`
  <span class="bar" role="img" aria-label=${pct(value)}>
    ${members.map((m) => value.by[m.id] ? html`<i class="p${m.slot}" style=${{ width: value.by[m.id] * 100 + '%' }}></i>` : null)}
  </span>`;
export const pct = (v) => Math.round(v.p * 100) + '%';

/**
 * Where a magnet goes. Empty, the ring says whose turn it is; done, it holds the
 * magnet of whoever did it. Without onTick it only shows the state.
 */
export function Slot({ by, owner, title, onTick, text }) {
  const was = useRef(by);
  useEffect(() => { if (!by) was.current = null; }, [by]);
  const inside = html`<span class="ring">${!by && text}</span>
    ${by && html`<span class="magnet ${by} ${was.current ? '' : 'land'}">${text ?? html`<${Icon} name="check" size=${16} />`}</span>`}`;
  return onTick
    ? html`<button type="button" class="slot ${owner}" aria-pressed=${by ? 'true' : 'false'} aria-label=${title} onClick=${onTick}>${inside}</button>`
    : html`<span class="slot ${owner} still" role="img" aria-label=${title + (by ? ' เสร็จแล้ว' : ' ยังไม่เสร็จ')}>${inside}</span>`;
}

/** A sheet from the bottom. The browser handles focus, Esc and the back gesture. */
export function Sheet({ title, onClose, children, footer }) {
  const ref = useRef();
  const gone = useRef(false); // replaced by another sheet, so its closing is nobody's business
  useEffect(() => {
    const d = ref.current;
    d.showModal();
    return () => { gone.current = true; if (d.open) d.close(); };
  }, []);
  const shut = () => ref.current.close();
  return html`
    <dialog class="sheet" ref=${ref} onClose=${() => !gone.current && onClose()} aria-label=${title}
      onClick=${(e) => e.target === ref.current && shut()}>
      <div class="sheet-in">
        <header class="sheet-head">
          <h2>${title}</h2>
          <button type="button" class="icon-btn" aria-label="ปิด" onClick=${shut}><${Icon} name="close" size=${22} /></button>
        </header>
        <div class="sheet-body">${children}</div>
        ${footer && html`<footer class="sheet-foot">${footer}</footer>`}
      </div>
    </dialog>`;
}

/** One choice out of a few. options: [[value, label, class?]] */
export const Choice = ({ legend, name, value, options, onPick }) => html`
  <fieldset class="field">
    ${legend && html`<legend>${legend}</legend>`}
    <div class="seg">
      ${options.map(([v, text, cls]) => html`
        <label class="opt"><input type="radio" name=${name} checked=${value === v} onChange=${() => onPick(v)} />
          <span>${cls && html`<i class="strip ${cls}"></i>`}${text}</span></label>`)}
    </div>
  </fieldset>`;

export const Switch = ({ label, note, checked, onChange, disabled }) => html`
  <label class="switch">
    <span class="grow">${label}${note && html`<small>${note}</small>`}</span>
    <input type="checkbox" role="switch" checked=${checked} disabled=${disabled} onChange=${(e) => onChange(e.currentTarget.checked)} />
  </label>`;

// ---------------------------------------------------------------- short messages

let say = () => {};
export const toast = (text) => say(text);
export const failed = (e) => {
  console.warn(e);
  toast(navigator.onLine ? 'บันทึกไม่ได้ ลองใหม่อีกครั้ง' : 'ไม่มีอินเทอร์เน็ต ยังไม่ได้บันทึก');
};
export function Toasts() {
  const [msg, setMsg] = useState(null);
  const ref = useRef();
  say = (text) => setMsg({ text, at: Date.now() });
  useEffect(() => {
    if (!msg) return;
    // As a popover it sits above an open sheet; older phones just show it underneath.
    if (ref.current.hidePopover) { ref.current.hidePopover(); ref.current.showPopover(); }
    const t = setTimeout(() => setMsg(null), 3200);
    return () => clearTimeout(t);
  }, [msg]);
  return html`<div class="toast ${msg ? 'show' : ''}" ref=${ref} popover="manual" role="status">${msg?.text}</div>`;
}
