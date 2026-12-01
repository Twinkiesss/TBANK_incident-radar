package academy.incidentradar.statistics;

import academy.incidentradar.model.LogRecord;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collector;
import java.util.stream.Stream;

public final class Statistics {

    private static final int TOP_RESOURCES_LIMIT = 10;
    private static final double P95_QUANTILE = 0.95;
    private static final int ROUNDING_SCALE = 2;

    private final long totalRequestsCount;
    private final Map<Integer, Long> responseCodes;
    private final List<ResourceCount> resources;
    private final ResponseSizeStatistics responseSizeInBytes;
    private final Map<DayOfWeek, Long> requestsByDayOfWeek;
    private final Set<String> uniqueProtocols;

    private Statistics(
            long totalRequestsCount,
            Map<Integer, Long> responseCodes,
            List<ResourceCount> resources,
            ResponseSizeStatistics responseSizeInBytes,
            Map<DayOfWeek, Long> requestsByDayOfWeek,
            Set<String> uniqueProtocols) {

        this.totalRequestsCount = totalRequestsCount;
        this.responseCodes = responseCodes;
        this.resources = resources;
        this.responseSizeInBytes = responseSizeInBytes;
        this.requestsByDayOfWeek = requestsByDayOfWeek;
        this.uniqueProtocols = uniqueProtocols;
    }

    public static Statistics calculate(Stream<LogRecord> records) {
        return records.collect(
                Collector.of(Statistics::newAccumulator, Accumulator::add, Accumulator::combine, Accumulator::finish));
    }

    public static <K> Map<K, Statistics> calculate(Stream<LogRecord> records, Map<K, Predicate<LogRecord>> filters) {

        return records.collect(Collector.of(
                () -> createAccumulators(filters),
                (accumulators, record) -> {
                    for (Map.Entry<K, Predicate<LogRecord>> filterEntry : filters.entrySet()) {

                        if (filterEntry.getValue().test(record)) {
                            Accumulator accumulator = accumulators.get(filterEntry.getKey());

                            if (accumulator != null) {
                                accumulator.add(record);
                            }
                        }
                    }
                },
                (left, right) -> {
                    for (Map.Entry<K, Accumulator> entry : right.entrySet()) {

                        Accumulator accumulator = left.get(entry.getKey());

                        if (accumulator != null) {
                            accumulator.combine(entry.getValue());
                        }
                    }

                    return left;
                },
                accumulators -> {
                    Map<K, Statistics> result = new LinkedHashMap<>();

                    for (Map.Entry<K, Accumulator> entry : accumulators.entrySet()) {

                        result.put(entry.getKey(), entry.getValue().finish());
                    }

                    return result;
                }));
    }

    private static <K> Map<K, Accumulator> createAccumulators(Map<K, Predicate<LogRecord>> filters) {

        Map<K, Accumulator> accumulators = new LinkedHashMap<>();

        filters.keySet().forEach(period -> accumulators.put(period, newAccumulator()));

        return accumulators;
    }

    public static Accumulator newAccumulator() {
        return new Accumulator();
    }

    private static double round(double value) {
        return BigDecimal.valueOf(value)
                .setScale(ROUNDING_SCALE, RoundingMode.HALF_UP)
                .doubleValue();
    }

    public long totalRequestsCount() {
        return totalRequestsCount;
    }

    public Map<Integer, Long> responseCodes() {
        return responseCodes;
    }

    public List<ResourceCount> resources() {
        return resources;
    }

    public ResponseSizeStatistics responseSizeInBytes() {
        return responseSizeInBytes;
    }

    public Map<DayOfWeek, Long> requestsByDayOfWeek() {
        return requestsByDayOfWeek;
    }

    public Set<String> uniqueProtocols() {
        return uniqueProtocols;
    }

    public static final class Accumulator {

        private long total;

        private final Map<Integer, Long> codes = new TreeMap<>();

        private final Map<String, Long> resourceCounts = new LinkedHashMap<>();

        private final List<Long> sizes = new ArrayList<>();

        private final Map<DayOfWeek, Long> weekdayCounts = new EnumMap<>(DayOfWeek.class);

        private final Set<String> protocols = new LinkedHashSet<>();

        private Accumulator() {}

        public void add(LogRecord record) {
            total++;

            codes.merge(record.status(), 1L, Long::sum);

            resourceCounts.merge(record.resource(), 1L, Long::sum);

            sizes.add(record.bodyBytesSent());

            weekdayCounts.merge(record.timestamp().getDayOfWeek(), 1L, Long::sum);

            protocols.add(record.protocol());
        }

        public Accumulator combine(Accumulator other) {
            total += other.total;

            other.codes.forEach((code, count) -> codes.merge(code, count, Long::sum));

            other.resourceCounts.forEach((resource, count) -> resourceCounts.merge(resource, count, Long::sum));

            other.weekdayCounts.forEach((day, count) -> weekdayCounts.merge(day, count, Long::sum));

            sizes.addAll(other.sizes);

            protocols.addAll(other.protocols);

            return this;
        }

        public Statistics finish() {
            List<ResourceCount> topResources = resourceCounts.entrySet().stream()
                    .map(entry -> new ResourceCount(entry.getKey(), entry.getValue()))
                    .sorted(Comparator.comparingLong(ResourceCount::count)
                            .reversed()
                            .thenComparing(ResourceCount::resource))
                    .limit(TOP_RESOURCES_LIMIT)
                    .toList();

            Map<Integer, Long> sortedCodes = new LinkedHashMap<>(codes);

            Map<DayOfWeek, Long> sortedWeekdays = new EnumMap<>(DayOfWeek.class);

            for (DayOfWeek day : DayOfWeek.values()) {
                sortedWeekdays.put(day, weekdayCounts.getOrDefault(day, 0L));
            }

            ResponseSizeStatistics sizeStatistics;

            if (sizes.isEmpty()) {
                sizeStatistics = new ResponseSizeStatistics(0.0, 0, 0.0);
            } else {
                sizes.sort(Long::compareTo);

                double sum = 0.0;

                for (long size : sizes) {
                    sum += size;
                }

                double average = sum / sizes.size();

                long max = sizes.get(sizes.size() - 1);

                int p95Index = (int) Math.ceil(P95_QUANTILE * sizes.size()) - 1;

                double p95 = sizes.get(p95Index);

                sizeStatistics = new ResponseSizeStatistics(round(average), max, round(p95));
            }

            return new Statistics(
                    total, sortedCodes, topResources, sizeStatistics, sortedWeekdays, Set.copyOf(protocols));
        }
    }
}
