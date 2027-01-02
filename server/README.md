# همگام‌سازی روی هاست خودتان (سی‌پنل)

نیاز: PHP 7.4 یا بالاتر (۶۴ بیتی، با `pdo_mysql`)، MySQL یا MariaDB، و SSL (آدرس `https`). وردپرس دست نمی‌خورد.

## نصب
1. **دیتابیس:** سی‌پنل ← MySQL Database Wizard. یک دیتابیس و یک کاربر **جدا از وردپرس** بسازید و ALL PRIVILEGES بدهید.
2. **فایل‌ها:** در File Manager داخل `public_html` پوشهٔ `mozkhan` بسازید و `api.php`، `backup.php`، `config.sample.php` و `.htaccess` را از پوشهٔ `server/mozkhan-api` آپلود کنید. (برای دیدن `.htaccess`: Settings ← Show Hidden Files)
3. **کلید:** روی کامپیوتر در PowerShell بسازید:
   ```powershell
   $b = New-Object byte[] 16; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); -join ($b | ForEach-Object { $_.ToString('x2') })
   ```
4. **تنظیمات:** `config.sample.php` را به `config.php` تغییر نام دهید و نام دیتابیس، کاربر، رمز و کلید را در آن بنویسید.
5. **برنامه:** تنظیمات ← «همگام‌سازی با هاست خودم». آدرس (مثلاً `example.com/mozkhan`) و کلید را وارد کنید. جدول‌ها خودکار ساخته می‌شوند.
6. **پشتیبان روزانه:** سی‌پنل ← Cron Jobs، یک بار در روز (`USER` نام کاربری سی‌پنل است):
   ```
   /usr/local/bin/php /home/USER/public_html/mozkhan/backup.php
   ```
   فایل‌ها در `~/mozkhan-backups` می‌مانند (۱۴ روز آخر). بازگرداندن: `php backup.php restore <فایل>`.

## انتقال اطلاعات
- **اول گوشی‌ای را وصل کنید که اطلاعات کامل دارد**؛ همه‌چیزِ آن به سرور می‌رود. بعد بقیهٔ گوشی‌ها.
- اگر الان با Firebase همگام هستید، قبلش مطمئن شوید آن گوشی همه‌چیز را دریافت کرده است. همهٔ گوشی‌ها باید به سرور منتقل شوند؛ گوشی‌ای که روی Firebase بماند دیگر با بقیه هماهنگ نیست.
- فایل پشتیبان JSON: «بازیابی» در تنظیمات؛ بعد خودکار به سرور می‌رود.

## امنیت
- هر کس کلید را داشته باشد به همهٔ اطلاعات دسترسی دارد. `config.php` را هیچ‌وقت در git نگذارید.
- اگر «آزمایش اتصال» با کد 403 یا 406 رد شد، معمولاً ModSecurity هاست است؛ از پشتیبانی هاست بخواهید برای این پوشه استثنا بگذارد.

## آزمایش (برای توسعه)
با یک سرور آزمایشی و دیتابیس **خالی**:
```
MOZKHAN_TEST_HOST=http://localhost:PORT/api.php MOZKHAN_TEST_KEY=... ./gradlew :app:testDebugUnitTest
```
