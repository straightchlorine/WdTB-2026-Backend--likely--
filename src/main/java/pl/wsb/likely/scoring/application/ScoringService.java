package pl.wsb.likely.scoring.application;

import jakarta.persistence.EntityManager;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.scoring.api.ForecastInput;
import pl.wsb.likely.scoring.api.RankingRowView;
import pl.wsb.likely.scoring.entity.ScoreResult;
import pl.wsb.likely.scoring.repository.RankingRow;
import pl.wsb.likely.scoring.repository.ScoreResultRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.stream.IntStream;

@Service
@Transactional(readOnly = true)
public class ScoringService {

    private final ScoreResultRepository scores;
    private final EntityManager entityManager;

    public ScoringService(ScoreResultRepository scores, EntityManager entityManager) {
        this.scores = scores;
        this.entityManager = entityManager;
    }

    /**
     * Stores one Brier score per forecast, (forecast - outcome)^2 at scale 6. It runs inside the
     * resolution, so the scores and the payouts commit or roll back together.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int scoreQuestion(Long questionId, boolean outcomeYes, List<ForecastInput> forecasts) {
        BigDecimal outcome = outcomeYes ? BigDecimal.ONE : BigDecimal.ZERO;
        Question question = entityManager.getReference(Question.class, questionId);

        for (ForecastInput input : forecasts) {
            BigDecimal brier =
                    input.forecast().subtract(outcome).pow(2).setScale(6, RoundingMode.HALF_UP);
            UserAccount account = entityManager.getReference(UserAccount.class, input.accountId());

            scores.save(new ScoreResult(account, question, input.forecast(), brier));
        }

        return forecasts.size();
    }

    /** Players with at least {@code minScored} scores, lowest mean Brier first. */
    public Page<RankingRowView> ranking(int minScored, Pageable paging) {
        Pageable unsorted = PageRequest.of(paging.getPageNumber(), paging.getPageSize());
        Page<RankingRow> rows = scores.ranking(minScored, unsorted);
        List<RankingRow> content = rows.getContent();
        int first = (int) unsorted.getOffset();

        List<RankingRowView> views =
                IntStream.range(0, content.size())
                        .mapToObj(i -> view(first + i + 1, content.get(i)))
                        .toList();

        return new PageImpl<>(views, unsorted, rows.getTotalElements());
    }

    private static RankingRowView view(int rank, RankingRow row) {
        // The mean is the exact BigDecimal sum divided by the count, not a double average.
        BigDecimal mean =
                row.getBrierSum()
                        .divide(BigDecimal.valueOf(row.getScored()), 6, RoundingMode.HALF_UP);

        return new RankingRowView(
                rank,
                row.getAccountId(),
                row.getDisplayName(),
                mean,
                row.getScored(),
                row.getBalance());
    }
}
