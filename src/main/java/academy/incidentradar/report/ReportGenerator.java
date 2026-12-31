package academy.incidentradar.report;

import academy.incidentradar.model.OutputFormat;
import academy.incidentradar.statistics.ResourceCount;
import academy.incidentradar.statistics.Statistics;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DayOfWeek;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class ReportGenerator {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final int HTTP_CONTINUE = 100;
    private static final int HTTP_SWITCHING_PROTOCOLS = 101;
    private static final int HTTP_OK = 200;
    private static final int HTTP_CREATED = 201;
    private static final int HTTP_ACCEPTED = 202;
    private static final int HTTP_NO_CONTENT = 204;
    private static final int HTTP_MOVED_PERMANENTLY = 301;
    private static final int HTTP_FOUND = 302;
    private static final int HTTP_NOT_MODIFIED = 304;
    private static final int HTTP_BAD_REQUEST = 400;
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final int HTTP_FORBIDDEN = 403;
    private static final int HTTP_NOT_FOUND = 404;
    private static final int HTTP_METHOD_NOT_ALLOWED = 405;
    private static final int HTTP_REQUEST_TIMEOUT = 408;
    private static final int HTTP_CONFLICT = 409;
    private static final int HTTP_GONE = 410;
    private static final int HTTP_CONTENT_TOO_LARGE = 413;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_INTERNAL_SERVER_ERROR = 500;
    private static final int HTTP_NOT_IMPLEMENTED = 501;
    private static final int HTTP_BAD_GATEWAY = 502;
    private static final int HTTP_SERVICE_UNAVAILABLE = 503;
    private static final int HTTP_GATEWAY_TIMEOUT = 504;

    private static final Map<Integer, String> HTTP_STATUS_NAMES = Map.ofEntries(
            Map.entry(HTTP_CONTINUE, "Continue"),
            Map.entry(HTTP_SWITCHING_PROTOCOLS, "Switching Protocols"),
            Map.entry(HTTP_OK, "OK"),
            Map.entry(HTTP_CREATED, "Created"),
            Map.entry(HTTP_ACCEPTED, "Accepted"),
            Map.entry(HTTP_NO_CONTENT, "No Content"),
            Map.entry(HTTP_MOVED_PERMANENTLY, "Moved Permanently"),
            Map.entry(HTTP_FOUND, "Found"),
            Map.entry(HTTP_NOT_MODIFIED, "Not Modified"),
            Map.entry(HTTP_BAD_REQUEST, "Bad Request"),
            Map.entry(HTTP_UNAUTHORIZED, "Unauthorized"),
            Map.entry(HTTP_FORBIDDEN, "Forbidden"),
            Map.entry(HTTP_NOT_FOUND, "Not Found"),
            Map.entry(HTTP_METHOD_NOT_ALLOWED, "Method Not Allowed"),
            Map.entry(HTTP_REQUEST_TIMEOUT, "Request Timeout"),
            Map.entry(HTTP_CONFLICT, "Conflict"),
            Map.entry(HTTP_GONE, "Gone"),
            Map.entry(HTTP_CONTENT_TOO_LARGE, "Content Too Large"),
            Map.entry(HTTP_TOO_MANY_REQUESTS, "Too Many Requests"),
            Map.entry(HTTP_INTERNAL_SERVER_ERROR, "Internal Server Error"),
            Map.entry(HTTP_NOT_IMPLEMENTED, "Not Implemented"),
            Map.entry(HTTP_BAD_GATEWAY, "Bad Gateway"),
            Map.entry(HTTP_SERVICE_UNAVAILABLE, "Service Unavailable"),
            Map.entry(HTTP_GATEWAY_TIMEOUT, "Gateway Timeout"));

    public String generate(Statistics statistics, List<String> files, OutputFormat format) {
        return generate(statistics, files, format, null);
    }

    public String generate(
            Statistics statistics, List<String> files, OutputFormat format, @Nullable Statistics comparisonStatistics) {
        return switch (format) {
            case JSON -> generateJson(statistics, files, comparisonStatistics);
            case MARKDOWN -> generateMarkdown(statistics, files, comparisonStatistics);
            case ADOC -> generateAdoc(statistics, files, comparisonStatistics);
        };
    }

    private String generateJson(Statistics statistics, List<String> files, @Nullable Statistics comparisonStatistics) {
        Map<String, Object> report = new LinkedHashMap<>();

        report.put("files", files);
        report.put("totalRequestsCount", statistics.totalRequestsCount());
        report.put("responseSizeInBytes", statistics.responseSizeInBytes());
        report.put("resources", statistics.resources());
        report.put("responseCodes", statistics.responseCodes());
        report.put("requestsByDayOfWeek", statistics.requestsByDayOfWeek());
        report.put(
                "uniqueProtocols",
                statistics.uniqueProtocols().stream().sorted().toList());

        if (comparisonStatistics != null) {
            Map<String, Object> comparison = new LinkedHashMap<>();
            comparison.put("totalRequestsCount", comparisonStatistics.totalRequestsCount());
            comparison.put("responseSizeInBytes", comparisonStatistics.responseSizeInBytes());
            comparison.put("responseCodes", comparisonStatistics.responseCodes());

            report.put("comparison", comparison);
        }

        try {
            return OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report) + System.lineSeparator();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize JSON report", e);
        }
    }

    private String generateMarkdown(
            Statistics statistics, List<String> files, @Nullable Statistics comparisonStatistics) {
        StringBuilder report = new StringBuilder();

        report.append("# Incident Radar report\n\n");
        report.append("## Files\n\n");

        for (String file : files) {
            report.append("- `").append(markdownCell(file)).append("`\n");
        }

        appendMarkdownSummary(report, statistics);
        appendMarkdownResponseCodes(report, statistics);
        appendMarkdownResources(report, statistics);
        appendMarkdownWeekdays(report, statistics);
        appendMarkdownProtocols(report, statistics);

        if (comparisonStatistics != null) {
            appendMarkdownComparison(report, statistics, comparisonStatistics);
        }

        return report.toString();
    }

    private void appendMarkdownSummary(StringBuilder report, Statistics statistics) {
        report.append("\n## Summary\n\n");
        report.append("| Metric | Value |\n");
        report.append("|---|---:|\n");
        report.append("| Total requests | ")
                .append(statistics.totalRequestsCount())
                .append(" |\n");

        var sizes = statistics.responseSizeInBytes();

        report.append("| Average response size (bytes) | ")
                .append(sizes.average())
                .append(" |\n");
        report.append("| Maximum response size (bytes) | ").append(sizes.max()).append(" |\n");
        report.append("| p95 response size (bytes) | ").append(sizes.p95()).append(" |\n");
    }

    private void appendMarkdownResponseCodes(StringBuilder report, Statistics statistics) {
        report.append("\n## Response codes\n\n");
        report.append("| Status code | Requests |\n");
        report.append("|---:|---:|\n");

        statistics
                .responseCodes()
                .forEach((code, count) -> report.append("| ")
                        .append(code)
                        .append(' ')
                        .append(httpStatusName(code))
                        .append(" | ")
                        .append(count)
                        .append(" |\n"));
    }

    private void appendMarkdownResources(StringBuilder report, Statistics statistics) {
        report.append("\n## Top resources\n\n");
        report.append("| Resource | Requests |\n");
        report.append("|---|---:|\n");

        for (ResourceCount resource : statistics.resources()) {
            report.append("| ")
                    .append(markdownCell(resource.resource()))
                    .append(" | ")
                    .append(resource.count())
                    .append(" |\n");
        }
    }

    private void appendMarkdownWeekdays(StringBuilder report, Statistics statistics) {
        report.append("\n## Requests by day of week\n\n");
        report.append("| Day | Requests |\n");
        report.append("|---|---:|\n");

        for (DayOfWeek day : DayOfWeek.values()) {
            report.append("| ")
                    .append(day)
                    .append(" | ")
                    .append(statistics.requestsByDayOfWeek().getOrDefault(day, 0L))
                    .append(" |\n");
        }
    }

    private void appendMarkdownProtocols(StringBuilder report, Statistics statistics) {
        report.append("\n## Unique protocols\n\n");

        if (statistics.uniqueProtocols().isEmpty()) {
            report.append("No protocols found.\n");
            return;
        }

        statistics.uniqueProtocols().stream().sorted().forEach(protocol -> {
            report.append("- `").append(markdownCell(protocol)).append("`\n");
        });
    }

    private void appendMarkdownComparison(StringBuilder report, Statistics current, Statistics comparison) {
        report.append("\n## Period comparison\n\n");
        report.append("| Metric | Main period | Comparison period | Difference |\n");
        report.append("|---|---:|---:|---:|\n");

        appendComparisonRow(report, "Requests", current.totalRequestsCount(), comparison.totalRequestsCount());

        appendComparisonRow(
                report,
                "Average response size",
                current.responseSizeInBytes().average(),
                comparison.responseSizeInBytes().average());

        appendComparisonRow(
                report,
                "Maximum response size",
                current.responseSizeInBytes().max(),
                comparison.responseSizeInBytes().max());

        appendComparisonRow(
                report,
                "p95 response size",
                current.responseSizeInBytes().p95(),
                comparison.responseSizeInBytes().p95());
    }

    private void appendComparisonRow(StringBuilder report, String label, Number current, Number comparison) {
        double difference = current.doubleValue() - comparison.doubleValue();

        report.append("| ")
                .append(label)
                .append(" | ")
                .append(current)
                .append(" | ")
                .append(comparison)
                .append(" | ")
                .append(difference)
                .append(" |\n");
    }

    private String generateAdoc(Statistics statistics, List<String> files, @Nullable Statistics comparisonStatistics) {
        StringBuilder report = new StringBuilder();

        report.append("= Incident Radar report\n\n");
        report.append("== Files\n\n");

        for (String file : files) {
            report.append("* `").append(adocCell(file)).append("`\n");
        }

        appendAdocSummary(report, statistics);
        appendAdocResponseCodes(report, statistics);
        appendAdocResources(report, statistics);
        appendAdocWeekdays(report, statistics);
        appendAdocProtocols(report, statistics);

        if (comparisonStatistics != null) {
            appendAdocComparison(report, statistics, comparisonStatistics);
        }

        return report.toString();
    }

    private void appendAdocSummary(StringBuilder report, Statistics statistics) {
        report.append("\n== Summary\n\n");
        report.append("|===\n");
        report.append("| Metric | Value\n");
        report.append("| Total requests | ")
                .append(statistics.totalRequestsCount())
                .append('\n');

        var sizes = statistics.responseSizeInBytes();

        report.append("| Average response size (bytes) | ")
                .append(sizes.average())
                .append('\n');
        report.append("| Maximum response size (bytes) | ").append(sizes.max()).append('\n');
        report.append("| p95 response size (bytes) | ").append(sizes.p95()).append('\n');
        report.append("|===\n");
    }

    private void appendAdocResponseCodes(StringBuilder report, Statistics statistics) {
        report.append("\n== Response codes\n\n");
        report.append("|===\n");
        report.append("| Status code | Requests\n");

        statistics
                .responseCodes()
                .forEach((code, count) -> report.append("| ")
                        .append(code)
                        .append(' ')
                        .append(httpStatusName(code))
                        .append(" | ")
                        .append(count)
                        .append('\n'));

        report.append("|===\n");
    }

    private void appendAdocResources(StringBuilder report, Statistics statistics) {
        report.append("\n== Top resources\n\n");
        report.append("|===\n");
        report.append("| Resource | Requests\n");

        for (ResourceCount resource : statistics.resources()) {
            report.append("| `")
                    .append(adocCell(resource.resource()))
                    .append("` | ")
                    .append(resource.count())
                    .append('\n');
        }

        report.append("|===\n");
    }

    private void appendAdocWeekdays(StringBuilder report, Statistics statistics) {
        report.append("\n== Requests by day of week\n\n");
        report.append("|===\n");
        report.append("| Day | Requests\n");

        for (DayOfWeek day : DayOfWeek.values()) {
            report.append("| ")
                    .append(day)
                    .append(" | ")
                    .append(statistics.requestsByDayOfWeek().getOrDefault(day, 0L))
                    .append('\n');
        }

        report.append("|===\n");
    }

    private void appendAdocProtocols(StringBuilder report, Statistics statistics) {
        report.append("\n== Unique protocols\n\n");

        if (statistics.uniqueProtocols().isEmpty()) {
            report.append("No protocols found.\n");
            return;
        }

        statistics.uniqueProtocols().stream().sorted().forEach(protocol -> {
            report.append("* `").append(adocCell(protocol)).append("`\n");
        });
    }

    private void appendAdocComparison(StringBuilder report, Statistics statistics, Statistics comparisonStatistics) {

        report.append("\n== Period comparison\n\n");
        report.append("|===\n");
        report.append("| Metric | Main period | Comparison period | Difference\n");

        appendAdocComparisonRow(
                report, "Requests", statistics.totalRequestsCount(), comparisonStatistics.totalRequestsCount());

        appendAdocComparisonRow(
                report,
                "Average response size",
                statistics.responseSizeInBytes().average(),
                comparisonStatistics.responseSizeInBytes().average());

        appendAdocComparisonRow(
                report,
                "Maximum response size",
                statistics.responseSizeInBytes().max(),
                comparisonStatistics.responseSizeInBytes().max());

        appendAdocComparisonRow(
                report,
                "p95 response size",
                statistics.responseSizeInBytes().p95(),
                comparisonStatistics.responseSizeInBytes().p95());

        report.append("|===\n");
    }

    private void appendAdocComparisonRow(StringBuilder report, String label, Number current, Number comparison) {
        report.append("| ")
                .append(label)
                .append(" | ")
                .append(current)
                .append(" | ")
                .append(comparison)
                .append(" | ")
                .append(current.doubleValue() - comparison.doubleValue())
                .append('\n');
    }

    private static String httpStatusName(int code) {
        return HTTP_STATUS_NAMES.getOrDefault(code, "Unknown");
    }

    private static String markdownCell(String value) {
        return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ");
    }

    private static String adocCell(String value) {
        return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ");
    }
}
