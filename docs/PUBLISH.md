# انتشار عمومی — بررسی امنیتی و محتوا

## اسکن قبل از انتشار

اسکن با الگوهای `ghp_`، `github_pat_`، `api_key`، `secret`، `password`، `token`،
`BEGIN PRIVATE KEY/RSA/OPENSSH`، `AKIA`، آدرسهای ایمیل شخصی و مسیرهای داخلی دستگاه
روی `app/src/main/`، `tools/`، `build.sh`، `README.md` و `docs/` انجام شد.

نتایج:

- **کلید خصوصی، توکن GitHub یا API keyای یافت نشد.**
- تنها موارد «token» در کد، نام متغیر محلی `gameToken` و متغیر `token` در تجزیهٔ SAN/PGN است
  (جریان بازی، نه اعتبار احراز هویت) — بیخطر.
- در نسخهٔ اولیهٔ `build.sh` گذرواژهٔ پیشتنظیم debug keystore و یک مسیر مخصوص دستگاه وجود داشت؛
  **پیش از انتشار حذف شد**: اکنون اسکریپت یا `KEYSTORE_PATH`/`KEYSTORE_PASS` را از محیط میگیرد یا
  یک keystore موقت باگذرواژه تصادفی میسازد. هیچگذرواژهای در مخزن ذخیره نشده است.
- مسیر `/sdcard/Download/RoyalChess3D.apk` در مستندات، یک مسیر عمومی استاندارد اندروید است
  و اطلاعات شخصی محسوب نمیشود.
- فایل `debug.jks`، پوشههای `app/build/`, `output/`, `tests/build/`، `.factory/`،
  `opencode.json` و `meta.json` توسط `.gitignore` حذف شدهاند و Commit نخواهند شد.

## محتوای منتشرشده

- `app/src/main/` شامل مانیفست، تمام کدها، منابع رشته و تم و ۵ فایل WAV.
- `tests/java/` شامل تستهای قوانین و هوش مصنوعی، `tools/` شامل مولد صدا و اجرای تست.
- `build.sh`, `README.md`, `LICENSE`, `docs/REPORT.md`, `docs/PUBLISH.md`.

## وضعیت APK

- فایل `RoyalChess3D.apk` **وارد مخزن Git نمیشود** (توسط `.gitignore`).
- محتویات APK بررسی شد: ۱۱ ورودی شامل `AndroidManifest.xml`، `classes.dex`،
  `resources.arsc`، ۵ فایل WAV و امضاهای `META-INF`. **هیچ فایل `.jks`/کلید خصوصی یا داده محرمانهای داخل APK وجود ندارد.**
- گواهی امضا در `META-INF` عمومی است و کلید خصوصی در APK قرار ندارد.
- انتشار APK بهعنوان GitHub Release انجام شد:
  https://github.com/mahditak-coder/royal-chess-3d/releases/tag/v1.0.0
- فایل APK وارد مخزن Git نشده و فقط بهعنوانRelease Asset بارگذاری شده است.

## مجوز داراییها

تمام کدها، هندسهها و صداها توسط همین پروژه ساخته شدهاند و تحت MIT قرار دارند.
هیچ دارایی شخصثالث، موتور GPL و سرویس پولی در پروژه وجود ندارد.
