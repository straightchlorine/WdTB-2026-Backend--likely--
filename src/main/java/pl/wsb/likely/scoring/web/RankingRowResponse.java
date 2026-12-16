package pl.wsb.likely.scoring.web;

import pl.wsb.likely.scoring.api.RankingRowView;

import java.math.BigDecimal;

public record RankingRowResponse(
        int rank,
        Long accountId,
        String displayName,
        BigDecimal meanBrier,
        long scoredQuestions,
        BigDecimal balance) {

    static RankingRowResponse from(RankingRowView v) {
        return new RankingRowResponse(
                v.rank(),
                v.accountId(),
                v.displayName(),
                v.meanBrier(),
                v.scoredQuestions(),
                v.balance());
    }
}
