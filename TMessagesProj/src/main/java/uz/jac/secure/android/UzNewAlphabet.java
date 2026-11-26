package uz.jac.secure.android;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;

import java.util.ArrayList;
import java.util.Map;

/**
 * "Yangi alifbo": Uzbek in the new Latin letters - ş, ç, ö, ğ instead of sh,
 * ch, oʻ, gʻ - offered in the language list next to Oʻzbek.
 *
 * It is not a language pack of its own. Telegram's Uzbek pack (remote "uz")
 * stays the source and keeps updating as usual; with this switch on, every
 * string is rewritten as LocaleController reads the pack
 * ({@link #convertAll}), and our own strings as {@link JacStrings} returns
 * them. Choosing the entry applies uz with the switch on; choosing any other
 * row in the list turns it off.
 *
 * The rewrite is per word and leaves alone what is not Uzbek: links, e-mail
 * addresses and handles, and words that look English or are brand names
 * (w, th, ee, ou, a c without h, CamelCase...), so "Touch ID" or "WhatsApp"
 * survive. English fallbacks for strings the pack lacks never reach it.
 */
public final class UzNewAlphabet {

    /** The list entry's key; never applied as such (see LocaleController.applyLanguage). */
    public static final String SHORT_NAME = "uz_yangi";
    private static final String BASE = "uz";
    private static final String PREF_FILE = "humogram";
    private static final String PREF_ON = "uz_new_alphabet";

    private static volatile Boolean on;
    private static LocaleController.LocaleInfo entry;

    private UzNewAlphabet() {
    }

    // ---- the switch ----

    public static boolean isOn() {
        Boolean value = on;
        if (value == null) {
            try {
                value = prefs().getBoolean(PREF_ON, false);
            } catch (Throwable t) {
                value = false;
            }
            on = value;
        }
        return value;
    }

    public static void setOn(boolean value) {
        on = value;
        try {
            prefs().edit().putBoolean(PREF_ON, value).apply();
        } catch (Throwable ignored) {
        }
    }

    /** On, and the interface is actually in Uzbek. */
    public static boolean isActive() {
        if (!isOn()) {
            return false;
        }
        final LocaleController.LocaleInfo current = LocaleController.getInstance().getCurrentLocaleInfo();
        return current != null && BASE.equals(current.shortName);
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    // ---- the language list ----

    public static boolean isEntry(LocaleController.LocaleInfo info) {
        return info != null && SHORT_NAME.equals(info.shortName);
    }

    public static LocaleController.LocaleInfo entry() {
        if (entry == null) {
            final LocaleController.LocaleInfo info = new LocaleController.LocaleInfo();
            info.name = "Yangi alifbo";
            info.nameEnglish = "Lotin yozuvi: ş, ç, ö, ğ";
            info.shortName = SHORT_NAME;
            info.pluralLangCode = BASE;
            info.pathToFile = null;
            entry = info;
        }
        return entry;
    }

    /** Whether this row of the language list is the one in use. */
    public static boolean isChecked(LocaleController.LocaleInfo info) {
        final LocaleController.LocaleInfo current = LocaleController.getInstance().getCurrentLocaleInfo();
        if (isEntry(info)) {
            return isActive();
        }
        return info == current && !(isActive() && info != null && BASE.equals(info.shortName));
    }

    /** Puts the entry right after Oʻzbek - or first, when it is the one in use. */
    public static void placeIn(ArrayList<LocaleController.LocaleInfo> list) {
        final LocaleController.LocaleInfo e = entry();
        list.remove(e);
        int uz = -1;
        for (int i = 0; i < list.size(); i++) {
            if (BASE.equals(list.get(i).shortName)) {
                uz = i;
                break;
            }
        }
        if (uz < 0) {
            return; // no Uzbek pack to rewrite
        }
        e.serverIndex = list.get(uz).serverIndex;
        if (isActive()) {
            list.add(0, e);
        } else {
            list.add(uz + 1, e);
        }
    }

    // ---- the rewrite ----

    /** In place, when the switch is on and {@code info} is the Uzbek pack. */
    public static void convertAll(Map<String, String> values, LocaleController.LocaleInfo info) {
        if (values == null || info == null || !BASE.equals(info.shortName) || !isOn()) {
            return;
        }
        for (Map.Entry<String, String> e : values.entrySet()) {
            e.setValue(convert(e.getValue()));
        }
    }

    /** For our own strings: rewritten only while the switch is in use. */
    public static String maybe(String s) {
        return isActive() ? convert(s) : s;
    }

    public static String convert(String s) {
        if (s == null || s.isEmpty() || !mayNeed(s)) {
            return s;
        }
        final StringBuilder out = new StringBuilder(s.length());
        final int n = s.length();
        int i = 0;
        while (i < n) {
            if (Character.isWhitespace(s.charAt(i))) {
                out.append(s.charAt(i++));
                continue;
            }
            int end = i;
            while (end < n && !Character.isWhitespace(s.charAt(end))) {
                end++;
            }
            final String token = s.substring(i, end);
            if (isLinkLike(token)) {
                out.append(token);
            } else {
                convertToken(token, out);
            }
            i = end;
        }
        return out.toString();
    }

    private static boolean mayNeed(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            final char c = s.charAt(i);
            if (c == 'h' || c == 'H' || isApostrophe(c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLinkLike(String token) {
        if (token.contains("://") || token.contains("www.") || token.indexOf('@') >= 0 || token.indexOf('/') >= 0 || token.indexOf('#') >= 0) {
            return true;
        }
        // a dot between letters: a domain or a file name
        for (int i = 1; i + 1 < token.length(); i++) {
            if (token.charAt(i) == '.' && Character.isLetter(token.charAt(i - 1)) && Character.isLetter(token.charAt(i + 1))) {
                return true;
            }
        }
        return false;
    }

    /** Words inside a token are runs of Latin letters and apostrophes. */
    private static void convertToken(String token, StringBuilder out) {
        final int n = token.length();
        int i = 0;
        while (i < n) {
            final char c = token.charAt(i);
            if (!isLatin(c)) {
                out.append(c);
                i++;
                continue;
            }
            int end = i;
            while (end < n && (isLatin(token.charAt(end)) || isApostrophe(token.charAt(end)))) {
                end++;
            }
            final String word = token.substring(i, end);
            out.append(looksForeign(word) ? word : convertWord(word));
            i = end;
        }
    }

    private static String convertWord(String w) {
        final StringBuilder b = new StringBuilder(w.length());
        final int n = w.length();
        for (int i = 0; i < n; i++) {
            final char c = w.charAt(i);
            final char next = i + 1 < n ? w.charAt(i + 1) : 0;
            final char after = i + 2 < n ? w.charAt(i + 2) : 0;
            if ((c == 's' || c == 'S') && (next == 'h' || next == 'H')) {
                b.append(c == 'S' ? 'Ş' : 'ş');
                i++;
            } else if ((c == 'c' || c == 'C') && (next == 'h' || next == 'H')) {
                b.append(c == 'C' ? 'Ç' : 'ç');
                i++;
            } else if ((c == 'o' || c == 'O') && isApostrophe(next) && isLatin(after)) {
                b.append(c == 'O' ? 'Ö' : 'ö');
                i++;
            } else if ((c == 'g' || c == 'G') && isApostrophe(next) && (after == 0 || isLatin(after))) {
                b.append(c == 'G' ? 'Ğ' : 'ğ');
                i++;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** English words and brand names: left as they are. */
    private static boolean looksForeign(String w) {
        boolean lower = false;
        for (int i = 0; i < w.length(); i++) {
            final char c = w.charAt(i);
            if (Character.isLowerCase(c)) {
                lower = true;
            } else if (lower && Character.isUpperCase(c)) {
                return true; // CamelCase: WhatsApp, YouTube, iPhone
            }
        }
        final String l = w.toLowerCase();
        if (l.indexOf('w') >= 0 || l.contains("th") || l.contains("ee") || l.contains("oo")
                || l.contains("ou") || l.contains("ea") || l.contains("ck") || l.contains("ph")) {
            return true;
        }
        for (int i = 0; i < l.length(); i++) {
            if (l.charAt(i) == 'c' && (i + 1 >= l.length() || l.charAt(i + 1) != 'h')) {
                return true; // Uzbek has c only in ch
            }
        }
        return l.length() > 3 && l.endsWith("e");
    }

    private static boolean isLatin(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isApostrophe(char c) {
        return c == '\'' || c == 'ʻ' || c == 'ʼ' || c == '‘' || c == '’' || c == '`';
    }
}
