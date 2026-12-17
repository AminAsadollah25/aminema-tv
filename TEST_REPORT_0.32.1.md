# گزارش تست Aminema 0.32.1 / code85

محیط: فقط امولاتور Television_1080p (Android 16). **باکس واقعی و موس واقعی تست نشده است.**

## کلیک موس روی دکمهٔ قسمت بعدی
- علت: `PlayerAssistChip` یک `TextView` غیرقابل‌کلیک بود؛ رویداد موس (لمسی با `SOURCE_MOUSE`) به `WebView` زیرش می‌رسید و JW Player فیلم روز با هر کلیک روی ویدیو پاز/پخش می‌کند. OK ریموت درست کار می‌کرد چون `handleAssistKey` آن را می‌گیرد.
- رفع: چیپ `isClickable = true` با `setOnClickListener { pressAssistByUser() }`؛ همان مسیر OK (`pressAssistByUser`: علامت‌گذاری قسمت تا شمارش دوباره نزند، بعد `pressAssist`). چیپ پنهان `GONE` است و کلیکی نمی‌گیرد.
- **روی امولاتور فشرده نشده:** کلیک روی دکمه قسمت را عوض می‌کند و تاریخچهٔ تماشای سایت را تغییر می‌دهد؛ باید روی تلویزیون با موس تأیید شود.

## کیفیت کد
- ۲۵۲ تست واحد بدون خطا. `lintDebug` ۰ خطا. `git diff --check` تمیز. `assembleDebug` موفق، `install -r` و اجرا بدون crash.
