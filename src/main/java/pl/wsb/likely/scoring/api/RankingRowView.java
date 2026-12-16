package pl.wsb.likely.scoring.api;

import java.math.BigDecimal;

public record RankingRowView(
        int rank,
        Long accountId,
        String displayName,
        BigDecimal meanBrier,
        long scoredQuestions,
        BigDecimal balance) {}
