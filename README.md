# YoIt · My Post-it App

YoIt เป็นแอป post-it แบบ local-first ที่เน้นไฟล์เล็ก เปิดโน้ตแยกเป็นหน้าต่าง always-on-top ได้หลายใบ และใช้ปากกาหรือ touch ได้โดยตรง

## สิ่งที่ทำได้ในเวอร์ชันนี้

- สร้าง post-it ได้ไม่จำกัดจำนวนแบบกำหนด hard limit (ขึ้นกับพื้นที่ดิสก์)
- เปิดแต่ละใบเป็นหน้าต่างแยก, resize/ย้ายตำแหน่ง และปัก always-on-top
- เขียน rich text แบบ bold/italic/underline และ highlight 5 สี
- วาดด้วย mouse, touch หรือปากกา พร้อม pressure, สี, ความหนา, undo และ clear
- แทรกรูปจากไฟล์หรือ paste จาก clipboard; แอปย่อเป็น WebP ก่อนเก็บ
- ตั้งวัน/เวลาแจ้งเตือนผ่าน Windows notification (แอปต้องกำลังเปิดอยู่)
- ธีม post-it 6 แบบ, custom paper/accent colors และ dashboard light/dusk
- เก็บข้อมูลใน IndexedDB ก่อนเสมอ ใช้ได้แม้ไม่มีอินเทอร์เน็ต
- เปิด Firebase Auth + Firestore sync แบบ optional และ sync การลบข้ามเครื่อง
- Android companion เลือกหลาย post-it ไปแสดงบน resizable home-screen widget ได้

## ไฟล์พร้อมใช้

Windows x64 release อยู่ที่ `release/YoIt-win-x64.exe` เป็น single-file executable ขนาดประมาณ 2.81 MB และใช้ WebView2 ที่มีมากับ Windows 11

- ASUS Flow x64: รันแบบ native
- Surface Pro ที่เป็น Snapdragon/ARM64: รันไฟล์ x64 เดียวกันผ่าน Windows 11 Prism emulation ได้
- หากต้องการประหยัดแบตเตอรี่สูงสุดบน Surface ให้ build ARM64 native ตามหัวข้อด้านล่าง

## เริ่มพัฒนา

ต้องมี Node.js 24+, Rust stable และ Visual Studio C++ build tools

```powershell
npm install
npm run desktop:dev
```

Build production x64:

```powershell
npm run desktop:build:x64
```

ผลลัพธ์อยู่ที่:

```text
src-tauri/target/x86_64-pc-windows-msvc/release/yoit.exe
```

Build ARM64 native:

1. เปิด Visual Studio Installer
2. เพิ่ม Individual component: `MSVC v143 C++ ARM64/ARM64EC build tools`
3. เปิด Developer PowerShell for VS ด้วย target ARM64
4. รัน:

```powershell
rustup target add aarch64-pc-windows-msvc
npm run desktop:build:arm64
```

## เปิด Firebase sync (ฟรี)

1. สร้าง project ที่ [Firebase Console](https://console.firebase.google.com/)
2. Authentication → Sign-in method → เปิด `Email/Password`
3. Firestore Database → Create database
4. Project settings → Your apps → เพิ่ม Web app แล้วคัดลอก `firebaseConfig`
5. เปิด YoIt → ปุ่ม `Local only` → วาง config JSON → ใส่อีเมล/รหัสผ่านครั้งแรก
6. ติ๊ก “สร้างบัญชีใหม่ครั้งแรก” เฉพาะเครื่องแรก จากนั้นเครื่องอื่น Sign in หนึ่งครั้ง
7. YoIt จะจำอีเมลและ Firebase session ของแต่ละเครื่องเพื่อ sync อัตโนมัติเมื่อเปิดครั้งถัดไป โดยไม่บันทึกรหัสผ่าน

ใช้ Firestore Rules นี้เพื่อให้แต่ละบัญชีเห็นเฉพาะข้อมูลตัวเอง:

```text
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId}/{document=**} {
      allow read, write: if request.auth != null
                         && request.auth.uid == userId;
    }
  }
}
```

Web Firebase config เป็น project identifier ที่ใส่ใน client app ตามปกติ ไม่ใช่ server secret แต่ Security Rules ด้านบนยังจำเป็นเสมอ

Firestore จำกัด document ประมาณ 1 MiB ดังนั้น YoIt จะหยุด cloud upload เมื่อโน้ตหนึ่งใบเกิน 900 KB แต่ยังเก็บและใช้โน้ตนั้นในเครื่องได้ตามปกติ รูปหลายรูปควรแยกเป็นหลายโน้ต

## Android widget

source อยู่ใน `android-companion/` และใช้ collection เดียวกับ desktop:

```text
users/{firebaseAuthUid}/notes/{noteId}
```

วิธี build:

1. Firebase Console → เพิ่ม Android app package `digital.yoit.postit.android`
2. ดาวน์โหลด `google-services.json` ไปที่ `android-companion/app/google-services.json`
3. เปิดโฟลเดอร์ `android-companion` ด้วย Android Studio ล่าสุด
4. ติดตั้ง Android SDK 36 แล้ว Build APK
5. Sign in ด้วยบัญชีเดียวกับ desktop, เลือกโน้ต และเพิ่ม YoIt widget จาก home screen

widget cache โน้ตที่เลือกไว้ในเครื่องและ refresh ผ่าน WorkManager/Firestore จึงยังแสดงข้อความล่าสุดที่ cache ไว้ตอน offline ได้

## โครงสร้างหลัก

```text
src/                    desktop/web UI, IndexedDB, ink และ Firebase sync
src-tauri/              native Windows shell และ notification permission
android-companion/      native Android selector + home-screen widget
release/                single-file Windows executable
```

## ขอบเขตที่ควรรู้

- reminder ทำงานเมื่อ dashboard หรือ post-it window อย่างน้อยหนึ่งหน้าต่างยังเปิดอยู่; ยังไม่มี background startup/tray scheduler
- rich-text highlight ใช้คำสั่ง editing ของ WebView2; format ที่รับจาก cloud ถูก sanitize ก่อน render
- Firebase sync ผ่าน Email/Password โดยเก็บ session ด้วย Firebase local persistence เพื่อเปิดใหม่แล้ว sync อัตโนมัติ โดยไม่เก็บ password ใน app settings
- Android APK ยังต้อง build/sign บนเครื่องที่มี Android SDK; repository นี้ไม่มี signing key หรือ `google-services.json`
