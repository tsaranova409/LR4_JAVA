package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class PerformanceBenchmarkMain {

    private static final int WARM_UP_REQUESTS = 1_000;
    private static final int TOTAL_REQUESTS = 10_000;

    private static final ThreadMXBean THREAD_BEAN =
            ManagementFactory.getThreadMXBean();

    private record PhaseResult(
            double totalTimeMs,
            double[] latencies
    ) {
    }

    private record BenchmarkResult(
            String name,
            double totalTimeMs,
            double throughput,
            double p50,
            double p95,
            double p99,
            int peakThreads,
            double heapUsageMb
    ) {
    }

    public static void main(String[] args) throws Exception {

        System.out.println("========================================");
        System.out.println("FINANCIAL SCORING PERFORMANCE BENCHMARK");
        System.out.println("========================================");

        System.out.println("Java version: " +
                System.getProperty("java.version"));

        System.out.println("Available processors: " +
                Runtime.getRuntime().availableProcessors());

        System.out.println("Warm-up requests: " + WARM_UP_REQUESTS);
        System.out.println("Execution requests: " + TOTAL_REQUESTS);

        List<BenchmarkResult> results = new ArrayList<>();

        String mode = args.length == 0
                ? "all"
                : args[0].toLowerCase(Locale.ROOT);

        if (!List.of(
                "all", "threadpool", "completablefuture", "virtual"
        ).contains(mode)) {

            throw new IllegalArgumentException(
                    "Unknown benchmark mode: " + mode
            );
        }

        if (mode.equals("all") || mode.equals("threadpool")) {

            try (ThreadPoolScoringEngine engine =
                         new ThreadPoolScoringEngine()) {

                results.add(
                        runBenchmark("ThreadPoolExecutor", engine)
                );
            }
        }


        if (mode.equals("all") || mode.equals("completablefuture")) {

            try (CompletableFutureScoringEngine engine =
                         new CompletableFutureScoringEngine()) {

                results.add(
                        runBenchmark("CompletableFuture", engine)
                );
            }
        }


        if (mode.equals("all") || mode.equals("virtual")) {

            try (VirtualThreadScoringEngine engine =
                         new VirtualThreadScoringEngine()) {

                results.add(
                        runBenchmark("Virtual Threads", engine)
                );
            }
        }

        printSummary(results);
    }


    private static BenchmarkResult runBenchmark(
            String name,
            FinancialScoringEngine engine) throws Exception {

        System.out.println();
        System.out.println("========================================");
        System.out.println(name);
        System.out.println("========================================");

        // фаза прогріву
        System.out.println("Warm-up phase started...");

        runPhase(engine, WARM_UP_REQUESTS);

        System.out.println("Warm-up phase completed.");


        THREAD_BEAN.resetPeakThreadCount();


        System.out.println("Execution phase started...");

        PhaseResult phase = runPhase(engine, TOTAL_REQUESTS);

        int peakThreads = THREAD_BEAN.getPeakThreadCount();

        double heapUsageMb = getHeapUsageMb();

        double[] latencies = phase.latencies();

        Arrays.sort(latencies);

        double throughput = TOTAL_REQUESTS /
                (phase.totalTimeMs() / 1000.0);

        BenchmarkResult result = new BenchmarkResult(
                name,
                phase.totalTimeMs(),
                throughput,
                percentile(latencies, 50),
                percentile(latencies, 95),
                percentile(latencies, 99),
                peakThreads,
                heapUsageMb
        );

        printResult(result);

        return result;
    }


    private static PhaseResult runPhase(
            FinancialScoringEngine engine,
            int requestCount) throws Exception {

        List<Future<Double>> futures = new ArrayList<>();

        CountDownLatch startSignal = new CountDownLatch(1);

        long[] startTime = new long[1];


        try (ExecutorService clientExecutor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            try {
                for (int i = 0; i < requestCount; i++) {

                    CreditRequest request = createRequest(i);

                    Future<Double> future = clientExecutor.submit(() -> {

                        startSignal.await();

                        engine.evaluateRequest(request);

                        return (System.nanoTime() - startTime[0])
                                / 1_000_000.0;
                    });

                    futures.add(future);
                }

                startTime[0] = System.nanoTime();


                startSignal.countDown();

                double[] latencies = new double[requestCount];

                for (int i = 0; i < requestCount; i++) {
                    latencies[i] = futures.get(i).get();
                }

                double totalTimeMs =
                        (System.nanoTime() - startTime[0])
                                / 1_000_000.0;

                return new PhaseResult(totalTimeMs, latencies);

            } catch (Exception e) {

                futures.forEach(future -> future.cancel(true));

                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }

                throw e;

            } finally {
                startSignal.countDown();
            }
        }
    }


    private static CreditRequest createRequest(int index) {

        String taxId = String.format(
                Locale.ROOT, "%010d", index
        );

        BigDecimal amount = BigDecimal.valueOf(
                1000L + (index % 1000) * 100L
        );

        int termMonths = 1 + index % 120;

        return new CreditRequest(
                taxId,
                amount,
                termMonths
        );
    }


    private static double percentile(
            double[] sortedValues,
            int percentile) {

        int index = (int) Math.ceil(
                percentile / 100.0 * sortedValues.length
        ) - 1;

        return sortedValues[Math.max(0, index)];
    }


    private static double getHeapUsageMb() {

        Runtime runtime = Runtime.getRuntime();

        return (runtime.totalMemory() - runtime.freeMemory())
                / (1024.0 * 1024.0);
    }


    private static void printResult(BenchmarkResult result) {

        System.out.println();
        System.out.println("Execution phase completed.");

        System.out.printf(
                Locale.ROOT,
                "Total time: %.2f ms%n",
                result.totalTimeMs()
        );

        System.out.printf(
                Locale.ROOT,
                "Throughput: %.2f ops/sec%n",
                result.throughput()
        );

        System.out.printf(
                Locale.ROOT,
                "Latency p50: %.2f ms%n",
                result.p50()
        );

        System.out.printf(
                Locale.ROOT,
                "Latency p95: %.2f ms%n",
                result.p95()
        );

        System.out.printf(
                Locale.ROOT,
                "Latency p99: %.2f ms%n",
                result.p99()
        );

        System.out.println(
                "Peak platform threads: " + result.peakThreads()
        );

        System.out.printf(
                Locale.ROOT,
                "Heap usage: %.2f MB%n",
                result.heapUsageMb()
        );
    }


    private static void printSummary(
            List<BenchmarkResult> results) {

        System.out.println();
        System.out.println("PERFORMANCE COMPARISON");

        String separator = "-".repeat(125);

        System.out.println(separator);

        System.out.printf(
                "%-22s %14s %14s %13s %13s %13s %10s %12s%n",
                "Approach",
                "Time (ms)",
                "Ops/sec",
                "p50 (ms)",
                "p95 (ms)",
                "p99 (ms)",
                "Threads",
                "Heap (MB)"
        );

        System.out.println(separator);

        for (BenchmarkResult result : results) {

            System.out.printf(
                    Locale.ROOT,
                    "%-22s %14.2f %14.2f %13.2f %13.2f %13.2f %10d %12.2f%n",
                    result.name(),
                    result.totalTimeMs(),
                    result.throughput(),
                    result.p50(),
                    result.p95(),
                    result.p99(),
                    result.peakThreads(),
                    result.heapUsageMb()
            );
        }

        System.out.println(separator);
    }
}