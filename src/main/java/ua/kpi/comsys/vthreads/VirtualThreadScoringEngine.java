package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class VirtualThreadScoringEngine
        implements FinancialScoringEngine, AutoCloseable {

    private final ExecutorService executor;
    private final List<ScoringAgency> agencies;

    public VirtualThreadScoringEngine() {
        this(ScoringAgency.defaultAgencies());
    }

    VirtualThreadScoringEngine(List<ScoringAgency> agencies) {
        this.agencies = List.copyOf(agencies);
        executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {

        ScoringSupport.validate(request);
        long startTime = System.nanoTime();

        List<Future<RiskScore>> futures = new ArrayList<>();

        try {
            // виконання запитів у віртуальних потоках
            for (ScoringAgency agency : agencies) {
                futures.add(
                        executor.submit(() -> agency.evaluate(request))
                );
            }

            List<RiskScore> scores = new ArrayList<>();

            for (Future<RiskScore> future : futures) {
                scores.add(future.get());
            }

            return ScoringSupport.createVerdict(
                    request, scores, startTime
            );

        } catch (InterruptedException e) {
            futures.forEach(future -> future.cancel(true));
            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Scoring request interrupted", e
            );

        } catch (ExecutionException e) {
            futures.forEach(future -> future.cancel(true));

            throw new IllegalStateException(
                    "Agency evaluation failed", e.getCause()
            );
        }
    }

    @Override
    public void close() {
        executor.close();
    }
}