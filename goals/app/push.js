// Notifications on this phone.
import { db, refreshDevices } from './store.js';

const ua = navigator.userAgent;
export const isIOS = /iPhone|iPad|iPod/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1);
export const isPhone = isIOS || /Android/.test(ua);
export const installed = () => matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;

/** 'on' | 'off' | 'blocked' | 'install' (iPhone needs the Home Screen first) | 'none' */
export async function status() {
  if (!('PushManager' in window) || !('Notification' in window)) return isIOS && !installed() ? 'install' : 'none';
  if (Notification.permission === 'denied') return 'blocked';
  if (Notification.permission !== 'granted') return 'off';
  const reg = await navigator.serviceWorker.getRegistration();
  return (await reg?.pushManager.getSubscription()) ? 'on' : 'off';
}

const bytes = (b64) => Uint8Array.from(atob(b64.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));

async function register(sub) {
  const { endpoint, keys } = sub.toJSON();
  const { error } = await db.rpc('save_push_sub', { endpoint, p256dh: keys.p256dh, auth: keys.auth });
  if (error) throw error;
  await refreshDevices();
}

/** Call from a tap: browsers only show the permission question then. */
export async function enable() {
  if ((await Notification.requestPermission()) !== 'granted') return status();
  const reg = await navigator.serviceWorker.ready;
  const { data: vapid, error } = await db.rpc('vapid_public_key');
  if (error) throw error;
  await register(
    (await reg.pushManager.getSubscription()) ??
    (await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: bytes(vapid) })),
  );
  return 'on';
}

export async function disable() {
  const reg = await navigator.serviceWorker.getRegistration();
  const sub = await reg?.pushManager.getSubscription();
  if (!sub) return;
  await db.rpc('drop_push_sub', { endpoint: sub.endpoint });
  await sub.unsubscribe();
  await refreshDevices().catch(() => {});
}

/** Phones replace their address now and then, so hand over the current one on every open. */
export async function keepFresh() {
  if ((await status()) !== 'on') return;
  const reg = await navigator.serviceWorker.ready;
  await register(await reg.pushManager.getSubscription());
}

export async function test() {
  const { error } = await db.rpc('test_push');
  if (error) throw error;
}
