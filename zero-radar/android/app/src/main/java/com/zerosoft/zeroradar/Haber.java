package com.zerosoft.zeroradar;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/** Bir haber başlığı ve RSS'ten okunup sesli okunacak hale getirilmesi. */
final class Haber {
    static final long DAY_MS = 24 * 3600_000L;
    private static final Locale TR = new Locale("tr", "TR");
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,8});");
    /** Sesli okununca işe yaramayan, haber olmayan başlıklar. */
    private static final Pattern NOT_NEWS = Pattern.compile("nöbetçi eczane|günün karikatürü|burç yorum|gazete manşet|canlı yayın");

    /** Okuma sırası; her konunun başında adı söylenir. */
    static final String[] TOPICS = {"Kıbrıs", "Gündem", "Dünya", "Teknoloji"};
    /** Teknoloji haberlerinde önce bunlar okunur. */
    private static final Pattern AI = Pattern.compile("yapay zek|\\bai\\b|chatgpt|openai|gemini|claude|anthropic|copilot|robot");

    final String title, source, topic;
    final long time;

    Haber(String title, String source, long time) { this(title, source, "Gündem", time); }

    Haber(String title, String source, String topic, long time) {
        this.title = title;
        this.source = source;
        this.topic = topic;
        this.time = time;
    }

    static List<Haber> parse(byte[] xml, String source) throws IOException { return parse(xml, source, "Gündem"); }

    static List<Haber> parse(byte[] xml, String source, String topic) throws IOException {
        List<Haber> out = new ArrayList<>();
        try {
            DocumentBuilder b = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            b.setEntityResolver((p, s) -> new InputSource(new ByteArrayInputStream(new byte[0]))); // dışarıdan dosya okutma
            b.setErrorHandler(null);
            NodeList items = b.parse(new ByteArrayInputStream(xml)).getElementsByTagName("item");
            for (int i = 0; i < items.getLength(); i++) {
                Element it = (Element) items.item(i);
                String title = clean(child(it, "title"));
                if (title.length() < 8 || NOT_NEWS.matcher(title.toLowerCase(TR)).find()) continue;
                out.add(new Haber(title, source, topic, time(child(it, "pubDate"))));
            }
        } catch (Exception e) {
            throw new IOException("Haberler okunamadı: " + source, e);
        }
        if ("Teknoloji".equals(topic)) { // yapay zekâ başlıkları öne (sıralama kararlı, gerisi yeniden eskiye kalır)
            out.sort((a, b) -> Boolean.compare(!AI.matcher(a.title.toLowerCase(TR)).find(), !AI.matcher(b.title.toLowerCase(TR)).find()));
        }
        return out;
    }

    private static String child(Element e, String name) {
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (name.equals(n.getNodeName())) return n.getTextContent();
        }
        return "";
    }

    private static long time(String s) {
        try {
            return ZonedDateTime.parse(s.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    /** HTML artıklarını, tırnakları ve üç noktaları temizler. */
    static String clean(String s) {
        s = s.replaceAll("<[^>]*>", " ");
        for (int pass = 0; pass < 2; pass++) { // bazı siteler iki kez kodluyor: &amp;#039;
            Matcher m = ENTITY.matcher(s);
            StringBuffer b = new StringBuffer();
            while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(decode(m.group(1), m.group())));
            s = m.appendTail(b).toString();
        }
        return s.replaceAll("[\"“”„«»‘]", "").replace('’', '\'').replace("…", ", ").replaceAll("\\.{3,}", ", ")
                .replaceAll("\\s+", " ").replaceAll(" ,", ",").replaceAll("[,\\s]+$", "").replaceAll("!{2,}", "!").trim();
    }

    private static String decode(String e, String whole) {
        try {
            if (e.startsWith("#x")) return new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
            if (e.startsWith("#")) return new String(Character.toChars(Integer.parseInt(e.substring(1))));
        } catch (IllegalArgumentException bad) {
            return " ";
        }
        switch (e) {
            case "amp": return "&";
            case "quot": case "ldquo": case "rdquo": return "\"";
            case "apos": case "rsquo": case "lsquo": return "'";
            case "lt": return "<";
            case "gt": return ">";
            case "nbsp": return " ";
            case "ndash": case "mdash": return "-";
            case "hellip": return "...";
            default: return whole;
        }
    }

    /** Kaynaklardan sırayla birer haber alır; eskileri ve aynı haberin tekrarını atlar; sonra konulara göre dizer. */
    static List<Haber> pick(List<List<Haber>> sources, int count, long now) { return pick(sources, count, now, new ArrayList<>()); }

    /** heard: daha önce okunan başlıklar; onlar ve benzerleri atlanır. */
    static List<Haber> pick(List<List<Haber>> sources, int count, long now, List<String> heard) {
        List<Haber> out = take(sources, count, now, heard);
        out.sort((a, b) -> Integer.compare(rank(a.topic), rank(b.topic)));
        return out;
    }

    static int rank(String topic) {
        for (int i = 0; i < TOPICS.length; i++) if (TOPICS[i].equals(topic)) return i;
        return 1;
    }

    private static List<Haber> take(List<List<Haber>> sources, int count, long now, List<String> heard) {
        List<Haber> out = new ArrayList<>();
        List<Set<String>> seen = new ArrayList<>();
        for (String t : heard) seen.add(stems(t));
        int longest = 0;
        for (List<Haber> l : sources) longest = Math.max(longest, l.size());
        for (int i = 0; i < longest; i++) {
            for (List<Haber> l : sources) {
                if (out.size() >= count) return out;
                if (i >= l.size()) continue;
                Haber h = l.get(i);
                if (h.time > 0 && now - h.time > DAY_MS) continue;
                Set<String> stems = stems(h.title);
                boolean twin = false;
                for (Set<String> s : seen) twin |= same(s, stems);
                if (twin) continue;
                seen.add(stems);
                out.add(h);
            }
        }
        return out;
    }

    /** Türkçe ekler değişse de aynı kelime sayılsın diye kelimelerin başı. */
    private static Set<String> stems(String title) {
        Set<String> out = new HashSet<>();
        for (String w : title.toLowerCase(TR).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() > 2) out.add(w.substring(0, Math.min(5, w.length())));
        }
        return out;
    }

    private static boolean same(Set<String> a, Set<String> b) {
        int common = 0;
        for (String s : a) if (b.contains(s)) common++;
        int least = Math.min(a.size(), b.size());
        return least > 0 && common >= 2 && common >= 0.6 * least;
    }
}
