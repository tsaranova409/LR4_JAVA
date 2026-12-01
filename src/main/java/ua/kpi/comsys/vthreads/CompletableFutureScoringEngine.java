package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CompletableFutureScoringEngine
        implements FinancialScoringEngine, AutoCloseable {

    private final ExecutorService executor;
    private final List<ScoringAgency> agencies;

    public CompletableFutureScoringEngine() {
        this(ScoringAgency.defaultAgencies());
    }

    CompletableFutureScoringEngine(List<ScoringAgency> agencies) {
        this.agencies = List.copyOf(agencies);
        executor = Executors.newFixedThreadPool(10);
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {

        try {
            return evaluateRequestAsync(request).join();

        } catch (CompletionException e) {
            throw new IllegalStateException(
                    "Agency evaluation failed", e.getCause()
            );
        }
    }

    public CompletableFuture<ScoringVerdict> evaluateRequestAsync(
            CreditRequest request) {

        ScoringSupport.validate(request);
        long startTime = System.nanoTime();

        // асинхронне опитування агентств
        List<CompletableFuture<RiskScore>> futures = agencies.stream()
                .map(agency -> CompletableFuture.supplyAsync(
                        () -> agency.evaluate(request),
                        executor
                ))
                .toList();

        CompletableFuture<Void> allCompleted =
                CompletableFuture.allOf(
                        futures.toArray(CompletableFuture[]::new)
                );

        // об'єднання результатів
        return allCompleted.thenApply(ignored -> {

            List<RiskScore> scores = futures.stream()
                    .map(CompletableFuture::join)
                    .toList();

            return ScoringSupport.createVerdict(
                    request, scores, startTime
            );
        });
    }

    @Override
    public void close() {
        executor.close();
    }
}