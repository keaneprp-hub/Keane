// What each notification says. Kept apart from sending so it can be tested.

export type Item = { id: number; kind: string; payload: { title?: string; shared?: boolean } };
export type Stats = {
  my_total: number;
  my_left: number;
  partner_total: number;
  partner_left: number;
  titles: string[];
};
export type Message = { title: string; body: string; tag: string; ttl: number; urgent: boolean };

const HOUR = 3600;
const list = (titles: string[], total = titles.length) =>
  titles.join(" · ") + (total > titles.length ? ` และอีก ${total - titles.length}` : "");

function rest(s: Stats): string {
  if (s.my_left === 0 && s.partner_left === 0) return "วันนี้ครบแล้วทั้งคู่";
  if (s.my_total === 0) return "";
  if (s.my_left === 0) return "ของคุณครบแล้ว";
  return `ของคุณเหลืออีก ${s.my_left} อย่าง`;
}

const lines = (...parts: string[]) => parts.filter(Boolean).join("\n");

export function compose(partner: string, items: Item[], s: Stats): Message[] {
  const out: Message[] = [];
  const title = (i: Item) => i.payload.title ?? "";

  const done = items.filter((i) => i.kind === "done");
  if (done.length) {
    out.push({
      title: done.length === 1 ? `${partner} ทำเสร็จแล้ว` : `${partner} ทำเสร็จ ${done.length} อย่าง`,
      body: lines(list(done.slice(0, 4).map(title), done.length), rest(s)),
      tag: `done-${done[0].id}`,
      ttl: 6 * HOUR,
      urgent: false,
    });
  }

  for (const i of items) {
    const base = { tag: `${i.kind}-${i.id}`, ttl: 3 * HOUR, urgent: false };
    if (i.kind === "goal") {
      out.push({ ...base, title: `${partner} ทำเป้าหมายสำเร็จ`, body: title(i), ttl: 12 * HOUR });
    } else if (i.kind === "nudge") {
      out.push({ ...base, title: `${partner} สะกิดเตือน`, body: title(i), urgent: true });
    } else if (i.kind === "task") {
      out.push({
        ...base,
        title: title(i),
        body: i.payload.shared ? `ถึงเวลาแล้ว ทำด้วยกันกับ ${partner}` : "ถึงเวลาแล้ว",
        ttl: HOUR,
        urgent: true,
      });
    } else if (i.kind === "morning" && s.my_left > 0) {
      out.push({ ...base, tag: "morning", title: `วันนี้มี ${s.my_left} อย่าง`, body: list(s.titles, s.my_left) });
    } else if (i.kind === "evening") {
      const theirs = s.partner_total === 0
        ? ""
        : s.partner_left === 0
        ? `${partner} ครบแล้ว`
        : `${partner} เหลืออีก ${s.partner_left} อย่าง`;
      const m = { ...base, tag: "evening" };
      if (s.my_left > 0) {
        out.push({ ...m, title: `วันนี้เหลืออีก ${s.my_left} อย่าง`, body: lines(list(s.titles, s.my_left), theirs) });
      } else if (s.partner_left > 0) {
        out.push({ ...m, title: theirs, body: s.my_total ? "ของคุณครบแล้ว สะกิดเตือนได้ในแอพ" : "สะกิดเตือนได้ในแอพ" });
      } else {
        out.push({ ...m, title: "วันนี้ครบแล้วทั้งคู่", body: "พักได้เลย" });
      }
    } else if (i.kind === "test") {
      out.push({ ...base, title: "แจ้งเตือนพร้อมใช้แล้ว", body: `เครื่องนี้จะรู้ทันทีเมื่อ ${partner} ทำเสร็จ`, urgent: true });
    }
  }
  return out;
}
