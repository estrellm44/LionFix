package edu.psu.lionfix.service;

import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.repository.AnalyticsRepository;

// Apply the prototype's agreed analytics definitions.
@Service
public class AnalyticsService {

    private static final ZoneId CAMPUS_ZONE =
            ZoneId.of("America/New_York");

    private static final DateTimeFormatter DATABASE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AnalyticsRepository repository;
    private final CurrentUserService currentUser;

    public AnalyticsService(
            AnalyticsRepository repository,
            CurrentUserService currentUser) {

        this.repository = repository;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getOverview() {
        currentUser.requireRole("Administrator");

        YearMonth month = YearMonth.now(CAMPUS_ZONE);

        String monthStart = month.atDay(1)
                .atStartOfDay(CAMPUS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .format(DATABASE_TIME);

        String nextMonthStart = month.plusMonths(1)
                .atDay(1)
                .atStartOfDay(CAMPUS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .format(DATABASE_TIME);

        Map<String, Object> values =
                repository.findOverview(monthStart, nextMonthStart);

        long primaryReports =
                ((Number) values.get("primaryReports")).longValue();

        long resolvedReports =
                ((Number) values.get("resolvedReports")).longValue();

        Number averageHours =
                (Number) values.get("averageResponseHours");

        Map<String, Object> overview = new LinkedHashMap<>();

        overview.put("month", month.toString());
        overview.put("totalReports", values.get("totalReports"));
        overview.put("reportsThisMonth", values.get("reportsThisMonth"));

        // Linked duplicates are excluded from the resolution rate.
        overview.put(
                "resolutionRate",
                primaryReports == 0
                        ? null
                        : resolvedReports * 100.0 / primaryReports
        );

        // Response time runs from submission to the first In Progress entry.
        overview.put(
                "averageResponseHours",
                averageHours == null
                        ? null
                        : averageHours.doubleValue()
        );

        overview.put(
                "responseSampleSize",
                values.get("responseSampleSize")
        );

        // SLA targets have not been defined for the prototype.
        overview.put("slaCompliance", null);
        overview.put("slaStatus", "Not configured");

        return overview;
    }
}