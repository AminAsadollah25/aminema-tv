# گزارش تست Aminema 0.27.1 / code75

- ریشهٔ مشکل: روی WebViewهایی که `WebViewFeature.MUTE_AUDIO` ندارند (باکس‌های Android 9)، `mediaPlaybackRequiresUserGesture=true` هنگام بارگذاری گذاشته می‌شد و تغییرش بعداً روی همان صفحه اثر نداشت؛ انتخاب کیفیت پیش از play هم JW را روی `buffering` با ویدیوی paused و `readyState=4` نگه می‌داشت تا مهلت ۱۲ ثانیه تمام شود.
- بازتولید روی امولاتور با غیرفعال‌کردن موقت `nativeMute` (فقط در بیلد آزمایشی): پیش از اصلاح ۱۵ بار `buffering` و سپس fail؛ پس از اصلاح Wicker، You Can See Everything، Shaun the Sheep و دو عنوان دیگر در کارت خانه و Wicker در صفحهٔ اطلاعات با ۴ تا ۶ poll (حدود ۳ ثانیه) پخش شدند. مسیر WebView جدید (`nativeMute=true`) هم سه عنوان را پخش کرد. پیکربندی صفحه: `autostart=false`، پس پیش از mute صدایی پخش نمی‌شود.
- دارایی‌ها: `aminema_intro.mp4` با H.264 CRF 20 (SSIM 0.992، ۱۲٫۴۶ به ۷٫۷۹ مگ)؛ پنج PNG به WebP q95 با sharp_yuv و همان ابعاد (۶٫۴۹ به ۱٫۰۲ مگ). مقایسهٔ بصری بُرش‌ها تفاوتی نشان نداد. اینترو روی امولاتور پخش و تمام شد (`intro.finished`)؛ همهٔ مصرف‌ها از `R.drawable` با BitmapFactory، Coil و `setImageResource`.
- ۲۱۴ تست واحد بدون خطا، `lintDebug` ۰ خطا (۱۵۶ هشدار قبلی)، `assembleDebug` موفق؛ نصب با `adb install -r` بدون پاک‌شدن داده.
- بررسی‌نشده: باکس واقعی (به adb وصل نبود) و صفحهٔ Journey/ردیف ژانر روی امولاتور (فقط از راه کد).
- فایل: `Aminema-0.27.1-debug.apk`، ۲۲٬۲۹۳٬۵۰۷ بایت. SHA-256: `42d64da1cc9363054e7b0e265bbcc9b40554a757a7a42306c4f2bb75cc56796c`. امضا `ba6ac8c4…ba13d3`.
