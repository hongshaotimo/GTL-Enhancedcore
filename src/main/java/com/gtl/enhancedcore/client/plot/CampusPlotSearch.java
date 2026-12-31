package com.gtl.enhancedcore.client.plot;

import com.gtl.enhancedcore.client.search.PhoneticSearchMatcher;
import java.text.Normalizer;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Local name/ID/pinyin matching. Each whitespace-separated query term must match an alias. */
public final class CampusPlotSearch {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private CampusPlotSearch() {}

    /** Rebuild only when localized names or upgrade aliases change, then retain the handles. */
    public static Aliases prepare(Collection<String> aliases) {
        var identifiers = new LinkedHashSet<String>();
        var names = new LinkedHashSet<String>();
        for (String alias : aliases) {
            String literal = canonical(alias);
            int colon = literal.indexOf(':');
            if (colon > 0 && literal.indexOf(' ') < 0) {
                identifiers.add(literal);
                // Never join the namespace to the path when matching unqualified terms.
                names.add(literal.substring(0, colon));
                literal = literal.substring(colon + 1);
            }
            // Query terms contain no separators. Index each name compactly once, so e.g.
            // both "ME矿石" and "ME 矿石" match "ME 矿石处理中心", including pinyin.
            String compact = WHITESPACE.matcher(normalize(literal)).replaceAll("");
            names.add(compact);
            // The pack uses both spellings for furnace names. Keep the original label searchable.
            if (compact.contains("煅炉")) names.add(compact.replace("煅炉", "锻炉"));
            if (compact.contains("锻炉")) names.add(compact.replace("锻炉", "煅炉"));
        }
        return new Aliases(List.copyOf(identifiers), names.stream().map(PhoneticSearchMatcher::prepare).toList());
    }

    /** One query compilation per input update, shared by every indexed destination. */
    public static Query compile(String query) {
        String literal = canonical(query).strip();
        if (literal.contains(":")) return new Query(literal, List.of());
        var terms = WHITESPACE.splitAsStream(normalize(literal)).filter(term -> !term.isEmpty())
                .map(PhoneticSearchMatcher::compile).toList();
        return new Query(null, terms);
    }

    /** Convenience for small one-off callers; screen indexes use compile/prepare directly. */
    public static boolean matches(String query, Collection<String> aliases) {
        return compile(query).matches(prepare(aliases));
    }

    public static final class Aliases {
        private final List<String> identifiers;
        private final List<PhoneticSearchMatcher.SearchText> names;
        private Aliases(List<String> identifiers, List<PhoneticSearchMatcher.SearchText> names) {
            this.identifiers = identifiers; this.names = names;
        }
    }

    public static final class Query {
        private final String identifier;
        private final List<PhoneticSearchMatcher> terms;
        private Query(String identifier, List<PhoneticSearchMatcher> terms) {
            this.identifier = identifier; this.terms = terms;
        }
        public boolean matches(Aliases aliases) {
            if (identifier != null) {
                for (String alias : aliases.identifiers) if (alias.contains(identifier)) return true;
                return false;
            }
            for (var term : terms) {
                boolean matched = false;
                for (var name : aliases.names) if (term.matches(name)) { matched = true; break; }
                if (!matched) return false;
            }
            return true;
        }
    }
    private static String canonical(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
    private static String normalize(String value) {
        return value.replace('_', ' ').replace(':', ' ').replace('-', ' ').strip();
    }
    public static int cycle(int index, int delta, int count) {
        return count == 0 ? -1 : Math.floorMod(index + delta, count);
    }
}
