# ATVLuncher

لانچر اندروید TV با طراحی اختصاصی برای تلویزیون‌های فارسی‌زبان.

این پروژه یک لانچر مستقل است که با الهام از CleanYourTV ساخته شده، اما ظاهر و رفتار آن بازطراحی شده است: اندازه‌ها، دکمه‌ها، ساعت، تاریخ، فونت، ردیف‌های برنامه‌ها و منوها تغییر کرده‌اند و برای استفاده روی تلویزیون‌های اندروید TV بهینه شده‌اند.

![ATVLuncher](launcher/docs/home.png)

## امکانات

- ساعت، تاریخ شمسی و آب‌وهوا با شهر قابل انتخاب
- یک شعر روزانه از مولوی، حافظ و سعدی زیر ساعت؛ همان شعر تمام روز می‌ماند و هر روز فقط یک بار عوض می‌شود
- پس‌زمینه و اسکرین‌سیور از هر پوشه‌ای از عکس‌ها که خودتان انتخاب می‌کنید
- ردیف «فیلم‌های جدید» از IMDb بالای بازی‌های امروز
- ردیف بازی‌های فوتبال از Football 360
- ردیف ویدیوهای تازهٔ یوتیوب از کانال‌های دلخواه
- داک شش‌تایی و کتابخانه برنامه‌ها
- کادر سفید فوکوس بدون زوم
- پشتیبانی از برنامه‌های موبایل
- منوی کنترل برنامه‌ها: افزودن به داک، Move، حذف از صفحه هوم و اطلاعات برنامه
- صفحه تنظیمات فارسی‌پسند و کوتاه برای پس‌زمینه، شهر، ردیف‌ها و کانال‌های یوتیوب
- به‌روزرسانی در برنامه: نگه‌داشتن OK روی دکمهٔ تنظیمات ← «بررسی به‌روزرسانی»؛ نسخهٔ تازه را از GitHub Releases می‌گیرد، SHA-256 آن را بررسی می‌کند و APK امضاشده را بدون مرورگر نصب می‌کند
- سرویس دکمه Home و دکمه تنظیمات از طریق دسترس‌پذیری

## شخصی‌سازی‌های پیش‌فرض

تمام تنظیماتی که ما استفاده می‌کنیم در همین مخزن ذخیره شده‌اند. هر کسی که پروژه را از گیت‌هاب نصب کند، همین شخصی‌سازی‌ها را می‌بیند: چینش داک، ردیف‌ها، پس‌زمینه، اسکرین‌سیور، فونت‌ها، شهر پیش‌فرض پردیس، پوشهٔ `Pictures` و رفتار منوها.

برای استفاده روی تلویزیون دیگری، تنها کافی است مقادیر `launcher/app/src/main/res/values/config.xml` را مطابق دستگاه خود تغییر دهید.

تنظیمات پس‌زمینه (پوشهٔ عکس، شهر آب‌وهوا، فاصلهٔ تغییر عکس، ردیف‌های قابل نمایش و کانال‌های یوتیوب) از دکمهٔ تنظیمات پس‌زمینه روی صفحهٔ Home عوض می‌شوند و بدون restart اعمال می‌شوند.

## ساخت و نصب

### ساخت

```bash
cd launcher
./gradlew assembleRelease
```

خروجی در مسیر زیر ساخته می‌شود:

```text
app/build/outputs/apk/release/app-release.apk
```

### امضای انتشار

نسخه‌های رسمی با کلید دائمی ATVLuncher (`CN=ATVLuncher, O=Aras72, C=IR`، RSA 4096) امضا می‌شوند تا نسخه‌های بعدی بتوانند روی نسخهٔ نصب‌شده به‌روزرسانی شوند. اثر انگشت SHA-256 گواهی کلید: `9D:82:9F:BC:64:26:9C:93:01:19:A3:38:C3:A5:66:F8:26:EA:BA:D2:9A:9D:C1:76:B4:66:DF:D1:E7:B2:A0:18`.

گردش‌کار `.github/workflows/release.yml` هنگام push برچسب `v*` این کار را انجام می‌دهد: تست‌ها را اجرا می‌کند، APK را با کلید می‌سازد، امضا را با `apksigner` بررسی می‌کند و `ATVLuncher-v<نسخه>.apk`، فایل `.sha256` و `latest.json` را در GitHub Release می‌گذارد. کلید از Secretهای مخزن (`KEYSTORE_BASE64`، `KEYSTORE_PASSWORD`، `KEY_ALIAS`، `KEY_PASSWORD`) خوانده می‌شود. ساخت محلی بدون این متغیرها با کلید debug امضا می‌شود؛ برای ساخت امضاشدهٔ محلی، متغیرهای `KEYSTORE_FILE`، `KEYSTORE_PASSWORD`، `KEY_ALIAS` و `KEY_PASSWORD` را تنظیم کنید.

### نصب دستی با adb

```bash
adb connect <tv-ip>:<port>
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell pm grant com.gathin.tvhome android.permission.READ_MEDIA_IMAGES
adb shell pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION
adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
```

در صورت نیاز، لانچر پیش‌فرض سیستم را غیرفعال کنید (حذف نکنید):

```bash
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

### نصب خودکار با اسکریپت‌های مخزن

اسکریپت‌ها APK را می‌سازند، روی تلویزیون نصب می‌کنند، دسترسی عکس‌ها و موقعیت مکانی را می‌دهند، سرویس دکمه Home را فعال می‌کنند و لانچر پیش‌فرض را کنار می‌گذارند:

```bash
cd launcher
TV_HOST=192.168.1.50 ./build-and-install.sh
```

روی ویندوز (PowerShell):

```powershell
cd launcher
.\build-and-install.ps1 -TvHost 192.168.1.50
```

این اسکریپت‌ها از `tools/tv.py`، `tools/b64push.py` و `tools/requirements.txt` استفاده می‌کنند. پیش از اجرا یک‌بار محیط پایتون بسازید:

```bash
python3 -m venv tools/venv
tools/venv/bin/pip install -r tools/requirements.txt
```

## تست و CI

- تست‌های واحد در `launcher/app/src/test` هستند و با Gradle اجرا می‌شوند:

```bash
cd launcher
./gradlew testReleaseUnitTest
```

- گردش‌کار GitHub Actions در `.github/workflows/ci.yml` روی برنچ `master` دستور `./gradlew --no-daemon testReleaseUnitTest assembleRelease` را اجرا می‌کند (تست‌های واحد و build نسخهٔ release) و همین دستور با کلید دائمی در گردش‌کار `.github/workflows/release.yml` هنگام انتشار برچسب `v*` هم اجرا می‌شود.
- نسخهٔ نهایی روی تلویزیون واقعی نصب و تست شده است: سرویس دکمه Home، منوها، جابه‌جایی برنامه‌ها، صفحه تنظیمات، پس‌زمینه و اسکرین‌سیور.

## ساختار پروژه

- `launcher/`: اپلیکیشن اندروید TV (سورس، تست‌ها، Gradle و اسکریپت‌های ساخت و نصب)
- `launcher/app/src/main/res/values/config.xml`: تنظیمات پیش‌فرض دستگاه
- `launcher/docs/home.png`: تصویر صفحهٔ Home در همین راهنما
- `tools/`: فقط ابزارهای لازم برای اسکریپت‌های نصب (`tv.py`، `b64push.py`، `requirements.txt`)
- `.github/workflows/ci.yml`: تست و build روی GitHub Actions
- `.github/workflows/release.yml`: ساخت امضاشده و انتشار GitHub Release برای برچسب‌های `v*`

## مقایسه با لانچر پیش‌فرض گوگل

عدد کلی برای «سرعت» کل تلویزیون وجود ندارد و این پروژه هم درصد ساختگی اعلام نمی‌کند. آنچه روی تلویزیون AIWA AI PONT با اندروید ۱۴ اندازه گرفتیم، مصرف رم و حجم خود لانچر است:

- مصرف رم پایدار لانچر: حدود ۸۵ مگابایت در برابر حدود ۹۴ مگابایت لانچر پیش‌فرض گوگل (`com.google.android.apps.tv.launcherx`)؛ یعنی حدود ۱۰٪ کمتر. اندازه‌گیری با `dumpsys meminfo` بعد از چند ثانیه ثابت‌شدن هر دو لانچر انجام شد.
- حجم فایل نصب: حدود ۰٫۸۳ مگابایت در برابر حدود ۲۳ مگابایت فایل پایهٔ لانچر گوگل (با فایل‌های تقسیم‌شده‌اش حدود ۲۴ مگابایت)؛ یعنی بیش از ۹۵٪ کوچک‌تر.
- راه‌اندازی سرد: روی همین دستگاه حدود ۱٫۳ تا ۱٫۶۵ ثانیه، در برابر ۰٫۷۷ تا ۱٫۱۴ ثانیه برای لانچر گوگل؛ پس در باز شدن اولیه سریع‌تر نیست.

روش کار هم همین است: یک لانچر سبک با فایل نصبی زیر یک مگابایت به جای لانچر سنگین گوگل، غیرفعال‌کردن لانچر پیش‌فرض و `com.google.android.tungsten.setupwraith` با `pm disable-user` (غیرفعال، نه حذف) و نبود محتوای پیشنهادی سنگین گوگل. نتیجهٔ محسوس، مصرف رم و فضای کمتر است، نه ضریب سرعت مشخص برای کل تلویزیون.

## مجوزها و لایسنس‌ها

- لایسنس پروژه در `LICENSE` است.
- لایسنس فونت وزیرمتن و Outfit در `launcher/FONT-LICENSE-OFL.txt` و لایسنس آیکون‌ها در `launcher/ICONS-LICENSE-FLUENT-EMOJI.txt` است.

## الهام

این پروژه با الهام از CleanYourTV ساخته شده است، اما یک نسخهٔ بازطراحی‌شده با ظاهر، اندازه‌ها، فونت‌ها و قابلیت‌های متفاوت است.
