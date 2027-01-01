// deno test supabase/functions/push/message_test.ts
import { compose, type Item, type Stats } from "./message.ts";

const stats = (o: Partial<Stats> = {}): Stats => ({
  my_total: 3, my_left: 2, partner_total: 2, partner_left: 1, titles: ["ก", "ข"], ...o,
});
let id = 0;
const item = (kind: string, title?: string, shared = false): Item => ({ id: ++id, kind, payload: { title, shared } });

function expect(name: string, got: { title: string; body: string }[], want: [string, string][]) {
  Deno.test(name, () => {
    const a = JSON.stringify(got.map((m) => [m.title, m.body]));
    const b = JSON.stringify(want);
    if (a !== b) throw new Error(`\n got ${a}\nwant ${b}`);
  });
}

expect("one finished task", compose("เอ", [item("done", "วิ่ง")], stats()), [["เอ ทำเสร็จแล้ว", "วิ่ง\nของคุณเหลืออีก 2 อย่าง"]]);
expect(
  "several finished tasks arrive as one message",
  compose("เอ", [item("done", "1"), item("done", "2"), item("done", "3"), item("done", "4"), item("done", "5")], stats({ my_left: 0 })),
  [["เอ ทำเสร็จ 5 อย่าง", "1 · 2 · 3 · 4 และอีก 1\nของคุณครบแล้ว"]],
);
expect("last task of the day", compose("เอ", [item("done", "วิ่ง")], stats({ my_left: 0, partner_left: 0 })), [["เอ ทำเสร็จแล้ว", "วิ่ง\nวันนี้ครบแล้วทั้งคู่"]]);
expect("nothing of mine today", compose("เอ", [item("done", "วิ่ง")], stats({ my_total: 0, my_left: 0 })), [["เอ ทำเสร็จแล้ว", "วิ่ง"]]);
expect("morning lists three and counts the rest", compose("เอ", [item("morning")], stats({ my_left: 5, titles: ["ก", "ข", "ค"] })), [["วันนี้มี 5 อย่าง", "ก · ข · ค และอีก 2"]]);
expect("no morning message once everything is ticked", compose("เอ", [item("morning")], stats({ my_left: 0 })), []);
expect("evening, mine left", compose("เอ", [item("evening")], stats({ partner_left: 0 })), [["วันนี้เหลืออีก 2 อย่าง", "ก · ข\nเอ ครบแล้ว"]]);
expect("evening, only theirs left", compose("เอ", [item("evening")], stats({ my_left: 0 })), [["เอ เหลืออีก 1 อย่าง", "ของคุณครบแล้ว สะกิดเตือนได้ในแอพ"]]);
expect("evening, all done", compose("เอ", [item("evening")], stats({ my_left: 0, partner_left: 0 })), [["วันนี้ครบแล้วทั้งคู่", "พักได้เลย"]]);
expect("nudge and timed reminder", compose("เอ", [item("nudge", "โยคะ"), item("task", "กินยา", true)], stats()), [
  ["เอ สะกิดเตือน", "โยคะ"],
  ["กินยา", "ถึงเวลาแล้ว ทำด้วยกันกับ เอ"],
]);
