package pl.wsb.likely.market.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import pl.wsb.likely.SeedIds;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.market.entity.Trade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Trade queries against the seed. Piotr, Jakub and Ola each trade once in the temperature and
 * Czechia questions.
 */
@DataJpaTest
class TradeQueriesTest {

    @Autowired private TradeRepository trades;
    @Autowired private JdbcTemplate jdbc;

    private Long question(String titlePart) {
        return SeedIds.question(jdbc, titlePart);
    }

    @Test
    @DisplayName("Trade count and volume per question; questions without trades are absent")
    void statsByQuestion() {
        Long czechia = question("czechia");
        Long legia = question("legia");
        Long nobel = question("nobel");

        List<QuestionStats> stats = trades.statsByQuestion(List.of(czechia, legia, nobel));

        assertThat(stats)
                .extracting(QuestionStats::getRefId)
                .containsExactlyInAnyOrder(czechia, legia);

        QuestionStats forCzechia =
                stats.stream().filter(s -> s.getRefId().equals(czechia)).findFirst().orElseThrow();
        assertThat(forCzechia.getTrades()).isEqualTo(3);
        assertThat(forCzechia.getAmount()).isEqualByComparingTo("23.5613");
    }

    @Test
    @DisplayName("Newest trades of a question, highest id first, limited by the page")
    void newestInQuestion() {
        Long czechia = question("czechia");

        List<Trade> newest = trades.findNewestInQuestion(czechia, PageRequest.of(0, 2));

        assertThat(newest).hasSize(2);
        assertThat(newest.get(0).getId()).isGreaterThan(newest.get(1).getId());

        // Ola's NO 12 is the last trade there.
        assertThat(newest.get(0).getSide()).isEqualTo(Outcome.NO);
        assertThat(newest.get(0).getShares()).isEqualByComparingTo("12");
        assertThat(trades.findNewestInQuestion(question("nobel"), PageRequest.of(0, 501)))
                .isEmpty();
    }

    @Test
    @DisplayName("A player's trades, newest first, with the question loaded")
    void pageByAccount() {
        Long piotr = SeedIds.account(jdbc, "piotr.lis@");

        Page<Trade> first =
                trades.findPageByAccountId(
                        piotr, PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "id")));
        Page<Trade> second =
                trades.findPageByAccountId(
                        piotr, PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "id")));

        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.getContent())
                .extracting(t -> t.getQuestion().getId())
                .containsExactly(question("legia"), question("czechia"));
        assertThat(Hibernate.isInitialized(first.getContent().get(0).getQuestion())).isTrue();
        assertThat(second.getContent())
                .extracting(t -> t.getQuestion().getId())
                .containsExactly(question("average temperature"));
    }

    @Test
    @DisplayName("A player with no trades gets an empty page")
    void pageByAccountWithoutTrades() {
        Long kuba = SeedIds.account(jdbc, "kuba@");

        assertThat(trades.findPageByAccountId(kuba, PageRequest.of(0, 20)).getTotalElements())
                .isZero();
    }

    @Test
    @DisplayName("What one wallet spent per question")
    void spentByQuestion() {
        Long piotrWallet = SeedIds.wallet(jdbc, "piotr.lis@");

        Map<Long, BigDecimal> spent =
                trades.spentByQuestion(piotrWallet).stream()
                        .collect(Collectors.toMap(SpentBy::getRefId, SpentBy::getAmount));

        assertThat(spent).hasSize(3);
        assertThat(spent.get(question("average temperature"))).isEqualByComparingTo("10.4992");
        assertThat(spent.get(question("czechia"))).isEqualByComparingTo("7.7810");
        assertThat(spent.get(question("legia"))).isEqualByComparingTo("5.1250");
    }

    @Test
    @DisplayName("What every wallet spent in one question (the refund of a CANCEL)")
    void spentByWallet() {
        Map<Long, BigDecimal> spent =
                trades.spentByWallet(question("czechia")).stream()
                        .collect(Collectors.toMap(SpentBy::getRefId, SpentBy::getAmount));

        assertThat(spent.get(SeedIds.wallet(jdbc, "piotr.lis@"))).isEqualByComparingTo("7.7810");
        assertThat(spent.get(SeedIds.wallet(jdbc, "jakub.kucharski@")))
                .isEqualByComparingTo("9.7503");
        assertThat(spent.get(SeedIds.wallet(jdbc, "ola@"))).isEqualByComparingTo("6.0300");
        assertThat(spent).hasSize(3);
    }

    @Test
    @DisplayName("One last trade per player when everyone traded once")
    void lastTradesWithSingleTrades() {
        List<Trade> last = trades.findLastTradesInQuestion(question("czechia"));

        assertThat(last).hasSize(3);
    }

    @Test
    @Sql("/sql/second-trade-in-legia.sql")
    @DisplayName("A player who traded twice contributes only the trade with the highest id")
    void lastTradeIsTheHighestId() {
        List<Trade> last = trades.findLastTradesInQuestion(question("legia"));

        assertThat(last).hasSize(2);
        assertThat(last)
                .extracting(t -> t.getPriceAfter().toPlainString())
                .containsExactlyInAnyOrder("0.462570", "0.450166");
    }
}
