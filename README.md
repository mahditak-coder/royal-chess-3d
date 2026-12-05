# Royal Chess 3D — شطرنج سهبعدی آفلاین اندروید

بازی شطرنج سهبعدی کاملاً آفلاین برای اندروید ۱۲ / ARM64 (حداقل API 21).
هیچ اینترنت، حساب کاربری، سرور، تبلیغات، SDK پولی یا کتابخانهٔ خارجی در زمان اجرا وجود ندارد.

## معماری و انتخاب فناوری (امکانسنجی واقعی)

محیط توسعه بررسی شد:

| ابزار | وضعیت واقعی |
|---|---|
| JDK 21 | موجود (`JAVA_HOME` تنظیمشده) |
| Android platform 35 (`android.jar`) | موجود |
| `aapt2`, `d8`, `apksigner`, `adb`, `keytool` | موجود |
| Gradle / Gradle wrapper cache | **موجود نیست** |
| Godot | **موجود نیست** |
| NDK / Stockfish قابلکامپایل | **موجود نیست** |
| دانلود وابستگیها Network | **ممنوع/در دسترس نیست** |

به همین دلیل بهجای Godot/LibGDX/Stockfish، بازی مستقیماً با **Android Framework + OpenGL ES 2.0** و
موتور قوانین و هوش مصنوعی **جاوای خالص** داخل APK ساخته شد. تمامی داراییها (مهرهها، صفحه، صداها)
روی دستگاه و توسط کد مولد پروژه ایجاد میشوند؛ بنابراین وابستگی خارجی و مسئلهٔ مجوز شخصثالث وجود ندارد.

## ساختار

```
app/src/main/AndroidManifest.xml
app/src/main/java/com/royalchess/ChessActivity.java     # رابط، لمس، تنظیمات، ذخیره، PGN، ساعت
app/src/main/java/com/royalchess/engine/Position.java   # قوانین کامل شطرنج (0x88)
app/src/main/java/com/royalchess/engine/Move.java
app/src/main/java/com/royalchess/engine/AiEngine.java   # مینیماکس + آلفابتا + TT، آفلاین
app/src/main/java/com/royalchess/gfx/Geometry.java      # مهرهها و صفحه بهصورت هندسی
app/src/main/java/com/royalchess/gfx/GlRenderer.java    # نور، سایه، انیمیشن، دوربین آزاد
app/src/main/res/raw/*.wav                              # صداهای ساختهشده توسط tools/make_sounds.py
tools/make_sounds.py
tests/java/com/royalchess/tests/                        # تستهای JVM قوانین و هوش مصنوعی
build.sh                                                # ساخت APK بدون Gradle
output/RoyalChess3D.apk
```

## ساخت و تست

```bash
bash build.sh                      # ساخت و امضای APK
bash tools/run_tests.sh            # تست قوانین + هوش مصنوعی (روی JVM)
python3 tools/make_sounds.py       # بازتولید صداها (اختیاری)
```

خروجی ساخت: `output/RoyalChess3D.apk` و پیشنهاداً کپی در `/sdcard/Download/RoyalChess3D.apk`.

## قابلیتهای پیادهلشده

- قوانین کامل: حرکات قانونی، کیش/مات/پات، قلعه رفتن، آنپاسان، ترفیع با انتخاب مهره،
  تکرار سهگانه، قانون ۵۰ حرکت، تساوی مهرهٔ ناکافی، تشخیص حرکت غیرقانونی، SAN و PGN.
- هوش مصنوعی آفلاین ۵ سطح (مبتدی تا حرفهای) با جستوجوی محدودشدهٔ زمانی و گرهها.
- گرافیک سهبعدی: مهرههای هندسی، سه تم صفحه و سه تم مهره، نور و سایه، انیمیشن حرکت/گرفتن،
  دوربین چرخان/زومپذیر با سه نمای از پیش تنظیمشده.
- رابط فارسی و انگلیسی، دو نفره روی گوشی، انتخاب رنگ، برگشت حرکت، شروع مجدد، ذخیرهٔ خودکار،
  ادامهٔ بازی، تاریخچهٔ SAN، واردات/صادرات PGN، ساعت شطرنج، آموزش قوانین، تنظیم صدا و کیفیت.
- فقط مجوز `VIBRATE` در مانیفست؛ **هیچ مجوز INTERNET وجود ندارد**.

## مجوزها

- تمام کدها و داراییهای این پروژه توسط همین پروژه نوشته/تولید شدهاند و تحت مجوز MIT ارائه میشوند.
- صداها با الگوریتم سینوسی ساختهشده و از هیچ منبع دارای کپیرایت گرفته نشدهاند.
- ابزارهای ساخت (JDK / Android SDK / aapt2 / d8 / apksigner) فقط در زمان ساخت استفاده میشوند و
  دارای مجوزهای خود هستند (AOSP Apache-2.0، OpenJDK GPL+Classpath Exception). هیچکدام داخل APK بستهبندی نشدهاند.
- از Stockfish بهدلیل نبود NDK و ممنوعیت دانلود، و از Godot/LibGDX بهدلیل نبود در محیط، استفاده نشد.

## وضعیت تست

جزئیات کامل و صادقانه (PASS / FAIL / BLOCKED / NOT TESTED / NOT IMPLEMENTED) در
[`docs/REPORT.md`](docs/REPORT.md) قرار دارد. خلاصه: قوانین و هوش مصنوعی با تست perft و سناریوهای
واقعی PASS شدند؛ APK ساخته و امضا شد؛ نصب و تست بصری روی دستگاه بهدلیل عدم تأیید مجوز نصب در
محیط فعلی BLOCKED / NOT TESTED است.
