# ATVLuncher

لانچر اندروید TV با تنظیمات فارسی، بر پایه پروژه CleanYourTV.

این نسخه برای استفاده شخصی روی تلویزیون‌های اندروید TV سازگار شده است. اگر می‌خواهید روی دستگاه دیگری نصب کنید، تنها کافی است بخش «نصب روی تلویزیون» را دنبال کنید و در صورت نیاز مقادیر `app/src/main/res/values/config.xml` را مطابق تلویزیون خود تغییر دهید.

## امکانات

- تاریخ شمسی و مناسبت‌های باستانی و جلالی و جهانی
- آب و هوا بر اساس موقعیت جغرافیایی
- پس‌زمینه و اسکرین‌سیور از پوشه عکس‌های دستگاه
- ردیف بازی‌های فوتبال از Football ۳۶۰
- ردیف ویدیوهای یوتیوب از کانال‌های دلخواه
- داک شش‌تایی و کتابخانه برنامه‌ها
- کادر سفید فوکوس بدون زوم
- پشتیبانی از برنامه‌های تلفن همراه
- صفحه تنظیمات انگلیسی و کوتاه
- سرویس دکمه Home و دکمه تنظیمات از طریق دسترس‌پذیری

## ساخت پروژه

```bash
cd launcher
./gradlew assembleRelease
```

فایل خروجی در مسیر زیر ساخته می‌شود:

```text
app/build/outputs/apk/release/app-release.apk
```

## نصب روی تلویزیون

۱. حالت Developer options و Wireless debugging را روی تلویزیون فعال کنید.
۲. از طریق `adb` به تلویزیون وصل شوید:

```bash
adb connect <tv-ip>:<port>
```

۳. بسته را نصب کنید:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

۴. دسترسی عکس‌ها را بدهید:

```bash
adb shell pm grant com.gathin.tvhome android.permission.READ_MEDIA_IMAGES
```

۵. سرویس دکمه Home و تنظیمات را فعال کنید:

```bash
adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
```

۶. در صورت نیاز، لانچر پیش‌فرض سیستم را غیرفعال کنید:

```bash
adb shell pm disable-user --user 0 <stock-launcher-package>
```

## اتصال به تلویزیون

برای اتصال از طریق `adb` می‌توانید از اسکریپت‌های موجود در ریشه پروژه استفاده کنید:

- برای ویندوز: `build-and-install.ps1`
- برای لینوکس و مک: `build-and-install.sh`

این اسکریپت‌ها بسته را می‌سازند، روی تلویزیون نصب می‌کنند و تنظیمات لازم را انجام می‌دهند.

## تنظیمات

تنظیمات اصلی در `app/src/main/res/values/config.xml` قرار دارد. برای سازگاری با تلویزیون دیگری، مقادیر زیر را بررسی کنید:

- تعداد ستون‌های داک: `columns`
- بسته‌های داک: `dock_apps`
- کد دکمه تنظیمات: `settings_key_keycodes`
- تاریخ شمسی، آب و هوا و مناسبت‌ها: `shamsi_date` و `show_weather` و `show_occasions`
- کتابخانه برنامه‌ها و حالت داک: `app_library` و `dock_only`
- انتخاب پس‌زمینه: `wallpaper_choice`

برای جزئیات بیشتر، مستندات ریشه پروژه و پوشه `docs` را ببینید.
