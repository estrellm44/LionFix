package triage;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * First-increment classifier built on keyword rules (spec limitation L-1).
 * Every suggestion comes with a plain-language explanation of which words
 * triggered it, so administrators can judge it quickly.
 */
public final class RuleBasedClassifier implements IClassifier {

    /** Below this confidence the report is flagged "Needs review". */
    public static final double MIN_CONFIDENCE = 0.4;

    /** Spec L-2: candidates need at least 80% text similarity. */
    public static final double DEFAULT_DUPLICATE_THRESHOLD = 0.80;

    /** The spec says "a time window" without a length; one week is our default. */
    public static final Duration DEFAULT_TIME_WINDOW = Duration.ofDays(7);

    private record Rule(String label, String normalized) {
        static Rule of(String phrase) {
            return new Rule(phrase, String.join(" ", TextSimilarity.tokens(phrase)));
        }

        boolean appearsIn(String paddedText) {
            return paddedText.contains(" " + normalized + " ");
        }
    }

    private static List<Rule> rules(String... phrases) {
        List<Rule> list = new ArrayList<>();
        for (String phrase : phrases) {
            list.add(Rule.of(phrase));
        }
        return list;
    }

    // Category keywords. "Other" has no rules: if nothing matches, the
    // report is flagged for review instead of guessed.
    private static final Map<String, List<Rule>> CATEGORY_RULES = new LinkedHashMap<>();

    static {
        CATEGORY_RULES.put("Maintenance", rules(
                "broken", "light", "bulb", "leak", "leaking", "toilet", "sink",
                "faucet", "clogged", "heater", "heating", "air conditioning",
                "hvac", "door", "window", "ceiling", "floor", "elevator",
                "lock", "pipe", "flood", "mold", "paint", "trash"));
        CATEGORY_RULES.put("Technology", rules(
                "wifi", "internet", "network", "router", "computer", "laptop",
                "projector", "printer", "monitor", "screen", "software",
                "login", "password", "server", "microphone", "speaker"));
        CATEGORY_RULES.put("Safety", rules(
                "unsafe", "danger", "dangerous", "hazard", "fire", "smoke",
                "alarm", "injury", "injured", "slippery", "ice", "icy", "dark",
                "suspicious", "harassment", "assault", "threat", "exposed wire",
                "broken glass", "emergency", "blocked exit", "gas"));
    }

    private static final Map<String, String> DEPARTMENTS = Map.of(
            "Maintenance", "Facilities",
            "Technology", "Technology",
            "Safety", "Campus Safety");

    private static final List<Rule> HIGH_PRIORITY = rules(
            "fire", "smoke", "gas", "flood", "flooding", "spark", "sparking",
            "exposed wire", "injury", "injured", "emergency", "unsafe",
            "danger", "dangerous", "assault", "threat", "harassment", "dark",
            "broken glass", "blocked exit", "no power", "power outage",
            "electric shock");

    private static final List<Rule> MEDIUM_PRIORITY = rules(
            "broken", "leak", "leaking", "not working", "clogged", "outage",
            "no heat", "no internet", "no wifi", "cracked", "mold",
            "out of order", "slippery", "ice", "icy", "suspicious", "hazard",
            "alarm");

    private final Duration timeWindow;
    private final double duplicateThreshold;

    public RuleBasedClassifier() {
        this(DEFAULT_TIME_WINDOW, DEFAULT_DUPLICATE_THRESHOLD);
    }

    public RuleBasedClassifier(Duration timeWindow, double duplicateThreshold) {
        this.timeWindow = timeWindow;
        this.duplicateThreshold = duplicateThreshold;
    }

    @Override
    public Recommendation classify(Issue issue) {
        if (issue == null) {
            throw new IllegalArgumentException("issue must not be null");
        }

        String text = padded(issue.description() + " " + issue.additionalComments());

        // Score each category by how many of its keywords appear.
        Map<String, List<String>> found = new LinkedHashMap<>();
        String best = null;
        int bestScore = 0;
        int secondScore = 0;
        int total = 0;

        for (Map.Entry<String, List<Rule>> entry : CATEGORY_RULES.entrySet()) {
            List<String> matches = matched(entry.getValue(), text);
            found.put(entry.getKey(), matches);
            int score = matches.size();
            total += score;

            if (score > bestScore) {
                secondScore = bestScore;
                bestScore = score;
                best = entry.getKey();
            } else if (score > secondScore) {
                secondScore = score;
            }
        }

        if (total == 0) {
            return Recommendation.flagForReview("No category keywords matched.");
        }
        if (bestScore == secondScore) {
            return Recommendation.flagForReview(
                    "Two categories matched equally, so the category is unclear.");
        }

        // Confidence rises with the share of evidence for the winning category
        // and with the number of matching words (one word alone is weak).
        double share = (double) bestScore / total;
        double strength = (double) bestScore / (bestScore + 1);
        double confidence = Math.round(share * strength * 100.0) / 100.0;

        if (confidence < MIN_CONFIDENCE) {
            return Recommendation.flagForReview(
                    "Low confidence (" + confidence + ") for " + best + ".");
        }

        List<String> high = matched(HIGH_PRIORITY, text);
        List<String> medium = matched(MEDIUM_PRIORITY, text);
        String priority = !high.isEmpty() ? "High" : !medium.isEmpty() ? "Medium" : "Low";
        List<String> priorityWords = !high.isEmpty() ? high : medium;

        // Safety reports are never suggested as Low priority.
        if (best.equals("Safety") && priority.equals("Low")) {
            priority = "Medium";
        }

        String department = DEPARTMENTS.get(best);

        String explanation = "Category " + best + " (matched: "
                + String.join(", ", found.get(best)) + "). Priority " + priority
                + (priorityWords.isEmpty()
                        ? " (no urgent wording found)."
                        : " (matched: " + String.join(", ", priorityWords) + ").")
                + " Department " + department + ".";

        return new Recommendation(best, priority, department, confidence, explanation, false);
    }

    @Override
    public List<DuplicateCandidate> findDuplicateCandidates(
            Issue issue, List<Issue> existingIssues) {

        if (issue == null) {
            throw new IllegalArgumentException("issue must not be null");
        }

        List<DuplicateCandidate> candidates = new ArrayList<>();
        if (existingIssues == null) {
            return candidates;
        }

        for (Issue other : existingIssues) {
            if (other == null || other.id() == issue.id() || !other.isOpen()) {
                continue;
            }
            if (!sameText(issue.building(), other.building())
                    || !sameText(issue.category(), other.category())) {
                continue;
            }
            Duration apart = Duration.between(issue.createdAt(), other.createdAt()).abs();
            if (apart.compareTo(timeWindow) > 0) {
                continue;
            }

            double similarity = TextSimilarity.dice(issue.description(), other.description());
            if (similarity >= duplicateThreshold) {
                candidates.add(DuplicateCandidate.between(issue.id(), other.id(), similarity));
            }
        }

        // Most similar first, so the admin sees the strongest match at the top.
        candidates.sort(Comparator
                .comparingDouble(DuplicateCandidate::similarity).reversed()
                .thenComparingLong(DuplicateCandidate::candidateReportId));
        return candidates;
    }

    private static boolean sameText(String a, String b) {
        return a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
    }

    // Surround the text with spaces so whole words and phrases match exactly.
    private static String padded(String text) {
        return " " + String.join(" ", TextSimilarity.tokens(text)) + " ";
    }

    private static List<String> matched(List<Rule> rules, String paddedText) {
        List<String> labels = new ArrayList<>();
        for (Rule rule : rules) {
            if (rule.appearsIn(paddedText)) {
                labels.add(rule.label());
            }
        }
        return labels;
    }
}
