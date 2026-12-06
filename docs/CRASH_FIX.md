# رفع Crash هنگام شروع نسخهٔ 1.1.0 → 1.1.1

## علتهای شناساییشده در مسیر راهاندازی گرافیک (`GlRenderer.java`)

1. **نمونهبرداری از تکسچر بدون اتصال معتبر:** سه draw اول (`base`, `floor`, `frame`) و لبهٔ خانهها
   با `textured=true` و شناسهٔ تکسچر `0` فراخوانی میشدند. یعنی Shader با `uUseTex=1`
   و بدون هیچ تکسچر متصل، `texture2D` اجرا میکرد — روی درایورهای GLES2 (Adreno) رفتار نامعتبر و
   منبع خطای راهاندازی. اصلاح: این موارد `textured=false` شدند.
2. **IntBuffer heap در `glTexImage2D`:** بافر `IntBuffer.wrap(pixels)` بهجای بافر مستقیم.
   اصلاح: `ByteBuffer.allocateDirect(size*size*4)` با بایتهای صریح RGBA، `position(0)` قبل از ارسال.
3. **Sample در شاخهٔ پویا:** `texture2D` داخل `if(uUseTex>0.5)` قرار داشت.
   اصلاح: sampling unconditional و `mix(uColor, uColor*tex, uUseTex)`؛
   یک تکسچر سفید ۱×۱ همیشه متصل است (`whiteTex`).
4. **عدم تشخیص خطا:** `checkGlError(op)` اضافه شد که خطا را همراه با نام عملیات و stack trace
   در Logcat با تگ `RoyalChessGL` ثبت میکند. `validateLocations()` وجود تمام Attribute/Uniform
   را قبل از اولین فریم بررسی میکند.
5. **fallback امن:** اگر ساخت تکسچر شکست کند، خطا با جزئیات لاگ میشود و بازی با رنگهای ساده
   (`texturesAvailable=false`) باز میشود بهجای اینکه Crash کند.
6. چرخهٔ `buildMeshes` / `buildTextures` / `releaseResources` در `onSurfaceCreated` و اولین
   `onDrawFrame` بررسی و با لاگ تشخیصی پوشانده شد.

## تستها
- `bash tools/run_tests.sh`: ChessTests 50/50 PASS، AiTests 0 FAIL.
- `bash build.sh` + `apksigner verify`: v1/v2/v3=true.
- امضای APK 1.1.1 دقیقاً همان گواهی 1.0.0 است
  (`c7137d4a0b3e69de02ba62f0d796ad0757702f41d24692e41c233b34dfacf9aa`) → بهروزرسانی معتبر.
- `aapt2 dump badging`: `com.royalchess`, versionCode=3, versionName=1.1.1 فقط مجوز `VIBRATE`.

## وضعیت
- **NOT TESTED:** اجرای واقعی و مشاهدهٔ اولین فریم روی گوشی (دستگاه از طریق adb در دسترس نیست).
  بنابراین «رفع Crash» بهمعنای تأیید عملی **PASS اعلام نمیشود**؛ اصلاحات کد و ساخت PASSاند.
- Release عمومی ساخته نشد.
