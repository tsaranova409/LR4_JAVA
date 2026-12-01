package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class ScoringSupport {

    private static final BigDecimal MIN_AMOUNT =
            new BigDecimal("1000.00");

    private static final BigDecimal MAX_AMOUNT =
            new BigDecimal("1000000.00");

    private ScoringSupport() {
    }

    // валідація кредитної заявки
    static void validate(CreditRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Credit request must not be null"
            );
        }

        if (request.taxId() == null
                || !request.taxId().matches("\\d{10}")) {

            throw new IllegalArgumentException(
                    "Tax ID must contain exactly 10 digits"
            );
        }

        BigDecimal amount = request.requestedAmount();

        if (amount == null
                || amount.compareTo(MIN_AMOUNT) < 0
                || amount.compareTo(MAX_AMOUNT) > 0) {

            throw new IllegalArgumentException(
                    "Credit amount must be between 1000 and 1000000"
            );
        }

        if (request.termMonths() < 1
                || request.termMonths() > 120) {

            throw new IllegalArgumentException(
                    "Credit term must be between 1 and 120 months"
            );
        }
    }

    // обчислення фінального бала та формування рішення
    static ScoringVerdict createVerdict(
            CreditRequest request,
            List<RiskScore> scores,
            long startTime) {

        boolean blacklisted = scores.stream()
                .anyMatch(RiskScore::isBlacklisted);

        int finalScore = blacklisted
                ? 0
                : scores.stream()
                .mapToInt(RiskScore::score)
                .sum() / scores.size();

        boolean approved = !blacklisted && finalScore >= 650;

        String traceId = "TRACE-FIN-" + UUID.randomUUID();

        long processingTimeMs = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startTime
        );

        return new ScoringVerdict(
                traceId,
                request,
                finalScore,
                approved,
                processingTimeMs
        );
    }
}