# ساخت APK بدون Android Studio (با GitHub)

1. در github.com یک حساب بساز و یک مخزن (Repository) جدید بساز. خصوصی (Private) باشد بهتر است.
2. محتوای همین پوشه را در مخزن آپلود کن (Add file ← Upload files). پوشه‌ی `.github` هم باید آپلود شود.
   اگر پوشه‌ی `.github` آپلود نشد، در مخزن Add file ← Create new file بزن، اسم فایل را
   `.github/workflows/build.yml` بگذار و محتوای فایل همین مسیر را در آن بچسبان.
3. به تب **Actions** برو. اگر پرسید، Enable کن. روی «Build APK» بزن و **Run workflow**.
4. بعد از حدود ۵ تا ۱۰ دقیقه، اجرا که سبز شد، واردش شو. پایین صفحه در بخش **Artifacts**
   فایل `PolBox-debug-apk` را دانلود کن. داخل زیپ آن `app-debug.apk` است.
5. APK را به گوشی بفرست و نصب کن (اجازه‌ی نصب از منبع ناشناس را بده).

اگر ساخت قرمز شد، متن خطا را از صفحه‌ی Actions کپی کن و برای من بفرست.
