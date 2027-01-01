// Lists side by side, one in front at a time, with a row of tabs above them.
import { html, useRef } from '../lib/vendor.js';

const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
const lane = (root, key) => root?.querySelector(`[data-lane="${key}"]`);

let going = { until: 0 }; // on the way to a list someone asked for; the ones it passes are not in front
export function bringForward(key) {
  going = { key, until: Date.now() + 700 };
  lane(document, key)?.scrollIntoView({ inline: 'center', block: 'nearest', behavior: calm() ? 'instant' : 'smooth' });
}

/** `at` is the list in front when this first shows; `onAt` hears about every swipe. */
export function Lanes({ at, onAt, children }) {
  const box = useRef();
  const front = useRef();
  front.current = at;
  const spot = (el, x) => Math.max(0, Math.min(el.scrollWidth - el.clientWidth, x.offsetLeft - (el.clientWidth - x.offsetWidth) / 2));
  const place = (el) => {
    if (!el || box.current === el) return;
    box.current = el;
    const first = lane(el, at);
    if (first) el.scrollLeft = spot(el, first);
  };
  const onScroll = () => {
    const el = box.current;
    const off = (x) => Math.abs(spot(el, x) - el.scrollLeft);
    const all = [...el.querySelectorAll('[data-lane]')];
    const best = Math.min(...all.map(off));
    // On a wide screen several lists are equally in front: keep the one that was.
    const near = all.filter((x) => off(x) <= best + 1).map((x) => x.dataset.lane);
    if (Date.now() < going.until && !near.includes(going.key)) return;
    going.until = 0;
    if (near.length && !near.includes(front.current)) onAt(near[0]);
  };
  return html`<div class="lanes" ref=${place} onScroll=${onScroll}>${children}</div>`;
}

const HOLD = 320; // ms a finger rests on a card before it comes loose
const EDGE = 36; // px from the side of the screen where the lists move along

/**
 * Cards marked data-card can be carried to anything marked data-day: a list, or a tab above.
 * A finger holds first, so swiping and scrolling keep working; a mouse just drags.
 */
export function carryCards(root, drop) {
  let card, start, timer, ghost, over, pull, pullTimer, dropped = 0;

  const aim = (x, y) => {
    const next = document.elementFromPoint(x, y)?.closest('[data-day]');
    if (next === over) return;
    if (over) delete over.dataset.over;
    over = next && next !== card.closest('[data-day]') ? next : null;
    if (over) over.dataset.over = '';
  };
  const along = (x) => {
    const dir = x < EDGE ? -1 : x > innerWidth - EDGE ? 1 : 0;
    if (dir === pull) return;
    pull = dir;
    clearInterval(pullTimer);
    if (dir) pullTimer = setInterval(() => root.querySelector('.lanes').scrollBy({ left: dir * card.offsetWidth, behavior: 'smooth' }), 600);
  };
  const follow = (x, y) => {
    ghost.style.transform = `translate(${x - start.dx}px, ${y - start.dy}px) rotate(2deg)`;
    aim(x, y);
    along(x);
  };
  const lift = () => {
    const r = card.getBoundingClientRect();
    start.dx = start.x - r.left;
    start.dy = start.y - r.top;
    ghost = card.cloneNode(true);
    ghost.classList.add('carried');
    ghost.style.width = r.width + 'px';
    document.body.append(ghost);
    card.dataset.lifted = '';
    navigator.vibrate?.(8);
    follow(start.x, start.y);
  };
  const stop = () => {
    clearTimeout(timer);
    clearInterval(pullTimer);
    if (ghost) dropped = Date.now();
    ghost?.remove();
    if (over) delete over.dataset.over;
    if (card) delete card.dataset.lifted;
    card = ghost = over = pull = null;
  };

  const on = {
    pointerdown(e) {
      if (card || e.button || e.target.closest('.slot')) return;
      card = e.target.closest('[data-card]');
      if (!card) return;
      start = { x: e.clientX, y: e.clientY, id: e.pointerId };
      if (e.pointerType !== 'mouse') timer = setTimeout(lift, HOLD);
    },
    pointermove(e) {
      if (!card || e.pointerId !== start.id) return;
      if (!ghost) {
        if (Math.hypot(e.clientX - start.x, e.clientY - start.y) < 8) return;
        if (e.pointerType !== 'mouse') return stop();
        lift();
      }
      follow(e.clientX, e.clientY);
    },
    pointerup(e) {
      if (!card || e.pointerId !== start.id) return;
      const to = ghost && over?.dataset.day;
      const id = card.dataset.card;
      stop();
      if (to) drop(id, to);
    },
    pointercancel: stop,
    // Once a card is loose the page must not scroll under the finger.
    touchmove(e) { if (ghost) e.preventDefault(); },
    contextmenu(e) { if (card) e.preventDefault(); },
    // Letting go is not a tap on the card.
    click(e) { if (Date.now() - dropped < 80) { e.preventDefault(); e.stopPropagation(); } },
  };
  const where = (type) => (['pointermove', 'pointerup', 'pointercancel'].includes(type) ? window : root);
  const how = { passive: false, capture: true };
  for (const [type, fn] of Object.entries(on)) where(type).addEventListener(type, fn, how);
  return () => {
    stop();
    for (const [type, fn] of Object.entries(on)) where(type).removeEventListener(type, fn, how);
  };
}
