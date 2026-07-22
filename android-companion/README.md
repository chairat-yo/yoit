# YoIt Android Companion

Android companion เป็น native Java app ขนาดเล็กสำหรับ sign in Firebase, เลือก post-it และแสดงข้อความบน resizable home-screen widget

## Setup

1. เพิ่ม Android app ใน Firebase project เดียวกับ desktop
2. Package name: `digital.yoit.postit.android`
3. วาง `google-services.json` ใน `app/`
4. เปิด Email/Password Authentication และใช้ Firestore Rules จาก root `README.md`
5. เปิด project นี้ด้วย Android Studio แล้ว Sync Gradle

Build จาก command line หลังตั้ง `ANDROID_HOME` และติดตั้ง SDK 36:

```powershell
.\gradlew.bat assembleDebug
```

APK จะอยู่ที่ `app/build/outputs/apk/debug/app-debug.apk`

`google-services.json` และ signing keys ถูก ignore เพื่อไม่ให้ข้อมูล project เฉพาะบุคคลหลุดเข้า Git
