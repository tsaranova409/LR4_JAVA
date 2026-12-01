package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class ThreadPoolScoringEngine
        implements FinancialScoringEngine, AutoCloseable {

    private final ThreadPoolExecutor executor;
    private final List<ScoringAgency> agencies;

    public ThreadPoolScoringEngine() {
        this(ScoringAgency.defaultAgencies());
    }

    ThreadPoolScoringEngine(List<ScoringAgency> agencies) {
        this.agencies = List.copyOf(agencies);

        executor = new ThreadPoolExecutor(
                10,
                10,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>()
        );
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {

        ScoringSupport.validate(request);
        long startTime = System.nanoTime();

        List<Future<RiskScore>> futures = new ArrayList<>();

        try {
            // паралельний запуск запитів до агентств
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