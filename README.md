# همراه | نقطه شروع پروژه سه‌نفره اندروید

اول [توافق تیم](docs/Team-Agreement.md)، [مسیرهای سرور](docs/routes.md) و [چک‌لیست فاز](docs/Acceptance.md) را بخوانید.

این بسته اسکلت توسعه است. ۱۷ ماژول شامل app، پنج core و یازده feature دارد. برای هر قابلیت محل ui، domain، data و تست جداست. منوی Debug فقط عنوان و ورودی مستقل صفحه‌ها را نمایش می‌دهد. اسکلت Hilt و وابستگی‌ها اضافه شده‌اند. پیاده‌سازی شبکه، DI سرویس‌ها، دیتابیس، نشست واقعی، تنظیمات، آیکون، پرداخت، اعلان و صفحات عملیاتی هنوز با تیم است. فایل‌های .gitkeep فقط پوشه‌ها را در Git نگه می‌دارند.

## شروع در ویندوز

فقط نفر اول ZIP را در مسیر کوتاه مثل C:\dev استخراج کند. در GitHub یک مخزن خالی بدون README بسازد، اعضا را دعوت کند و داخل پوشه Hamrah در PowerShell اجرا کند. OWNER و REPO را جایگزین کنید.

```powershell
git init -b main
git add .
git update-index --chmod=+x android/gradlew
git status
git commit -m "chore: bootstrap Android modules, API skeleton and team agreements"
git remote add origin https://github.com/OWNER/REPO.git
git push -u origin main
git switch -c develop
git push -u origin develop
git switch -c feature/auth-core
```

دو نفر دیگر همان مخزن را clone کنند. دستور زیر برای نفر دوم است. نفر سوم به جای feature/food-cart از feature/wallet-notification-ride استفاده کند.

```powershell
git clone -b develop https://github.com/OWNER/REPO.git Hamrah
cd Hamrah
git switch -c feature/food-cart
```

بعد از تغییر و بازبینی فایل‌های خودتان، commit و سپس git push -u origin HEAD بزنید. مقصد PR را develop بگذارید. برای به‌روز کردن شاخه خود بعد از ثبت تغییرات، git fetch origin و سپس git merge origin/develop را اجرا کنید. در GitHub بخش Actions وضعیت دو بررسی android و api را ببینید. تنظیمات اجرای خودکار به دسترسی مخزن بستگی دارد.

## اندروید

در Android Studio پوشه android را باز کنید. Gradle JDK را روی 17 بگذارید. SDK 35 و Build Tools را نصب کنید. مسیر SDK محلی است. اگر مسیر قبلی G:\Sdk هنوز معتبر است می‌توانید داخل android/local.properties بنویسید sdk.dir=G:/Sdk و آن را کامیت نکنید. اولین Sync اینترنت می‌خواهد. از ریشه مخزن اجرا کنید.

```powershell
cd android
.\gradlew.bat :app:assembleDebug testDebugUnitTest
.\gradlew.bat :core:session:testDebugUnitTest
cd ..
```

در لینوکس از bash gradlew استفاده کنید. خروجی مورد انتظار android/app/build/outputs/apk/debug/app-debug.apk است. برای گوشی متصل بعد از ساخت از adb install -r و مسیر APK استفاده کنید. تست‌های دستگاه را پس از نوشتن با connectedDebugAndroidTest اجرا کنید.

## سرور

Node.js 24 با پشتیبانی اجرای مستقیم TypeScript لازم است. اجرای اولیه به سرویس خارجی نیاز ندارد. در PowerShell از ریشه مخزن اجرا کنید.

```powershell
cd backend
npm.cmd ci
npm.cmd test
npm.cmd start
```

در پنجره دوم اجرا کنید.

```powershell
Invoke-RestMethod http://127.0.0.1:3000/api/v1/health
```

پاسخ data.status باید ok باشد. سایر مسیرهای تعریف‌شده عمداً 501 هستند. نقش‌های درج‌شده در routes.ts مشخصات قراردادند و هنوز مجوز اجرایی نیستند. قبل از فعال کردن هر مسیر کنترل دسترسی و تست آن را بنویسید. فعلاً فایل‌های routes.ts ثبت مسیر و server.ts پاسخ اولیه را مدیریت می‌کنند. با شروع پیاده‌سازی هر بخش، تست 501 آن را هم عوض کنید.

برای PostgreSQL محلی در صورت استفاده از Docker از داخل backend یک بار Copy-Item .env.example .env را اجرا کنید، POSTGRES_PASSWORD را محلی مقدار دهید و docker compose up -d db بزنید. این کار فقط دیتابیس خام را بالا می‌آورد. اتصال، migration و seed هنوز ایجاد نشده‌اند. برای اجرای آزمایشی روی گوشی USB می‌توانید adb reverse tcp:3000 tcp:3000 را بزنید و پس از پیاده‌سازی کلاینت از 127.0.0.1:3000 استفاده کنید. اگر HTTP محلی نیاز شد فقط در debug و محدود به میزبان تست مجازش کنید. برای ارائه سرور HTTPS قابل دسترس از گوشی آماده کنید.

## سه کار اول هر نفر

۱. نفر اول اتصال app به نشست و مسیرهای نقش‌ها، تنظیم API و ورود آزمایشی را در اولویت بگذارد.

۲. نفر دوم ابتدا مدل مشترک Food و Restaurant، داده نمونه و صفحه منو را بسازد. برای کار مستقل از PreviewSession در source set مخصوص debug استفاده کند.

۳. نفر سوم ابتدا مدل کیف پول، تست هم‌زمانی و ثبت سرویس اعلان را شروع کند. با نفر اول زمان اتصال و قطع دستگاه را مشخص کند.

در جلسه اول نام و مسئول واقعی هر ردیف توافق، زمان تحویل سامانه درس و ساعت ادغام روزانه را ثبت کنید. کلید سرویس‌ها، اطلاعات واقعی کاربران و فایل‌های محلی را وارد مخزن نکنید.
