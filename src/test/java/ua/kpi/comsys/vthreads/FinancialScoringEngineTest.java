package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class FinancialScoringEngineTest {

    private final CreditRequest validRequest = new CreditRequest(
            "1234567890",
            new BigDecimal("50000.00"),
            24
    );

    enum EngineType {
        THREAD_POOL,
        COMPLETABLE_FUTURE,
        VIRTUAL_THREADS
    }

    private FinancialScoringEngine createEngine(
            EngineType type,
            List<ScoringAgency> agencies) {

        return switch (type) {
            case THREAD_POOL ->
                    new ThreadPoolScoringEngine(agencies);

            case COMPLETABLE_FUTURE ->
                    new CompletableFutureScoringEngine(agencies);

            case VIRTUAL_THREADS ->
                    new VirtualThreadScoringEngine(agencies);
        };
    }


    private ScoringAgency fixedAgency(
            String name, int score, boolean blacklisted) {

        return request -> new RiskScore(
                name, score, blacklisted
        );
    }

    private List<ScoringAgency> normalAgencies() {
        return List.of(
                fixedAgency("CreditHistory", 700, false),
                fixedAgency("BankInternalScoring", 750, false),
                fixedAgency("BlacklistRegistry", 650, false)
        );
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void approvesRequestWithHighScore(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(700, result.finalScore());
            assertTrue(result.approved());
            assertEquals(validRequest, result.request());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsRequestWithLowScore(EngineType type)
            throws Exception {

        List<ScoringAgency> agencies = List.of(
                fixedAgency("CreditHistory", 500, false),
                fixedAgency("BankInternalScoring", 600, false),
                fixedAgency("BlacklistRegistry", 550, false)
        );

        FinancialScoringEngine engine =
                createEngine(type, agencies);

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(550, result.finalScore());
            assertFalse(result.approved());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void approvesRequestAtScoreBoundary(EngineType type)
            throws Exception {

        List<ScoringAgency> agencies = List.of(
                fixedAgency("CreditHistory", 650, false),
                fixedAgency("BankInternalScoring", 650, false),
                fixedAgency("BlacklistRegistry", 650, false)
        );

        FinancialScoringEngine engine =
                createEngine(type, agencies);

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(650, result.finalScore());
            assertTrue(result.approved());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsRequestBelowScoreBoundary(EngineType type)
            throws Exception {

        List<ScoringAgency> agencies = List.of(
                fixedAgency("CreditHistory", 649, false),
                fixedAgency("BankInternalScoring", 649, false),
                fixedAgency("BlacklistRegistry", 649, false)
        );

        FinancialScoringEngine engine =
                createEngine(type, agencies);

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(649, result.finalScore());
            assertFalse(result.approved());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsBlacklistedBorrower(EngineType type)
            throws Exception {

        List<ScoringAgency> agencies = List.of(
                fixedAgency("CreditHistory", 800, false),
                fixedAgency("BankInternalScoring", 850, false),
                fixedAgency("BlacklistRegistry", 800, true)
        );

        FinancialScoringEngine engine =
                createEngine(type, agencies);

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(0, result.finalScore());
            assertFalse(result.approved());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void returnsCorrectVerdictMetadata(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict first =
                    engine.evaluateRequest(validRequest);

            ScoringVerdict second =
                    engine.evaluateRequest(validRequest);

            assertTrue(first.traceId().startsWith("TRACE-FIN-"));

            assertDoesNotThrow(() -> UUID.fromString(
                    first.traceId().substring("TRACE-FIN-".length())
            ));

            assertNotEquals(first.traceId(), second.traceId());
            assertTrue(first.processingTimeMs() >= 0);
            assertEquals(validRequest, first.request());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsNullRequest(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            assertThrows(
                    IllegalArgumentException.class,
                    () -> engine.evaluateRequest(null)
            );
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsInvalidTaxId(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            String[] invalidTaxIds = {
                    null,
                    "",
                    "123456789",
                    "12345678901",
                    "123456789A"
            };

            for (String taxId : invalidTaxIds) {

                CreditRequest request = new CreditRequest(
                        taxId,
                        new BigDecimal("50000.00"),
                        24
                );

                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.evaluateRequest(request)
                );
            }
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsInvalidAmount(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            BigDecimal[] invalidAmounts = {
                    null,
                    new BigDecimal("-1000.00"),
                    BigDecimal.ZERO,
                    new BigDecimal("999.99"),
                    new BigDecimal("1000000.01")
            };

            for (BigDecimal amount : invalidAmounts) {

                CreditRequest request = new CreditRequest(
                        "1234567890", amount, 24
                );

                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.evaluateRequest(request)
                );
            }
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void rejectsInvalidTerm(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            int[] invalidTerms = {-1, 0, 121};

            for (int term : invalidTerms) {

                CreditRequest request = new CreditRequest(
                        "1234567890",
                        new BigDecimal("50000.00"),
                        term
                );

                assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.evaluateRequest(request)
                );
            }
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void acceptsValidBoundaryValues(EngineType type)
            throws Exception {

        FinancialScoringEngine engine =
                createEngine(type, normalAgencies());

        try (AutoCloseable resource = (AutoCloseable) engine) {

            CreditRequest minRequest = new CreditRequest(
                    "1234567890",
                    new BigDecimal("1000.00"),
                    1
            );

            CreditRequest maxRequest = new CreditRequest(
                    "1234567890",
                    new BigDecimal("1000000.00"),
                    120
            );

            assertTrue(
                    engine.evaluateRequest(minRequest).approved()
            );

            assertTrue(
                    engine.evaluateRequest(maxRequest).approved()
            );
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void evaluatesAgenciesConcurrently(EngineType type)
            throws Exception {

        CyclicBarrier barrier = new CyclicBarrier(3);

        ScoringAgency agency = request -> {
            try {
                barrier.await(2, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException(
                        "Agencies did not execute concurrently", e
                );
            }

            return new RiskScore("TestAgency", 700, false);
        };

        FinancialScoringEngine engine = createEngine(
                type, List.of(agency, agency, agency)
        );

        try (AutoCloseable resource = (AutoCloseable) engine) {

            ScoringVerdict result =
                    engine.evaluateRequest(validRequest);

            assertEquals(700, result.finalScore());
            assertTrue(result.approved());
        }
    }


    @ParameterizedTest
    @EnumSource(EngineType.class)
    void handlesAgencyFailure(EngineType type)
            throws Exception {

        ScoringAgency failedAgency = request -> {
            throw new IllegalStateException("Agency unavailable");
        };

        List<ScoringAgency> agencies = List.of(
                fixedAgency("CreditHistory", 700, false),
                failedAgency,
                fixedAgency("BlacklistRegistry", 700, false)
        );

        FinancialScoringEngine engine =
                createEngine(type, agencies);

        try (AutoCloseable resource = (AutoCloseable) engine) {

            assertThrows(
                    IllegalStateException.class,
                    () -> engine.evaluateRequest(validRequest)
            );
        }
    }
}