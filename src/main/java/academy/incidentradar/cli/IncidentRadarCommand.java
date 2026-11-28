package academy.incidentradar.cli;

import academy.incidentradar.filter.DateFilter;
import academy.incidentradar.model.LogRecord;
import academy.incidentradar.model.OutputFormat;
import academy.incidentradar.parser.LogParser;
import academy.incidentradar.report.ReportGenerator;
import academy.incidentradar.report.ReportWriter;
import academy.incidentradar.source.SourceReader;
import academy.incidentradar.source.SourceResolver;
import academy.incidentradar.statistics.Statistics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(
        name = "incident-radar",
        mixinStandardHelpOptions = true,
        description = "Analyzes NGINX logs and builds a statistics report.")
public final class IncidentRadarCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(IncidentRadarCommand.class);

    @Spec
    private @Nullable CommandSpec spec;

    @Option(
            names = {"--path", "-p"},
            required = true,
            description = "File, glob pattern or URL.")
    private @Nullable String path;

    @Parameters(arity = "0..*", paramLabel = "PATH")
    private List<String> additionalPaths = new ArrayList<>();

    @Option(
            names = {"--output-format", "-f"},
            defaultValue = "markdown",
            description = "Report format: json or markdown.")
    private @Nullable String outputFormat;

    @Option(
            names = {"--output-path", "-o"},
            description = "Path to write the report. If omitted, report is printed to stdout.")
    private @Nullable Path outputPath;

    @Option(names = "--from", description = "Start date inclusive (yyyy-MM-dd).")
    private @Nullable String from;

    @Option(names = "--to", description = "End date inclusive (yyyy-MM-dd).")
    private @Nullable String to;

    @Option(names = "--compare-from", description = "Comparison period start date inclusive (yyyy-MM-dd).")
    private @Nullable String comparisonFrom;

    @Option(names = "--compare-to", description = "Comparison period end date inclusive (yyyy-MM-dd).")
    private @Nullable String comparisonTo;

    @Override
    public Integer call() {
        try {
            run();
            return 0;
        } catch (CliException e) {
            if (spec == null) {
                LOG.error("CLI error: {}", e.getMessage());
                return 2;
            }
            throw new ParameterException(spec.commandLine(), e.getMessage(), e);
        }
    }

    private void run() {
        String pathValue = requireNonNull(path, "--path");
        OutputFormat format = OutputFormat.parse(requireNonNull(outputFormat, "--output-format"));

        LocalDate fromDate = parseDate("--from", from);
        LocalDate toDate = parseDate("--to", to);
        LocalDate comparisonFromDate = parseDate("--compare-from", comparisonFrom);
        LocalDate comparisonToDate = parseDate("--compare-to", comparisonTo);

        validatePeriod(fromDate, toDate, "--from", "--to");
        validateComparisonPeriod(fromDate, toDate, comparisonFromDate, comparisonToDate);

        validateOutputPath(format);

        SourceResolver resolver = new SourceResolver();
        SourceReader reader = new SourceReader();

        List<String> paths = new ArrayList<>();
        paths.add(pathValue);
        paths.addAll(additionalPaths);

        List<String> sources = new ArrayList<>();
        for (String inputPath : paths) {
            sources.addAll(resolver.resolve(inputPath));
        }

        LOG.info("Resolved {} source(s)", sources.size());

        LogParser parser = new LogParser();

        Period mainPeriod = new Period(fromDate, toDate);
        @Nullable
        Period comparisonPeriod = comparisonFromDate == null ? null : new Period(comparisonFromDate, comparisonToDate);

        Map<Period, Statistics> statisticsByPeriod =
                calculateStatistics(sources, reader, parser, mainPeriod, comparisonPeriod);

        Statistics statistics = statisticsByPeriod.get(mainPeriod);
        if (statistics == null) {
            throw new IllegalStateException("Main period statistics were not calculated");
        }

        @Nullable
        Statistics comparisonStatistics = comparisonPeriod == null ? null : statisticsByPeriod.get(comparisonPeriod);

        String report = new ReportGenerator().generate(statistics, sources, format, comparisonStatistics);

        if (outputPath == null) {
            System.out.print(report);
        } else {
            new ReportWriter().write(outputPath, report);
            LOG.info("Report saved to {}", outputPath);
        }

        LOG.info("Total requests: {}", statistics.totalRequestsCount());
    }

    private Map<Period, Statistics> calculateStatistics(
            List<String> sources,
            SourceReader reader,
            LogParser parser,
            Period mainPeriod,
            @Nullable Period comparisonPeriod) {

        Map<Period, Statistics.Accumulator> accumulators = new LinkedHashMap<>();
        accumulators.put(mainPeriod, Statistics.newAccumulator());

        if (comparisonPeriod != null) {
            accumulators.putIfAbsent(comparisonPeriod, Statistics.newAccumulator());
        }

        Map<Period, Predicate<LogRecord>> filters = new LinkedHashMap<>();
        for (Period period : accumulators.keySet()) {
            filters.put(period, DateFilter.inRange(period.fromDate(), period.toDate()));
        }

        try (Stream<String> linesStream = sources.stream().flatMap(reader::read)) {
            linesStream.map(parser::parseLine).flatMap(Optional::stream).forEach(record -> {
                for (Map.Entry<Period, Statistics.Accumulator> entry : accumulators.entrySet()) {
                    Predicate<LogRecord> filter = filters.get(entry.getKey());
                    if (filter != null && filter.test(record)) {
                        entry.getValue().add(record);
                    }
                }
            });
        }

        Map<Period, Statistics> result = new LinkedHashMap<>();
        accumulators.forEach((period, accumulator) -> result.put(period, accumulator.finish()));

        return result;
    }

    private static void validatePeriod(
            @Nullable LocalDate fromDate, @Nullable LocalDate toDate, String fromOption, String toOption) {

        if (fromDate != null && toDate != null && !fromDate.isBefore(toDate)) {
            throw new CliException(fromOption + " must be strictly before " + toOption);
        }
    }

    private static void validateComparisonPeriod(
            @Nullable LocalDate fromDate,
            @Nullable LocalDate toDate,
            @Nullable LocalDate comparisonFromDate,
            @Nullable LocalDate comparisonToDate) {

        if (comparisonFromDate == null && comparisonToDate == null) {
            return;
        }

        if (comparisonFromDate == null || comparisonToDate == null) {
            throw new CliException("--compare-from and --compare-to must be specified together");
        }

        if (fromDate == null || toDate == null) {
            throw new CliException("--from and --to are required when using a comparison period");
        }

        validatePeriod(comparisonFromDate, comparisonToDate, "--compare-from", "--compare-to");
    }

    private void validateOutputPath(OutputFormat format) {
        Path out = outputPath;
        if (out == null) {
            return;
        }

        if (Files.exists(out)) {
            throw new CliException("Output file already exists: " + out);
        }

        String expected = "." + format.extension();
        Path fileName = out.getFileName();

        if (fileName == null) {
            throw new CliException("Invalid output file path: " + out);
        }

        String name = fileName.toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(expected)) {
            throw new CliException("Output file extension must be " + expected + " for format " + format.name());
        }
    }

    private static @Nullable LocalDate parseDate(String option, @Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new CliException("Invalid " + option + " date: " + value, e);
        }
    }

    private static String requireNonNull(@Nullable String value, String name) {
        if (value == null) {
            throw new CliException("Missing required argument: " + name);
        }

        return value;
    }

    private record Period(
            @Nullable LocalDate fromDate, @Nullable LocalDate toDate) {}
}
