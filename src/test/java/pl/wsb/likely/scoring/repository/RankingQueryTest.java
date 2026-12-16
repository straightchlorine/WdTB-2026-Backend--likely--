package pl.wsb.likely.scoring.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The ranking query against the seed scores, where each player has two scored questions. */
@DataJpaTest
class RankingQueryTest {

    @Autowired private ScoreResultRepository scores;

    private static BigDecimal mean(RankingRow row) {
        return row.getBrierSum()
                .divide(BigDecimal.valueOf(row.getScored()), 6, RoundingMode.HALF_UP);
    }

    @Test
    @DisplayName("Players are ordered by mean Brier, lowest first, with their balance")
    void rankingOrder() {
        Page<RankingRow> page = scores.ranking(2, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent())
                .extracting(RankingRow::getDisplayName)
                .containsExactly("Piotr", "Ola", "Jakub");
        assertThat(page.getContent()).extracting(RankingRow::getScored).containsOnly(2L);
        assertThat(page.getContent())
                .extracting(r -> mean(r).toPlainString())
                .containsExactly("0.208310", "0.212251", "0.256327");
        assertThat(page.getContent())
                .extracting(r -> r.getBalance().toPlainString())
                .containsExactly("1011.5948", "1012.8157", "970.2496");
    }

    @Test
    @DisplayName("minScored 1 lists the same players; 3 lists nobody")
    void minScoredThreshold() {
        assertThat(scores.ranking(1, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(3);

        Page<RankingRow> none = scores.ranking(3, PageRequest.of(0, 10));

        assertThat(none.getTotalElements()).isZero();
        assertThat(none.getContent()).isEmpty();
    }

    @Test
    @DisplayName("Paging keeps the order and the total")
    void paging() {
        Page<RankingRow> second = scores.ranking(2, PageRequest.of(1, 2));

        assertThat(second.getTotalElements()).isEqualTo(3);
        assertThat(second.getContent())
                .extracting(RankingRow::getDisplayName)
                .containsExactly("Jakub");
    }
}
