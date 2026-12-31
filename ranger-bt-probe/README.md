# ทดสอบเพลง BT (ระยะที่ 1)

แอปทดสอบสำหรับจอ Android 8.1 ในรถ ใช้ตอบคำถามเดียว: แอปอื่นอ่านและคุมเพลง Bluetooth บนจอนี้ได้ไหม
แอปอ่านข้อมูลอย่างเดียว ยกเว้นตอนกดปุ่มคุมเพลง และไม่บันทึกหรือส่ง log ออกจากจอ
ปุ่ม "ค้นรูปปก" ส่งเฉพาะชื่อเพลงและศิลปินไปที่ iTunes Search API

## ผลรอบแรกในรถ (รุ่น 1.0)

- จอใช้แอป Bluetooth ของผู้ผลิต `com.tw.bt` (ตระกูล TopWay, ชิป Allwinner T3) และปิด Bluetooth ของ Android ไว้
- จึงไม่มี MediaSession และไม่มี broadcast มาตรฐาน ทั้งที่เพลงดังอยู่ **ช่องทางมาตรฐานใช้ไม่ได้บนจอนี้**
- รุ่น 1.1 เพิ่มการฟัง broadcast ของผู้ผลิต และปุ่มเก็บไฟล์แอป BT ไปอ่านต่อ
- รุ่น 1.1 ไม่เปิดช่องสื่อสารกับโมดูล Bluetooth (`android.tw.john.TWUtil`) แค่ดูว่ามีอยู่ไหม

## วิธีทดสอบในรถ รอบ 2 (จอดรถก่อน)

1. ติดตั้งทับรุ่นเดิม แล้วเปิดแอป 1 ครั้ง
2. เล่นเพลงจากมือถือผ่าน Bluetooth
3. กด **เปิดหน้า BT เดิม** ข้ามเพลงที่มือถือ 2 ครั้ง รอ 10 วินาที แล้วกลับมาที่แอป
4. ถ่ายรูปหน้าแอป ทั้งก่อนเลื่อน และหลังเลื่อนรายการด้านขวาลงสุด
5. กด **ถัดไป** แล้วฟังว่าเพลงเปลี่ยนจริงไหม
6. กด **เก็บข้อมูลแอป BT** แล้วใช้ File Manager ก๊อป `bt-app-info.zip` ตามที่อยู่บนจอใส่แฟลชไดรฟ์

`bt-app-info.zip` มีไฟล์โปรแกรมของแอป BT และรายงานสั้นๆ ไม่มี serial number, ชื่อมือถือ หรือเบอร์โทร
ไฟล์โปรแกรมเป็นของผู้ผลิตจอ ห้าม commit ลง repo นี้

## Build

ต้องมี JDK 17 ขึ้นไป และ Android SDK (platform 27, build-tools 34.0.0)

```bash
RANGER_KEYSTORE=/path/to/ranger-debug.keystore ./gradlew assembleDebug testDebugUnitTest
```

ผลอยู่ที่ `app/build/outputs/apk/debug/app-debug.apk`

ใช้ `ranger-debug.keystore` ไฟล์เดิมทุกครั้ง ไม่งั้น APK ใหม่จะลงทับของเดิมไม่ได้
repo นี้เป็นสาธารณะ ห้าม commit keystore, APK หรือ log จากจอ

## แหล่งข้อมูลเพลงที่ลอง

| ลำดับ | แหล่ง | ต้องมีสิทธิ์แจ้งเตือน |
|---|---|---|
| 1 | `MediaSessionManager.getActiveSessions()` | ใช่ |
| 2 | `MediaBrowserService` ของแอป Bluetooth (ปุ่ม "ช่องทางสำรอง") | ไม่ |
| 3 | broadcast `avrcp-controller ... TRACK_EVENT` | ไม่ |
| 4 | broadcast `com.android.music.*` | ไม่ |
| 5 | broadcast ของผู้ผลิตจอ: `com.tw.btmusic.info`, `com.android.getelementattrrsp` และชื่อที่พบในโค้ดของ `com.tw.bt` | ไม่ |
| 6 | ข้อความใน notification ของแอปเพลงหรือ Bluetooth | ใช่ |

ชื่อ action และ extra ของข้อ 3 กับบริการในข้อ 2 ตรวจกับซอร์ส AOSP tag `android-8.1.0_r1`
ผู้ผลิตจออาจแก้ส่วนนี้ จึงต้องทดสอบกับจอจริง

ชื่อ broadcast ในข้อ 5 มาจากที่นักพัฒนาคนอื่นรายงานไว้กับจอ TopWay ไม่มีเอกสารทางการ
แอปเดาชื่อเพลงและศิลปินจากชื่อ extra จึงต้องเทียบกับมือถือทุกครั้ง
