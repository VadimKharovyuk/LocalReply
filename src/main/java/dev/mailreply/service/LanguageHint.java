package dev.mailreply.service;

/**
 * Picks the reply language from the text itself instead of leaving it to the model,
 * which tends to follow English instructions and English disclaimers in the thread.
 */
final class LanguageHint {

    private LanguageHint() {
    }

    /**
     * @return a language name for the prompt, or {@code null} when it is unclear
     */
    static String detect(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        int cyrillic = 0;
        int latin = 0;
        boolean ukrainian = false;
        boolean russian = false;
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if (c >= 'a' && c <= 'z') {
                latin++;
            } else if (c >= 'а' && c <= 'я' || c == 'ё' || c == 'і'
                    || c == 'ї' || c == 'є' || c == 'ґ') {
                cyrillic++;
                if (c == 'і' || c == 'ї' || c == 'є' || c == 'ґ') {
                    ukrainian = true;
                } else if (c == 'ы' || c == 'э' || c == 'ъ' || c == 'ё') {
                    russian = true;
                }
            }
        }
        if (cyrillic + latin < 10) {
            return null;
        }
        if (cyrillic * 2 >= latin) {
            if (ukrainian && !russian) {
                return "Ukrainian";
            }
            if (russian && !ukrainian) {
                return "Russian";
            }
            return "the same language as the latest message (Ukrainian or Russian)";
        }
        return "English";
    }
}
