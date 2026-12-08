# گزارش تست Aminema 0.27.2 / code76 — ممیزی پخش زنده

داده‌های خام (بدون آدرس رسانه): `~/AminemaWork/live-audit-2026-12-07/`.

## ممیزی مستقیم لینک‌ها (HTTP، ۲۸۹ مسیر)
- ۱۵۶ سالم (playlist + segment + پیش‌رفتن sequence). IPTV ۱۷/۱۷ سالم.
- خراب در منبع: گروه GEM و Persiana Sports و MIFA از پراکسی persiran.online (۴۰۴/۵۰۲)؛ پنج صفحهٔ ParsaTV با «please visit the page from its main source»؛ یازده صفحه بدون استریم مستقیم (YouTube، JW Platform، IBM Video، iframe).
- ۴۰۳های telewebion و BabakTV در آزمون مستقیم قطعی نیستند (در اپ IRIB پخش شد). تلاش با هدرهای دیگر عمداً انجام نشد.

## آزمون درون‌اپ روی امولاتور (Android 16، WebView 158)، راهنما با D-pad، نتیجه از رکورد سلامت خود اپ
- دور ۱ (0.27.1): ۱۲۲ از ۲۸۱ ایستگاه پخش شدند.
- ساعت امولاتور ۳۶ ساعت عقب بود؛ پخش‌کنندهٔ پلتفرم با «OCSP validity interval out-of-date» رد می‌کرد. پس از `network_time_update_service force_refresh` هر ۱۷ شبکهٔ IPTV در حدود ۲ ثانیه پخش شدند. نتیجهٔ دورهای ۱ و ۲ تحت تأثیر همین ساعت بود؛ پس سهم دقیق کد و ساعت از هم جدا نیست.
- دور ۲ و ۳ (بیلد جدید، فقط ناموفق‌ها، ساعت درست در دور ۳): در کل ۱۹۷ از ۲۸۱ پخش شدند. ۸۴ باقی‌مانده عمدتاً در منبع خراب‌اند (بالا). چند منبع متناوب‌اند (Iran International در دور ۳ ناموفق، در آزمون بعدی ۷ ثانیه).
- پشتیبان خودکار دیده شد: GEM بعد از ParsaTV به BabakTV رفت.
- مثبت کاذب پیدا شد: صفحه‌های BabakTV آخر فهرست منابعشان ویدیوی «CURRENTLY OFFLINE» دارند و رویداد `playing` با یک فریم هم «پخش موفق» ثبت می‌کرد. بعد از اصلاح (پیشرفت واقعی ≥۱ ثانیه، ویدیوی offline = شکست)، ۲۳ شبکهٔ BabakTV دوباره در اپ آزمون شدند: ۱۴ پخش واقعی (Persiana HD، Persiana Poker، 247 Box، AFN، PMC Royale، Pluto Action، 70s Cinema، TW Sport 1، Fox Sports Pluto، Women’s Sports، History، Pluto Animals، BBC News، MBC 3)؛ ۸ پخش نشد (Persiana Latino، Cine Film Farsi، Aio Sport، Manoto، Dubai One، MBC Action، True Crime Now، NHK World)؛ GEM Series حدود ۴۰ ثانیه پخش و بعد آفلاین (در دو آزمون). سه مورد آخرِ «پخش نشد» در دور ۳ پخش شده بودند؛ یا متناوب‌اند یا قبلاً مثبت کاذب بودند.
- GEM: iptv-org فقط لینک توکن‌دار OneTV دارد (طبق تصمیم مالک استفاده نمی‌شود). همهٔ مسیرهای GEM/MIFA حذف شدند؛ کاتالوگ ۲۵۳ مسیر.
- Media3: پخش‌کنندهٔ قدیمی روی NBC News با `Unable to parse ID3 tag` (‎-1007) شکست می‌خورد؛ Media3 همه را پخش کرد. حجم APK حدود ۱٫۸ مگ بیشتر شد.

## کیفیت کد
- ۲۰۷ تست واحد بدون خطا (۷ تست کد حذف‌شده برداشته شد)، `lintDebug` ۰ خطا (۱۵۱ هشدار، قبلاً ۱۵۶)، `assembleDebug` موفق، نصب با `adb install -r` بدون پاک‌شدن داده.
- بررسی‌نشده: باکس واقعی. NPO (صفحهٔ رسمی خارج از اپ) در آزمون نبود.

## بستهٔ انتشار
- `Aminema-0.27.2-debug.apk` (‏24,062,591 بایت)، `com.amin.tvos.debug` versionCode 76.
- SHA-256: `14faa300fc229726e824f3cbdd486f6123b0efb6b1a467e22b7cd6b6ebf316d2`
