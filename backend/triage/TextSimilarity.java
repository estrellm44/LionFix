package triage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Text helpers shared by the keyword rules and duplicate detection. */
final class TextSimilarity {

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "in", "at", "on", "of", "to", "is", "are", "was",
            "and", "near", "by", "with", "for", "from", "it", "that");

    private TextSimilarity() {
    }

    /** Lowercase words with punctuation removed and simple plurals trimmed. */
    static List<String> tokens(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (!word.isEmpty()) {
                result.add(stem(word));
            }
        }
        return result;
    }

    // "lights" and "light" should count as the same word.
    private static String stem(String word) {
        if (word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }

    /**
     * Sorensen-Dice similarity of the two texts' meaningful words:
     * 2 x shared words / (words in A + words in B), from 0 to 1.
     */
    static double dice(String a, String b) {
        Set<String> first = contentWords(a);
        Set<String> second = contentWords(b);
        if (first.isEmpty() || second.isEmpty()) {
            return 0.0;
        }
        int shared = 0;
        for (String word : first) {
            if (second.contains(word)) {
                shared++;
            }
        }
        return 2.0 * shared / (first.size() + second.size());
    }

    private static Set<String> contentWords(String text) {
        Set<String> words = new HashSet<>(tokens(text));
        words.removeAll(STOP_WORDS);
        return words;
    }
}
