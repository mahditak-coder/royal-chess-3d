# گزارش نهایی — Royal Chess 3D

تاریخ: ۲۰۲۶-۱۲-۰۵
پروژه: `game` | شاخه: `hardening/phase1` | کامیت base: `b3799de`

## ۱. وضعیت قابلیتها

| قابلیت | وضعیت | مدرک / توضیح |
|---|---|---|
| قوانین کامل شطرنج (حرکت، کیش، مات، پات، قلعه، آنپاسان، ترفیع) | **PASS** | `tests/.../ChessTests.java`: perft استاندارد [start 1..4]=20/400/8902/197281، Kiwipete=48/2039/97862، pos3 و pos5؛ تستهای اختصاصی قلعه، آنپاسان، ۴ ترفیع، Fool's mate، پات، SAN/PGN. ۳۵/۳۵ PASS. |
| تکرار وضعیت / ۵۰ حرکت / مهره ناکافی | **PASS** | تستهای `DRAW_FIFTY`, `DRAW_MATERIAL` و منطق `repetitionCount()` در کد. |
| تشخیص حرکت غیرقانونی | **PASS** | تست `e2e5` رد شد. |
| هوش مصنوعی آفلاین ۵ سطح | **PASS** | `AiTests.java`: ۵ سطح حرکت قانونی در زمان و گره محدود؛ یافتن مات در ۱ حرکت؛ گرفتن شاهزاده آزاد؛ ۸۰ حرکت self-play بدون حرکت غیرقانونی. |
| محدودیت منابع AI | **PASS** | سقف عمق ۲ تا ۶، سقف زمان ۸۰ تا ۲۲۰۰ میلیثانیه، سقف گره ۴۰۰۰ تا ۴۰۰۰۰۰؛ اندازهگیری: سطح ۴ حدود ۷۷۴ms / ۴۰۰هزار گره. |
| ساخت APK مستقل و امضا | **PASS** | `bash build.sh` → `apksigner verify`: v1/v2/v3=true؛ `aapt2 dump badging`: package=com.royalchess, minSdk=21, targetSdk=35. |
| آفلاین بودن ساختاری | **PASS** | مانیفست فاقد `INTERNET` است؛ هیچ کد شبکهای، SDK تبلیغاتی یا سرویس ابری وجود ندارد؛ تمام داراییها داخل APKاند. |
| تولید و یکپارچگی صدا | **PASS** | ۵ فایل WAV 22050Hz/mono/16bit توسط `tools/make_sounds.py` ساخته و داخل `res/raw` بستهبندی شدند. |
| PGN / SAN | **PASS** (موتور) / **NOT TESTED** (رابط) | round-trip SAN→PGN→FEN در JVM موفق؛ دکمههای واردات/صادرات رابط تست نشدهاند. |
| محیط و مهرههای سهبعدی، نور و سایه | **NOT TESTED** | کد کامل است (OpenGL ES 2.0، هندسه مولد، نور Phong، سایه، انیمیشن) ولی بهعلت نبود اجرا روی گوشی، نمای بصری تأیید نشده است. |
| دوربین آزاد، زوم، نماها | **NOT TESTED** | پیادهلشده؛ تست لمس واقعی نشده است. |
| ذخیره خودکار / ادامه / برگشت / ساعت / تنظیمات | **NOT TESTED** | پیادهلشده؛ نیاز به اجرای رابط دارند. |
| نصب موفق APK | **BLOCKED** | `pm install` و `cmd package install` توسط سیاست مجوز محیط رد شدند (`permission.rejected`) و `adb devices` خالی است. فایل APK در Downloads کپی شد؛ نصب نیاز به اقدام کاربر دارد. |
| FPS، RAM، دما روی Poco X3 Pro | **NOT TESTED** | دستگاه از طریق adb متصل نیست و نصب نشده است. |
| تست قطع اینترنت در حین بازی | **NOT TESTED** (غیرقابل اجرا) | فاقد مجوز INTERNET است، بنابراین مسیر شبکهای وجود ندارد؛ ولی اجرای عملی با قطع شبکه انجام نشد. |
| پوش به GitHub | **PASS** | مخزن مستقل `royal-chess-3d` بهصورت Public ایجاد و `main` پوش شد؛ صفحهٔ عمومی بدون ورود به حساب قابل مشاهده است. |

## ۲. تستهای اجراشده و نتایج

```text
ChessTests: TOTAL passed=35 failed=0
AiTests:    FAILED_TOTAL=0
            level 0..4 legal move: 16ms/17ms/94ms/339ms/774ms
            mate in 1: Qb8#
            free queen: d1d5
            self-play: 80 plies, result=ONGOING
apksigner verify: v1=true v2=true v3=true, number of signers=1
aapt2 dump badging: package=com.royalchess, versionCode=1, minSdk=21, targetSdk=35
```

## ۳. محدودیتها و مشکلات باقیمانده

- Stockfish و Godot/LibGDX در محیط قابل ساخت نبودند (نبود NDK/Gradle/Godot و ممنوعیت دانلود)؛
  موتور جاوا جایگزین شد. قدرت آن کمتر از Stockfish است ولی کاملاً آفلاین و قابل اجرا است.
- سایهها از نوع blob سادهاند (نه shadow-map) تا مصرف GPU روی میانرده کم بماند.
- تست بصری، لمس، عملکرد و نصب نیازمند دستگاه فیزیکی/مجوز نصب است؛ در این محیط ممکن نشد.
- سه تم و سه مدل مهره وجود دارد ولی ظاهر نهایی از لحاظ زیباییشناسی تأیید بصری نشده است.

## ۴. Git و تحویل

- تغییرات در همان ریپو و شاخه جاری (`hardening/phase1`) نگهداری میشوند؛ پروژه دیگری تغییر نکرد.
- فایل APK: `output/RoyalChess3D.apk`
- کپی در گوشی: `/sdcard/Download/RoyalChess3D.apk`
- حجم: ۱۱۱٬۳۱۴ بایت (حدود ۱۰۸.۷ کیلوبایت)
- SHA256: `7566ea9f9e123816c7fb63b18d83d70b71dcdca3eeecf5eab09d31e0ee268023`
- نصب دستی: باز کردن فایل از Downloads و تأیید «نصب از منبع ناشناخته» برای Termux/مدیر فایل.

## ۵. نحوه تکرار تست

```bash
bash tools/run_tests.sh
bash build.sh
sha256sum output/RoyalChess3D.apk
```
