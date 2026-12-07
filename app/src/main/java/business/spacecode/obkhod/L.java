package business.spacecode.obkhod;

import java.util.Locale;

/** Tiny i18n helper: English by default, Russian on Russian-language phones. */
final class L {
    static final boolean RU;

    static {
        String lang = Locale.getDefault().getLanguage();
        RU = lang.equals("ru") || lang.equals("uk") || lang.equals("be") || lang.equals("kk");
    }

    private L() {
    }

    static String t(String en, String ru) {
        return RU ? ru : en;
    }
}
