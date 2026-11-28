package academy.incidentradar.bonus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import academy.incidentradar.model.LogRecord;
import academy.incidentradar.model.OutputFormat;
import academy.incidentradar.report.ReportGenerator;
import academy.incidentradar.statistics.Statistics;
import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Bonus. Дополнительная статистика")
class BonusStatisticsTest {

    private LogRecord record(String protocol, int status, String timestamp) {
        return new LogRecord(
                "127.0.0.1", "-", OffsetDateTime.parse(timestamp), "GET", "/test", protocol, status, 100, "-", "Test");
    }

    @Test
    @DisplayName("Количество запросов по дням недели подсчитывается")
    void requestsAreCountedByWeekday() {
        List<LogRecord> records = List.of(
                record("HTTP/1.1", 200, "2025-03-03T10:00:00Z"),
                record("HTTP/1.1", 200, "2025-03-03T11:00:00Z"),
                record("HTTP/2.0", 200, "2025-03-04T10:00:00Z"));

        var statistics = Statistics.calculate(records.stream());

        assertEquals(2L, statistics.requestsByDayOfWeek().get(DayOfWeek.MONDAY));
        assertEquals(1L, statistics.requestsByDayOfWeek().get(DayOfWeek.TUESDAY));
        assertEquals(0L, statistics.requestsByDayOfWeek().get(DayOfWeek.WEDNESDAY));
    }

    @Test
    @DisplayName("Уникальные протоколы не дублируются")
    void protocolsAreUnique() {
        List<LogRecord> records = List.of(
                record("HTTP/1.1", 200, "2025-03-03T10:00:00Z"),
                record("HTTP/1.1", 200, "2025-03-03T11:00:00Z"),
                record("HTTP/2.0", 200, "2025-03-04T10:00:00Z"));

        var statistics = Statistics.calculate(records.stream());

        assertEquals(2, statistics.uniqueProtocols().size());
        assertTrue(statistics.uniqueProtocols().contains("HTTP/1.1"));
        assertTrue(statistics.uniqueProtocols().contains("HTTP/2.0"));
    }

    @Test
    @DisplayName("Markdown показывает название HTTP-кода")
    void markdownShowsHttpStatusName() {
        List<LogRecord> records = List.of(record("HTTP/1.1", 200, "2025-03-03T10:00:00Z"));

        var statistics = Statistics.calculate(records.stream());

        String report = new ReportGenerator().generate(statistics, List.of("test.log"), OutputFormat.MARKDOWN);

        assertTrue(report.contains("200 OK"));
    }

    @Test
    @DisplayName("AsciiDoc показывает статистику и протоколы")
    void adocShowsBonusStatistics() {
        List<LogRecord> records = List.of(record("HTTP/1.1", 200, "2025-03-03T10:00:00Z"));

        var statistics = Statistics.calculate(records.stream());

        String report = new ReportGenerator().generate(statistics, List.of("test.log"), OutputFormat.ADOC);

        assertTrue(report.contains("== Requests by day of week"));
        assertTrue(report.contains("== Unique protocols"));
        assertTrue(report.contains("HTTP/1.1"));
    }
}
