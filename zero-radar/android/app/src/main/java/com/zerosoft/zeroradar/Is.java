package com.zerosoft.zeroradar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Yapılacak iş. Listeyi web tarafı (src/daily.js) tutar; burada yalnızca okunacaklar seçilir. */
final class Is {
    /** null: her gün */
    final LocalDate day;
    final String text;
    /** "Her gün" işinin en son yapıldığı gün */
    final LocalDate doneOn;

    Is(LocalDate day, String text, LocalDate doneOn) {
        this.day = day;
        this.text = text;
        this.doneOn = doneOn;
    }

    /** Bugün okunacaklar: bugünün işleri ve günü geçmiş ama yapılmamış olanlar. */
    static List<Is> today(List<Is> all, LocalDate today) {
        List<Is> out = new ArrayList<>();
        for (Is i : all) if (i.day == null ? !today.equals(i.doneOn) : !i.day.isAfter(today)) out.add(i);
        return out;
    }

    /** Yalnızca yarına yazılanlar; her gün yapılanlar yarın zaten okunacak. */
    static List<Is> tomorrow(List<Is> all, LocalDate today) {
        List<Is> out = new ArrayList<>();
        for (Is i : all) if (today.plusDays(1).equals(i.day)) out.add(i);
        return out;
    }

    static List<Is> parse(String json) {
        List<Is> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String text = o.optString("text").trim();
                if (!text.isEmpty()) out.add(new Is(date(o, "day"), text, date(o, "doneOn")));
            }
        } catch (JSONException | java.time.DateTimeException e) {
            return out;
        }
        return out;
    }

    private static LocalDate date(JSONObject o, String key) {
        String s = o.isNull(key) ? "" : o.optString(key);
        return s.isEmpty() ? null : LocalDate.parse(s);
    }
}
