# رفع قطعی خطای Shader — نسخه 1.1.2

## خطای دقیق دستگاه
```
java.lang.RuntimeException: Shader compile
ERROR: '*' wrong operand types
left operand: uniform 3-component vector of float
right operand: 4-component vector of float
ERROR: '=' cannot convert from 3-component vector to 4-component vector
```
منبع: `GlRenderer.fragment shader` → عبارت `mix(uColor, uColor * tex, uUseTex)` (vec3 در برابر vec4).

## اصلاح
- Shaderها به کلاس مستقل `gfx/ShaderSources.java` منتقل شدند تا بدون Android قابل تست باشند.
- عبارت معیوب به `vec4 colorBase = vec4(uColor, 1.0); vec4 base = mix(colorBase, colorBase * texel, uUseTex);` اصلاح شد.
- ممیزی کامل VS/FS: تمام varyingها (`vNormal`, `vWorld`, `vUV`) در هر دو مرحله یکسان،
  تمام attributeها و uniformها اعلامشده، انواع `mat4*vec4`، `vec3/vec4`، `smoothstep`،
  `texture2D` و `gl_FragColor=vec4` سازگار با GLSL ES 1.00اند.
- `shader()` نام Shader و Info Log کامل را در Logcat ثبت میکند؛
  `createProgram()` خطای Link را مخفی نمیکند و لاگ کامل را نگه میدارد؛
  `validateLocations()` تمام Attribute/Uniformها را پس از Link بررسی میکند.

## تست مستقل Shader (واقعی اجراشده)
`tests/.../ShaderTests.java`:
- ۲۹ تست PASS (اعتبارسنجی类型是، varyingها، attributeها، uniformها)؛
- کامپایل واقعی Vertex و Fragment با `glslangValidator` (هر دو exit=0)؛
- Link آفلاین Program با `glslangValidator -l` (exit=0).
اجرا: `bash tools/run_tests.sh` → `SHADER passed=29 failed=0`.

توجه: کامپایل آفلاین معتبر است، ولی جایگزین اجرا روی GPU دستگاه نمیشود.

## APK 1.1.2
- `com.royalchess`, versionCode=4, versionName=1.1.2
- گواهی امضا همان 1.0.0 و 1.1.1: `c7137d4a...c233b34dfacf9aa`
- مجوزها: فقط `VIBRATE`، بدون `INTERNET`
- مسیر: `/storage/emulated/0/Download/RoyalChess3D-v1.1.2.apk`
- حجم: ۱۱۹٬۵۰۶ بایت
- SHA-256: `4eadea95125fe62c643bf82e326d2c8d20199e8332591b18c57891a804347040`
- سیاست امضا در `build.sh`: بدون `KEYSTORE_PASS` و بدون وجود آلیاس `royalchess` در keystore،
  ساخت با خطای واضح (exit=2) متوقف میشود و هیچ کلید تصادفی ساخته نمیشود.

## وضعیت
- PASS: اصلاح Shader، کامپایل/link آفلاین، ساخت و امضای APK، تست JVM.
- NOT TESTED: نصب و مشاهدهٔ اولین فریم روی گوشی (دستگاه در دسترس نیست).
