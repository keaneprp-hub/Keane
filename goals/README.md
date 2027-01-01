# Goals ของเรา

แอพเป้าหมายและงานประจำวันสำหรับสองคน เปิดจากหน้าจอโฮมของมือถือ และแจ้งเตือนเมื่ออีกคนทำเสร็จ

- หน้าแอพ: ไฟล์ในโฟลเดอร์นี้ ไม่มีขั้นตอน build (Preact + htm ใน `lib/vendor.js`)
- ข้อมูล สิทธิ์ และตัวตั้งเวลาเตือน: `../supabase/migrations/`
- ส่งแจ้งเตือนและเชื่อมเครื่องด้วยรหัส: `../supabase/functions/push`, `../supabase/functions/link`

Key ใน `app/store.js` เป็นแบบ publishable เปิดเผยได้ คนที่ไม่ได้เชื่อมเครื่องด้วยรหัสอ่านข้อมูลไม่ได้
ห้ามใส่รหัสเชื่อมเครื่องหรือ secret ใด ๆ ใน repo นี้ เพราะเป็น repo สาธารณะ

## เวลาแก้ไข

แก้ไฟล์ที่อยู่ในรายการ `SHELL` ของ `sw.js` แล้ว ต้องเพิ่มเลข `VERSION` ด้วย ไม่อย่างนั้นมือถือจะยังเปิดของเก่า

```bash
python3 -m http.server 8123   # จาก root ของ repo แล้วเปิด http://localhost:8123/goals/
```

```bash
node --test goals/tests/*.test.mjs
```

```bash
deno test supabase/functions/push/message_test.ts
```

`supabase/tests/rules.sql` ตรวจกฎสิทธิ์และเวลาแจ้งเตือน ให้รันบนฐานข้อมูลทดลองที่ลง migration แล้ว (rollback เองตอนจบ)

## ทำรหัสใหม่เมื่อเข้าแอพไม่ได้ทั้งสองเครื่อง

ปกติทำรหัสได้ในแอพ: ตั้งค่า › เครื่องของเรา ถ้าหลุดทั้งคู่ ให้รันใน SQL editor ของ Supabase

```sql
select m.slot, m.name, private.new_link_code(m.id, interval '24 hours') from public.members m order by slot;
```
