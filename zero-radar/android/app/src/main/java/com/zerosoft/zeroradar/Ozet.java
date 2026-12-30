package com.zerosoft.zeroradar;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Okunacak özet: sırayla hava, işler ve haberler. Her parça ileri geri atlanabilir. */
final class Ozet {
    enum Kind { WEATHER, TASKS, NEWS }

    static final class Part {
        final Kind kind;
        final String title, detail, say, badge;

        Part(Kind kind, String title, String detail, String say, String badge) {
            this.kind = kind;
            this.title = title;
            this.detail = detail;
            this.say = say;
            this.badge = badge;
        }
    }

    private static final Locale TR = new Locale("tr", "TR");
    private static final String[] ORDER = {"Bir", "İki", "Üç", "Dört", "Beş", "Altı", "Yedi", "Sekiz", "Dokuz", "On"};

    private Ozet() {}

    static String greeting(int hour) {
        return hour >= 5 && hour < 12 ? "Günaydın" : hour >= 12 && hour < 18 ? "İyi günler" : "İyi akşamlar";
    }

    static String date(LocalDateTime now) { return now.format(DateTimeFormatter.ofPattern("d MMMM EEEE", TR)); }

    /** weather ya da news null ise internetten alınamamıştır. */
    static List<Part> build(LocalDateTime now, Hava weather, List<String> events, List<Is> due,
                            List<String> nextEvents, List<Is> next, List<Haber> news) {
        List<Part> out = new ArrayList<>();
        String hello = greeting(now.getHour()) + ". Bugün " + date(now) + ". ";
        out.add(weather == null
                ? new Part(Kind.WEATHER, date(now), "Hava durumu alınamadı", hello + "Hava durumunu alamadım.", "–")
                : new Part(Kind.WEATHER, weather.title(), weather.detail(), hello + weather.say(), weather.now + "°"));

        List<String> todo = texts(events, due), later = texts(nextEvents, next);
        if (todo.isEmpty()) {
            out.add(new Part(Kind.TASKS, "Bugün için iş yok", "Aşağıdan ekleyebilirsin", "Bugün için yazılmış bir işin yok.", "0"));
        } else {
            out.add(tasks("Bugün", todo));
        }
        if (!later.isEmpty()) out.add(tasks("Yarın", later));

        if (news == null || news.isEmpty()) {
            out.add(new Part(Kind.NEWS, "Haber yok", news == null ? "İnternete bağlanılamadı" : "Son 24 saatte yeni haber bulunamadı",
                    news == null ? "Haberleri alamadım, internet bağlantını kontrol et." : "Son yirmi dört saatte yeni haber bulamadım.", "–"));
        } else {
            for (int i = 0; i < news.size(); i++) {
                Haber h = news.get(i);
                String order = (i + 1) + "/" + news.size();
                out.add(new Part(Kind.NEWS, h.title, "Haber " + order + " · " + h.source, (i == 0 ? "Haberler. " : "") + sentence(h.title), order));
            }
        }
        Part last = out.remove(out.size() - 1);
        out.add(new Part(last.kind, last.title, last.detail, last.say + " Özet bu kadar. İyi yolculuklar.", last.badge));
        return out;
    }

    private static List<String> texts(List<String> events, List<Is> tasks) {
        List<String> out = new ArrayList<>(events);
        for (Is i : tasks) out.add(i.text);
        return out;
    }

    private static Part tasks(String day, List<String> todo) {
        String title = day + " " + todo.size() + " işin var";
        StringBuilder say = new StringBuilder(title).append(". ");
        for (int i = 0; i < todo.size(); i++) {
            if (todo.size() > 1) say.append(i < ORDER.length ? ORDER[i] : "" + (i + 1)).append(": ");
            say.append(sentence(todo.get(i))).append(' ');
        }
        return new Part(Kind.TASKS, title, String.join(" · ", todo), say.toString().trim(), "" + todo.size());
    }

    private static String sentence(String s) { return s.matches(".*[.!?]$") ? s : s + "."; }
}
