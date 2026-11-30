# BUILD-REPORT — FreeLLMAPI-Android v1.0.0

نسخة أندرويد من مشروع FreeLLMAPI الأصلي (tashfeenahmed/freellmapi، ‏v0.16.55،
commit ‏6a5705a844b689d7138c5ca7891d7233de1fdce6، رخصة MIT) — الكود الأصلي
من غير أي تعديل؛ التغليف فقط أندرويد، والتعديل الوحيد على الواجهة طبقة
CSS إضافية واحدة (phone-fit.css) لملاءمة شاشة الهاتف.

## الهوية (من الـ APK نفسه)

- applicationId: ‏com.ahmed.freellmapi — versionName ‏0.16.55 (إصدار المشروع
  الأصلي المضمّن) / versionCode ‏1 — minSdk ‏26 / targetSdk ‏35 — arm64-v8a فقط.
- التوقيع: مفتاح ثابت CN=FreeLLMAPI، بصمة الشهادة SHA-256:
  ‏FC:67:24:67:BD:9A:9A:78:00:79:EA:31:9B:A7:D8:DE:C5:EA:68:E8:69:09:43:C1:84:A2:A2:88:2E:C5:30:E4
  (كلمة سر المفتاح = كلمة سر المخزن، مُثبتة بـ getKey؛ المخزن وكلمات السر
  خارج المستودع — تذكير: نسخة احتياطية خارج هذا الجهاز).
- البناء المحلي المرجعي: ‏FreeLLMAPI-v1.0.0.apk ‏= 135,015,711 بايت،
  SHA-256 ‏591b43b1b2d062514e4bc3e359c3d010c52bb72410d8b6609fdfc79a43a05134،
  توقيع v2+v3 متحقق، ‏unzip -t نظيف. (ملف GitHub Release يُبنى بنفس الوصفة
  داخل Actions وقد تختلف بصمته البايتية عن المحلي؛ الهوية والشهادة ثابتتان.)

## ما تم إثباته

- بناء المشروع الأصلي (npm install + npm run build) أخضر؛ السيرفر والواجهة
  من v0.16.55 كما هما.
- **اختبار إقلاع للحمولة النهائية نفسها** (payload.zip كما ستُشحن): أقلعت
  بمسار أندرويد (process.platform='android' ⇒ ‏node:sqlite) — قاعدة البيانات
  أُنشئت، «Seeded 25 models»، ‏GET / ‏= 200 (الداشبورد + رابط phone-fit.css)،
  ‏GET /phone-fit.css ‏= 200، ‏GET /v1/models من غير مفتاح = 401 بخطأ مصادقة
  JSON كما في الأصل.
- مشغّل Node: ‏Termux nodejs-lts 24.22.3 (≥ 22.13 المطلوب لمسار
  node:sqlite) — ‏ELF aarch64 بوسيط ‎/system/bin/linker64‎، وإغلاق NEEDED
  كامل مُتحقق بـ readelf؛ ‏fetch-termux-runtime.sh يعيد إنتاجه من فهرس
  Termux الرسمي (مُختبَر محليًا) ويُستخدم في CI.
- اختبارات الوحدة: ‏ManifestGuardTest ‏2/2 (نوع الخدمة الأمامية + إذنها —
  درس Mersal §ز).
- محتوى الـ APK مُدقق ملفًا ملفًا: ‏lib/arm64-v8a فيه libnodebin.so و3
  مكتبات ‎.so‎، و‏assets/native-libs/arm64-v8a فيه المكتبات الست ذات أسماء
  SONAME المُرقّمة، و‏assets/payload.zip موجود.

## حوادث أثناء البناء (مُسجلة في قائمة التحقق)

1. ‏npm prune --omit=dev مع workspaces حذف/أبقى اعتماديات خطأ؛ الحل:
   ‏npm ci --omit=dev في prepare-payload.sh + تحقق برمجي أن ajv ‏8.x يُحَلّ
   من server/dist قبل الضغط. (أول اختبار إقلاع سقط بـ ERR_MODULE_NOT_FOUND: ajv.)
2. ‏AGP mergeNativeLibs يسقط بصمت ملفات jniLibs التي لا تنتهي بـ ‎.so‎
   بالضبط — المكتبات المُرقّمة (libssl.so.3، ‏libicu*.so.79، ‏libz.so.1)
   نُقلت إلى assets/native-libs وتُستخرج وقت التشغيل (NodeRuntime.ensureNativeLibs)
   مع LD_LIBRARY_PATH يغطي المجلدين. أُضيف البند لقائمة أخطاء الـ APK §و
   وخطوة تحقق في الـ workflow تفشل البناء إن غابت.
3. خطأ ترجمة Kotlin: ‏this غير مُعلّمة داخل ProcessBuilder.apply في
   NodeServerService (directory(...)) — صُححت إلى this@NodeServerService.
4. تعليق KDoc فيه التسلسل ‎/*‎ (من ‎arm64-v8a/*‎) فتح تعليقًا متداخلًا —
   أُعيدت الصياغة.

## بناء GitHub والإصدار

- المستودع: ‏https://github.com/ahmedking2005/FreeLLMAPI-Android (عام).
  المصدر رُفع بلقطة نصية (commit ‏8782bfe3، ‏32 ملفًا) + الأيقونات والخطوط
  الثنائية عبر واجهة الويب + ملف الـ workflow عبر الويب (الموصّل لا يكتب
  ‎.github/workflows‎).
- تشغيلات Actions: ‏#1 ملف workflow غير صالح (سياق secrets داخل ‏if: —
  ممنوع؛ صُحح بنمط خطوة فحص + ‏steps.signing.outputs)؛ ‏#3 سقط عند
  ‏‎:app:packageRelease‎ لأن SigningConfig المُسند كان فارغًا من غير أسرار
  (صُحح بإسناد شرطي وتحقّق محليًا)؛ **#4 ناجح بالكامل** (2026-11-30):
  بناء الأصل + الحمولة + تجهيز Node من Termux + الاختبارات + assembleRelease
  كلها خضراء، والناتج ‏FreeLLMAPI-v1.0.0-unsigned.apk رُفع كـ artifact.
- **APK الإصدار الرسمي** = ناتج run #4 موقّعًا بالمفتاح الثابت (وصفة
  zipalign ‏-p 4096 + ‏apksigner ‏v1+v2+v3): ‏123,653,407 بايت،
  SHA-256 ‏61156a3597e532e606361c64aedddafc2bbc4628da27ad160718c75b1348b3e5،
  الهوية والشهادة والمحتوى (10 مكتبات + payload.zip) مُتحققة منه بنفسه،
  ‏unzip -t نظيف. منشور في Release v1.0.0.
- ملاحظة توقيع: أسرار التوقيع الأربعة غير مُدخلة في المستودع (كلمات السر
  لا تمر عبر المحادثة/المتصفح)، فالتوقيع تم كجسر محلي موثّق في قائمة
  التحقق §ز من نفس المفتاح الثابت. الـ workflow جاهز ليوقّع وينشر ذاتيًا
  متى أُدخلت الأسرار في صفحة أسرار المستودع.

## ما لا يثبته إلا جهاز أحمد

- تشغيل عملية Node فعليًا من nativeLibraryDir وإقلاع السيرفر غير المعدّل
  داخل الـ APK على Infinix/XOS، وفتح الداشبورد من WebView.
- شكل الداشبورد مع phone-fit.css على شاشة الهاتف الحقيقية.

---

# تحديث v1.0.1 — إصلاح TLS (2026-11-30)

## حكم الجهاز (v1.0.0)

أحمد ثبّت v1.0.0 وشغّلها على Infinix/XOS بنجاح: السيرفر أُقلع، الحساب
الأول اتعمل، الداشبورد فتحت بالعربي، وأضاف مفتاح Google AI Studio —
يعني أسئلة القسم السابق اتجاوبت: Node بيتنفذ فعليًا والداشبورد شغالة.

## المشكلة اللي ظهرت على الجهاز

فحص صحة المفتاح فشل: ‏fetch failed ‎(UNABLE_TO_GET_ISSUER_CERT_LOCALLY
generativelanguage.googleapis.com)‎ — وده كان هيمنع أي اتصال بأي مزوّد.

**السبب الجذري:** Node بتاع Termux بيتحقق من TLS بمخزن شهادات عايش في
مسار بادئة Termux ‏(etc/tls/cert.pem من حزمة ca-certificates) — المسار
ده مش موجود داخل التطبيق أصلًا (الحزمة لم تكن ضمن الحزم السبع
المُجهزة)، فالتحقق سقط لأي نطاق. اختبار الإقلاع المحلي مستحيل يكشفه:
على الـ VM مخزن نظام موجود.

## الإصلاح (v1.0.1، ‏versionCode 2)

- ‏fetch-termux-runtime.sh: أُضيفت حزمة ‏ca-certificates لقائمة الحزم.
- ‏prepare-runtime.sh: بيجهّز ‏etc/tls/cert.pem ‏←‏
  ‏app/src/main/assets/certs/cert.pem (الحزمة نفسها ملتزمة في المستودع
  كنص PEM، ‏200,116 بايت، ‏118 شهادة جذر، فيها GTS Root R1/R3/R4).
- ‏NodeRuntime: الاستخراج بيحصل مع المكتبات (نفس علامة PAYLOAD_VERSION
  ‏0.16.55-3)، وبيئة السيرفر بقت تتضمن ‏NODE_EXTRA_CA_CERTS و
  ‏SSL_CERT_FILE موجّهين لنسخة filesDir من الحزمة. مفيش أي إضعاف
  للتحقق (لا ‏NODE_TLS_REJECT_UNAUTHORIZED=0 ولا ما يشبهه).
- إثبات قبل البناء: ‏openssl s_client ضد generativelanguage.googleapis.com
  بنفس الحزمة رجّع ‏Verify return code: 0 (ok).
- **منشور 2026-11-30 ~17:17 EET:** CI run ‎#6 ‏(46446439351) نجح بالكامل
  (3m 3s) على commit ‏36a1852d؛ ناتجه غير الموقّع ‏(123,748,623 بايت)
  وُقّع محليًا بنفس المفتاح الثابت (وصفة ‏zipalign ‏-p 4096 ‏+ ‏apksigner
  ‏v1+v2+v3): ‏FreeLLMAPI-v1.0.1.apk ‏= **123,764,066 بايت**، ‏SHA-256
  ‏a7c09818166abe153c5b45ade862bf641eedfe3e57d6f33aa66079566e086568،
  الشهادة ‏fc672467…2ec530e4 (مطابقة لـ v1.0.0 — يتثبت فوقها)،
  ‏versionCode 2، والمحتوى مُتحقق منه (cert.pem ‏200,116 بايت +
  ‏payload.zip + المكتبات العشر). ‏Release v1.0.1 منشور (Latest):
  ‏https://github.com/ahmedking2005/FreeLLMAPI-Android/releases/tag/v1.0.1
- الباقي على جهاز أحمد: إعادة فحص مفتاح Google AI Studio في v1.0.1
  (زر التحقق) — لازم يرجع «صحي» بدل رسالة الشهادة.
