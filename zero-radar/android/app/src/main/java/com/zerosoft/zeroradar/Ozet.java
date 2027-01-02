package com.zerosoft.zeroradar;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Okunacak özet: sırayla hava, işler ve haberler. Her parça ileri geri atlanabilir. */
final class Ozet {
    enum Kind { WEATHER, TASKS, NEWS }
    /** FULL: günün ilk binişi ya da "Özeti dinle". UPDATE: sonraki binişler. PREVIEW: Bugün ekranındaki liste. */
    enum Mode { FULL, UPDATE, PREVIEW }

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
            addNews(out, news, "Haberler. ");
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

    /** Sonraki binişler: selam ve yalnızca yeni haberler. Haber yoksa kısa bir "hazırım". */
    static List<Part> update(LocalDateTime now, List<Haber> news) {
        List<Part> out = new ArrayList<>();
        String hello = greeting(now.getHour()) + ". ";
        if (news == null || news.isEmpty()) {
            String why = news == null ? "Haberleri alamadım." : "Son binişinden beri yeni haber yok.";
            out.add(new Part(Kind.NEWS, "Yeni haber yok", news == null ? "İnternete bağlanılamadı" : "Hepsini dinledin",
                    hello + "Ziro hazır. " + why + " İyi yolculuklar.", "–"));
            return out;
        }
        addNews(out, news, hello + "Son binişinden beri " + count(news.size()) + " yeni haber var. ");
        Part last = out.remove(out.size() - 1);
        out.add(new Part(last.kind, last.title, last.detail, last.say + " Haberler bu kadar. İyi yolculuklar.", last.badge));
        return out;
    }

    private static String count(int n) { return n <= ORDER.length ? ORDER[n - 1].toLowerCase(TR) : "" + n; }

    private static void addNews(List<Part> out, List<Haber> news, String intro) {
        for (int i = 0; i < news.size(); i++) {
            Haber h = news.get(i);
            String order = (i + 1) + "/" + news.size();
            boolean newTopic = i == 0 || !h.topic.equals(news.get(i - 1).topic);
            String head = (i == 0 ? intro : "") + (newTopic ? topicIntro(h.topic) + " " : "");
            out.add(new Part(Kind.NEWS, h.title, "Haber " + order + " · " + h.source, head + sentence(h.title), order));
        }
    }

    static String topicIntro(String topic) {
        switch (topic) {
            case "Kıbrıs": return "Kıbrıs'tan.";
            case "Dünya": return "Dünyadan.";
            case "Teknoloji": return "Teknoloji ve yapay zekâdan.";
            default: return "Gündemden.";
        }
    }

    private static String sentence(String s) { return s.matches(".*[.!?]$") ? s : s + "."; }
}
