package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@FunctionalInterface
public interface ScoringAgency {

    RiskScore evaluate(CreditRequest request);

    static ScoringAgency simulate(String name) {
        return request -> {
            ThreadLocalRandom random = ThreadLocalRandom.current();

            try {
                // імітація затримки зовнішнього сервісу
                Thread.sleep(random.nextInt(300, 701));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                throw new IllegalStateException(
                        "Agency request interrupted", e
                );
            }

            int score = random.nextInt(300, 851);
            boolean blacklisted = random.nextDouble() < 0.05;

            return new RiskScore(name, score, blacklisted);
        };
    }

    static List<ScoringAgency> defaultAgencies() {
        return List.of(
                simulate("Bureau CreditHistory"),
                simulate("BankInternalScoring"),
                simulate("BlacklistRegistry")
        );
    }
}