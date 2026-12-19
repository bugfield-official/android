package org.bugfield.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The app's words in the player's language, from Fluent files: the PC launcher's
 * {@code launcher.ftl} (shared messages) and the app's own {@code app.ftl}, one folder per
 * language. A message missing from the player's language comes from English.
 *
 * <p>Reads the part of Fluent the launcher's files use: comments, messages, {@code { $arg }},
 * string literals and select expressions ({@code { $n -> [one] … *[other] … }}), whose number
 * keys match by value, then by plural category.
 */
public final class Catalog {
    /** The language every message exists in. */
    public static final String ENGLISH = "en";

    /** A language's plural category for a number ("one", "few", "other"…). */
    public interface Plurals {
        String select(String language, long n);
    }

    /** English and languages like it: 1 is "one", everything else "other". */
    public static final Plurals ENGLISH_PLURALS = (language, n) -> n == 1 ? "one" : "other";

    private final Map<String, Map<String, List<Node>>> languages;
    /** Languages to look in, best first, English last. */
    private final List<String> order;
    private final Plurals plurals;

    private Catalog(Map<String, Map<String, List<Node>>> languages, List<String> order, Plurals plurals) {
        this.languages = languages;
        this.order = order;
        this.plurals = plurals;
    }

    /** Builds the catalog for {@code locale} from each language's Fluent sources (by language
    *  tag). */
    public static Catalog of(Map<String, List<String>> sources, Locale locale, Plurals plurals, List<String> problems) {
        Map<String, Map<String, List<Node>>> languages = new HashMap<>();
        for (Map.Entry<String, List<String>> e : sources.entrySet()) {
            Map<String, List<Node>> messages = new LinkedHashMap<>();
            for (String source : e.getValue()) parse(source, messages, e.getKey(), problems);
            languages.put(e.getKey(), messages);
        }
        return new Catalog(languages, order(languages.keySet(), locale), plurals);
    }

    /** The languages to look in for {@code locale}: its full tag, language-script,
     *  language-region, the language alone; then English. */
    static List<String> order(Iterable<String> have, Locale locale) {
        List<String> wanted = new ArrayList<>();
        String tag = locale.toLanguageTag();
        // The tag has today's code where getLanguage may give the old one: id (in), he (iw) and
        // yi (ji).
        String lang = tag.split("-", 2)[0];
        wanted.add(tag);
        if (!locale.getScript().isEmpty()) wanted.add(lang + "-" + locale.getScript());
        if (!locale.getCountry().isEmpty()) wanted.add(lang + "-" + locale.getCountry());
        wanted.add(lang);
        List<String> out = new ArrayList<>();
        for (String w : wanted) {
            for (String h : have) {
                if (h.equalsIgnoreCase(w) && !out.contains(h)) out.add(h);
            }
        }
        if (!out.contains(ENGLISH)) out.add(ENGLISH);
        return out;
    }

    /** The language most messages come from. */
    public String language() {
        return order.get(0);
    }

    public boolean has(String id) {
        Map<String, List<Node>> english = languages.get(ENGLISH);
        return english != null && english.containsKey(id);
    }

    /** The message {@code id} filled with {@code args} (name, value, name, value…); the id
     *  itself when no language has it. */
    public String format(String id, Object... args) {
        for (String lang : order) {
            Map<String, List<Node>> messages = languages.get(lang);
            List<Node> pattern = messages == null ? null : messages.get(id);
            if (pattern == null) continue;
            Map<String, Object> values = new HashMap<>();
            for (int i = 0; i + 1 < args.length; i += 2) values.put(String.valueOf(args[i]), args[i + 1]);
            StringBuilder out = new StringBuilder();
            write(pattern, values, lang, out);
            return out.toString();
        }
        return id;
    }

    private void write(List<Node> pattern, Map<String, Object> values, String lang, StringBuilder out) {
        for (Node n : pattern) {
            if (n instanceof Text) {
                out.append(((Text) n).text);
            } else if (n instanceof Var) {
                Object v = values.get(((Var) n).name);
                out.append(v == null ? "{$" + ((Var) n).name + "}" : v.toString());
            } else {
                Select s = (Select) n;
                write(s.pick(values.get(s.name), lang, plurals).value, values, lang, out);
            }
        }
    }

    // ---- reading Fluent ----

    interface Node {}

    static final class Text implements Node {
        final String text;

        Text(String text) {
            this.text = text;
        }
    }

    static final class Var implements Node {
        final String name;

        Var(String name) {
            this.name = name;
        }
    }

    static final class Variant {
        final String key;
        final List<Node> value;

        Variant(String key, List<Node> value) {
            this.key = key;
            this.value = value;
        }
    }

    static final class Select implements Node {
        final String name;
        final List<Variant> variants;
        final int fallback;

        Select(String name, List<Variant> variants, int fallback) {
            this.name = name;
            this.variants = variants;
            this.fallback = fallback;
        }

        Variant pick(Object value, String lang, Plurals plurals) {
            if (value instanceof Number) {
                long n = ((Number) value).longValue();
                for (Variant v : variants) if (v.key.equals(Long.toString(n))) return v;
                String category = plurals.select(lang, n);
                for (Variant v : variants) if (v.key.equals(category)) return v;
            } else if (value != null) {
                for (Variant v : variants) if (v.key.equals(value.toString())) return v;
            }
            return variants.get(fallback);
        }
    }

    /** Reads {@code source}'s messages into {@code into}; a message that does not read is left
     *  out and named in {@code problems}. */
    static void parse(String source, Map<String, List<Node>> into, String lang, List<String> problems) {
        String[] lines = source.replace("\r\n", "\n").split("\n", -1);
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.isEmpty() || line.startsWith("#") || Character.isWhitespace(line.charAt(0))) {
                i++;
                continue;
            }
            int eq = line.indexOf('=');
            String id = eq < 0 ? "" : line.substring(0, eq).trim();
            if (!id.matches("[a-zA-Z][a-zA-Z0-9_-]*")) {
                problems.add(lang + ": line " + (i + 1) + " does not read");
                i++;
                continue;
            }
            StringBuilder raw = new StringBuilder(line.substring(eq + 1));
            int depth = depth(line.substring(eq + 1));
            int start = i;
            i++;
            // The message continues on indented lines, and, while a { is open, on lines that close
            // it or start a choice ("}", "[key]", "*[key]"). Anything else at the start of a line
            // begins something new.
            while (i < lines.length) {
                String next = lines[i];
                boolean indented = !next.isEmpty() && Character.isWhitespace(next.charAt(0)) && !next.trim().isEmpty();
                boolean inChoice = depth > 0 && !next.isEmpty() && "}[*".indexOf(next.charAt(0)) >= 0;
                if (!indented && !inChoice) break;
                raw.append('\n').append(next);
                depth += depth(next);
                i++;
            }
            try {
                Reader r = new Reader(raw.toString());
                List<Node> pattern = r.pattern(false);
                if (!r.done()) throw new IllegalArgumentException("text after the message");
                if (into.containsKey(id)) problems.add(lang + ": " + id + " is there twice");
                into.put(id, pattern);
            } catch (IllegalArgumentException e) {
                problems.add(lang + ": " + id + " (line " + (start + 1) + "): " + e.getMessage());
            }
        }
    }

    private static int depth(String s) {
        int d = 0;
        boolean quoted = false;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '"') quoted = !quoted;
            else if (!quoted && c == '{') d++;
            else if (!quoted && c == '}') d--;
        }
        return d;
    }

    /** Reads one message's value. */
    private static final class Reader {
        private final String s;
        private int at;

        Reader(String s) {
            this.s = s;
        }

        boolean done() {
            return at >= s.length();
        }

        /** Text and placeables, to the end (a variant's: to the end of its line). */
        List<Node> pattern(boolean variant) {
            List<Node> out = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            boolean lineStart = !variant;
            while (at < s.length()) {
                char c = s.charAt(at);
                if (c == '\n') {
                    if (variant) break;
                    // A new line of the message: its indent is not text.
                    at++;
                    while (at < s.length() && (s.charAt(at) == ' ' || s.charAt(at) == '\t')) at++;
                    if (text.length() > 0 || !out.isEmpty()) text.append('\n');
                    continue;
                }
                if (lineStart && c == ' ' && text.length() == 0 && out.isEmpty()) {
                    at++;
                    continue;
                }
                lineStart = false;
                if (c == '}') {
                    if (variant) break;
                    throw new IllegalArgumentException("a } with no {");
                }
                if (c == '{') {
                    if (text.length() > 0) out.add(new Text(text.toString()));
                    text.setLength(0);
                    at++;
                    placeable(out);
                    continue;
                }
                text.append(c);
                at++;
            }
            if (text.length() > 0) out.add(new Text(stripEnd(text.toString())));
            if (variant && !out.isEmpty() && out.get(0) instanceof Text) {
                out.set(0, new Text(((Text) out.get(0)).text.replaceAll("^\\s+", "")));
            }
            return out;
        }

        private void placeable(List<Node> out) {
            space();
            if (at < s.length() && s.charAt(at) == '"') {
                int end = s.indexOf('"', at + 1);
                if (end < 0) throw new IllegalArgumentException("a string with no end");
                out.add(new Text(s.substring(at + 1, end)));
                at = end + 1;
                close();
                return;
            }
            if (at >= s.length() || s.charAt(at) != '$') throw new IllegalArgumentException("only { $name } and { \"text\" } read");
            at++;
            String name = name();
            space();
            if (s.startsWith("->", at)) {
                at += 2;
                out.add(select(name));
                return;
            }
            out.add(new Var(name));
            close();
        }

        private Select select(String name) {
            List<Variant> variants = new ArrayList<>();
            int fallback = -1;
            while (true) {
                space();
                if (at >= s.length()) throw new IllegalArgumentException("a choice with no end");
                char c = s.charAt(at);
                if (c == '}') {
                    at++;
                    break;
                }
                boolean isDefault = c == '*';
                if (isDefault) at++;
                if (at >= s.length() || s.charAt(at) != '[') throw new IllegalArgumentException("a choice needs [key]");
                int end = s.indexOf(']', at);
                if (end < 0) throw new IllegalArgumentException("a [key with no ]");
                String key = s.substring(at + 1, end).trim();
                at = end + 1;
                if (isDefault) {
                    if (fallback >= 0) throw new IllegalArgumentException("two * choices");
                    fallback = variants.size();
                }
                variants.add(new Variant(key, pattern(true)));
            }
            if (fallback < 0) throw new IllegalArgumentException("a choice needs one *[default]");
            return new Select(name, variants, fallback);
        }

        private String name() {
            int start = at;
            while (at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || s.charAt(at) == '_' || s.charAt(at) == '-')) at++;
            if (at == start) throw new IllegalArgumentException("a $ with no name");
            return s.substring(start, at);
        }

        private void close() {
            space();
            if (at >= s.length() || s.charAt(at) != '}') throw new IllegalArgumentException("a { with no }");
            at++;
        }

        private void space() {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) at++;
        }

        private static String stripEnd(String t) {
            int e = t.length();
            while (e > 0 && Character.isWhitespace(t.charAt(e - 1))) e--;
            return t.substring(0, e);
        }
    }
}
