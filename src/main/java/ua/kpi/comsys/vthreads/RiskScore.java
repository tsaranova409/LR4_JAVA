package ua.kpi.comsys.vthreads;

public record RiskScore(
        String agencyName,
        int score,
        boolean isBlacklisted
) {
}