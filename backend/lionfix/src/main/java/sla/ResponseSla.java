package sla;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

// Calculate response deadlines using the prototype's working hours.
public final class ResponseSla {

    private static final ZoneId ZONE =
            ZoneId.of("America/New_York");

    private static final LocalTime OPEN = LocalTime.of(8, 0);
    private static final LocalTime CLOSE = LocalTime.of(17, 0);

    private ResponseSla() {
    }

    public static Instant deadline(
            Instant submittedAt,
            String priority) {

        long hours = switch (priority) {
            case "High" -> 4;
            case "Medium" -> 9;
            case "Low" -> 27;
            default -> throw new IllegalArgumentException(
                    "Unknown priority"
            );
        };

        long remainingSeconds = hours * 3600;
        ZonedDateTime cursor = submittedAt.atZone(ZONE);

        while (remainingSeconds > 0) {
            cursor = nextWorkingTime(cursor);

            ZonedDateTime closingTime = cursor.toLocalDate()
                    .atTime(CLOSE)
                    .atZone(ZONE);

            long availableSeconds =
                    Duration.between(cursor, closingTime).getSeconds();

            if (remainingSeconds <= availableSeconds) {
                return cursor.plusSeconds(remainingSeconds).toInstant();
            }

            remainingSeconds -= availableSeconds;

            cursor = cursor.toLocalDate()
                    .plusDays(1)
                    .atTime(OPEN)
                    .atZone(ZONE);
        }

        return cursor.toInstant();
    }

    // Move overnight and weekend times to the next working period.
    private static ZonedDateTime nextWorkingTime(
            ZonedDateTime cursor) {

        while (true) {
            DayOfWeek day = cursor.getDayOfWeek();

            boolean weekend = day == DayOfWeek.SATURDAY
                    || day == DayOfWeek.SUNDAY;

            if (weekend || !cursor.toLocalTime().isBefore(CLOSE)) {
                cursor = cursor.toLocalDate()
                        .plusDays(1)
                        .atTime(OPEN)
                        .atZone(ZONE);
            } else if (cursor.toLocalTime().isBefore(OPEN)) {
                return cursor.toLocalDate()
                        .atTime(OPEN)
                        .atZone(ZONE);
            } else {
                return cursor;
            }
        }
    }
}