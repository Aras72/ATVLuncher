package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** One couplet a day from Rumi, Hafez or Saadi: shuffled deck, no repeats until all are shown. */
final class Poem {
    static final class Entry {
        final String poet, verse;

        Entry(String poet, String verse) {
            this.poet = poet;
            this.verse = verse;
        }
    }

    static final Entry[] ALL = {
            // Rumi
            new Entry("مولوی", "بنمای رخ که باغ و گلستانم آرزوست\nبگشای لب که قند فراوانم آرزوست"),
            new Entry("مولوی", "ای یوسف خوش‌نام ما خوش می‌روی بر بام ما\nای در شکسته جام ما ای بر دریده دام ما"),
            new Entry("مولوی", "بشنو از نی چون حکایت می‌کند\nاز جدایی‌ها شکایت می‌کند"),
            new Entry("مولوی", "هر کسی کو دور ماند از اصل خویش\nباز جوید روزگار وصل خویش"),
            new Entry("مولوی", "آتش است این بانگ نای و نیست باد\nهر که این آتش ندارد نیست باد"),
            new Entry("مولوی", "ای بسا هندو و ترک هم‌زبان\nای بسا دو ترک چون بیگانگان"),
            new Entry("مولوی", "زین همرهان سست‌عناصر دلم گرفت\nشیر خدا و رستم دستانم آرزوست"),
            new Entry("مولوی", "آن نفسی که با خودی یار چو خار آیدت\nوان نفسی که بی‌خودی یار چه کار آیدت"),
            new Entry("مولوی", "بی همگان به سر شود بی تو به سر نمی‌شود\nداغ تو دارد این دلم جای دگر نمی‌شود"),
            new Entry("مولوی", "گفتم که روی خوبت از من چرا نهان است\nگفتا تو خود حجابی ور نه رخم عیان است"),
            new Entry("مولوی", "تو مرا جان و جهانی چه کنم جان و جهان را\nتو مرا گنج روانی چه کنم سود و زیان را"),
            new Entry("مولوی", "ای قوم به حج رفته کجایید کجایید\nمعشوق همین جاست بیایید بیایید"),
            new Entry("مولوی", "معشوقه به سامان شد تا باد چنین بادا\nکفرش همه ایمان شد تا باد چنین بادا"),
            new Entry("مولوی", "روزها فکر من این است و همه شب سخنم\nکه چرا غافل از احوال دل خویشتنم"),
            new Entry("مولوی", "بمیرید بمیرید در این عشق بمیرید\nدر این عشق چو مردید همه روح پذیرید"),
            new Entry("مولوی", "ای عاشقان ای عاشقان امروز ماییم و شما\nافتاده در غرقابه‌ای تا خود که داند آشنا"),
            // Hafez
            new Entry("حافظ", "الا یا ایها الساقی ادر کاسا و ناول‌ها\nکه عشق آسان نمود اول ولی افتاد مشکل‌ها"),
            new Entry("حافظ", "اگر آن ترک شیرازی به دست آرد دل ما را\nبه خال هندویش بخشم سمرقند و بخارا را"),
            new Entry("حافظ", "صلاح کار کجا و من خراب کجا\nببین تفاوت ره کز کجاست تا به کجا"),
            new Entry("حافظ", "صبا به لطف بگو آن غزال رعنا را\nکه سر به کوه و بیابان تو داده‌ای ما را"),
            new Entry("حافظ", "دل می‌رود ز دستم صاحب‌دلان خدا را\nدردا که راز پنهان خواهد شد آشکارا"),
            new Entry("حافظ", "یوسف گمگشته بازآید به کنعان غم مخور\nکلبه احزان شود روزی گلستان غم مخور"),
            new Entry("حافظ", "هر آن که جانب اهل خدا نگه دارد\nخداش در همه حال از بلا نگه دارد"),
            new Entry("حافظ", "سینه مالامال درد است ای دریغا مرهمی\nدل ز تنهایی به جان آمد خدا را همدمی"),
            new Entry("حافظ", "دوش دیدم که ملائک در میخانه زدند\nگل آدم بسرشتند و به پیمانه زدند"),
            new Entry("حافظ", "رسید مژده که ایام غم نخواهد ماند\nچنان نماند چنین نیز هم نخواهد ماند"),
            new Entry("حافظ", "زان یار دلنوازم شکری‌ست با شکایت\nگر نکته‌دان عشقی بشنو تو این حکایت"),
            new Entry("حافظ", "دوش از مسجد سوی میخانه آمد پیر ما\nچیست یاران طریقت بعد از این تدبیر ما"),
            new Entry("حافظ", "سال‌ها دل طلب جام جم از ما می‌کرد\nوان چه خود داشت ز بیگانه تمنا می‌کرد"),
            new Entry("حافظ", "ما ز یاران چشم یاری داشتیم\nخود غلط بود آنچه می‌پنداشتیم"),
            new Entry("حافظ", "ای پادشه خوبان داد از غم تنهایی\nدل بی تو به جان آمد وقت است که بازآیی"),
            new Entry("حافظ", "در ازل پرتو حسنت ز تجلی دم زد\nعشق پیدا شد و آتش به همه عالم زد"),
            // Saadi
            new Entry("سعدی", "بگذار تا مقابل روی تو بگذریم\nدزدیده در شمایل خوب تو بنگریم"),
            new Entry("سعدی", "هر که دلارام دید از دلش آرام رفت\nچشم ندارد خلاص هر که در این دام رفت"),
            new Entry("سعدی", "ای ساربان آهسته ران کارام جانم می‌رود\nوان دل که با خود داشتم با دلستانم می‌رود"),
            new Entry("سعدی", "من ندانستم از اول که تو بی‌مهر و وفایی\nعهد نابستن از آن به که ببندی و نپایی"),
            new Entry("سعدی", "همه عمر برندارم سر از این خمار مستی\nکه هنوز من نبودم که تو در دلم نشستی"),
            new Entry("سعدی", "به جهان خرم از آنم که جهان خرم از اوست\nعاشقم بر همه عالم که همه عالم از اوست"),
            new Entry("سعدی", "خوش‌تر از دوران عشق ایام نیست\nبامداد عاشقان را شام نیست"),
            new Entry("سعدی", "تن آدمی شریف است به جان آدمیت\nنه همین لباس زیباست نشان آدمیت"),
            new Entry("سعدی", "بنی‌آدم اعضای یک پیکرند\nکه در آفرینش ز یک گوهرند"),
            new Entry("سعدی", "چو عضوی به درد آورد روزگار\nدگر عضوها را نماند قرار"),
            new Entry("سعدی", "تو کز محنت دیگران بی‌غمی\nنشاید که نامت نهند آدمی"),
            new Entry("سعدی", "رسد آدمی به جایی که به جز خدا نبیند\nبنگر که تا چه حد است مکان آدمیت"),
            new Entry("سعدی", "عبادت به جز خدمت خلق نیست\nبه تسبیح و سجاده و دلق نیست"),
            new Entry("سعدی", "سعدیا مرد نکونام نمیرد هرگز\nمرده آن است که نامش به نکویی نبرند"),
            new Entry("سعدی", "از هر چه می‌رود سخن دوست خوش‌تر است\nپیغام آشنا نفس روح‌پرور است"),
            new Entry("سعدی", "بگذار تا بگریم چون ابر در بهاران\nکز سنگ ناله خیزد روز وداع یاران"),
    };

    private static final String PREFS = "home_poem";
    private static final String DAY = "day", INDEX = "index", DECK = "deck";

    private Poem() {
    }

    /** Today's poem: same all day, a new non-repeating one when the date changes. */
    static Entry forDay(Context c, LocalDate day) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String today = day.toString();
        int current = p.getInt(INDEX, -1);
        if (today.equals(p.getString(DAY, "")) && current >= 0 && current < ALL.length) return ALL[current];
        List<Integer> deck = new ArrayList<>();
        String saved = p.getString(DECK, "");
        if (saved != null && !saved.isEmpty()) {
            for (String s : saved.split(",")) {
                try {
                    int n = Integer.parseInt(s);
                    if (n >= 0 && n < ALL.length) deck.add(n);
                } catch (NumberFormatException ignored) {
                    // skip a damaged entry
                }
            }
        }
        int next = takeNext(deck, current, new Random());
        p.edit().putString(DAY, today).putInt(INDEX, next).putString(DECK, join(deck)).apply();
        return ALL[next];
    }

    /** Pops the next index from a shuffled deck; reshuffles when empty and never repeats the previous index. */
    static int takeNext(List<Integer> deck, int last, Random random) {
        if (deck.isEmpty()) {
            for (int i = 0; i < ALL.length; i++) deck.add(i);
            Collections.shuffle(deck, random);
            if (deck.size() > 1 && deck.get(0) == last) Collections.swap(deck, 0, 1);
        }
        int next = deck.remove(0);
        if (next == last && !deck.isEmpty()) {
            int other = deck.remove(0);
            deck.add(next);
            next = other;
        }
        return next;
    }

    private static String join(List<Integer> deck) {
        StringBuilder sb = new StringBuilder();
        for (int n : deck) {
            if (sb.length() > 0) sb.append(',');
            sb.append(n);
        }
        return sb.toString();
    }
}
