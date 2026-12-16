package pl.wsb.likely.scoring.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;

import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.scoring.api.ForecastInput;
import pl.wsb.likely.scoring.api.RankingRowView;

import java.math.BigDecimal;
import java.util.List;

@ServiceTest
@TestPropertySource(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:read-services;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
class ScoringServiceTest {

    @Autowired private ScoringService scoring;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("Ranking by mean Brier score with minScored 2, balance shown next to the score")
    void rankingOracle() {
        Page<RankingRowView> page = scoring.ranking(2, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(RankingRowView::rank).containsExactly(1, 2, 3);
        assertThat(page.getContent())
                .extracting(RankingRowView::displayName)
                .containsExactly("Piotr", "Ola", "Jakub");
        assertThat(page.getContent())
                .extracting(r -> r.meanBrier().toPlainString())
                .containsExactly("0.208310", "0.212251", "0.256327");
        assertThat(page.getContent())
                .extracting(r -> r.balance().toPlainString())
                .containsExactly("1011.5948", "1012.8157", "970.2496");
        assertThat(page.getContent()).extracting(RankingRowView::scoredQuestions).containsOnly(2L);
    }

    @Test
    @DisplayName("minScored filters players; rank continues across pages")
    void thresholdAndPaging() {
        assertThat(scoring.ranking(1, PageRequest.of(0, 20)).getTotalElements()).isEqualTo(3);
        assertThat(scoring.ranking(3, PageRequest.of(0, 20)).getContent()).isEmpty();

        Page<RankingRowView> second = scoring.ranking(1, PageRequest.of(1, 2));

        assertThat(second.getContent()).hasSize(1);
        assertThat(second.getContent().get(0).rank()).isEqualTo(3);
        assertThat(second.getContent().get(0).displayName()).isEqualTo("Jakub");
        assertThat(second.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("Scoring needs the resolution's transaction and never runs on its own")
    void scoringRequiresTransaction() {
        Long question = SeedIds.question(jdbc, "nobel");
        Long account = SeedIds.account(jdbc, "ola@");

        assertThatThrownBy(
                        () ->
                                scoring.scoreQuestion(
                                        question,
                                        true,
                                        List.of(new ForecastInput(account, new BigDecimal("0.6")))))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
