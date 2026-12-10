package edu.psu.lionfix.service;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.psu.lionfix.repository.AnalyticsRepository;

import sla.ResponseSla;

// Apply the prototype's agreed analytics and response SLA definitions.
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

        overview.put(
                "resolutionRate",
                primaryReports == 0
                        ? null
                        : resolvedReports * 100.0 / primaryReports
        );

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

        addSlaOverview(overview, Instant.now());

        return overview;
    }

    private void addSlaOverview(
            Map<String, Object> overview,
            Instant now) {

        long met = 0;
        long missed = 0;
        long awaitingResponse = 0;
        long overdue = 0;
        long unavailableHistory = 0;

        for (AnalyticsRepository.SlaReport report :
                repository.findSlaReports()) {

            if (report.submittedAt() == null) {
                unavailableHistory++;
                continue;
            }

            Instant deadline = ResponseSla.deadline(
                    report.submittedAt(),
                    report.priority()
            );

            Instant firstResponse = report.firstResponseAt();

            if (firstResponse != null) {
                if (firstResponse.isBefore(report.submittedAt())) {
                    unavailableHistory++;
                } else if (!firstResponse.isAfter(deadline)) {
                    met++;
                } else {
                    missed++;
                }

                continue;
            }

            // Older reports already worked on may lack the original start.
            boolean waitingForFirstResponse =
                    "Submitted".equals(report.status())
                            || "Pending".equals(report.status())
                            || "Assigned".equals(report.status());

            if (!waitingForFirstResponse) {
                unavailableHistory++;
                continue;
            }

            if (now.isAfter(deadline)) {
                missed++;
                overdue++;
            } else {
                awaitingResponse++;
            }
        }

        long assessed = met + missed;

        overview.put(
                "slaCompliance",
                assessed == 0 ? null : met * 100.0 / assessed
        );

        overview.put("slaStatus", "Configured");
        overview.put("slaMet", met);
        overview.put("slaMissed", missed);
        overview.put("slaSampleSize", assessed);
        overview.put("slaAwaitingResponse", awaitingResponse);
        overview.put("slaOverdue", overdue);
        overview.put("slaUnavailableHistory", unavailableHistory);
    }
}