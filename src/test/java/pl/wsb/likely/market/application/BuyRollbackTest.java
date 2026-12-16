package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import pl.wsb.likely.MarketInvariants;
import pl.wsb.likely.RepositoryHooks;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.market.entity.Trade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * A buy that fails at its last step must undo the changes to the market, wallet, holding and
 * trades. The failure is thrown after the trade is saved and flushed, so the database holds the
 * half-done work until the rollback.
 */
@ServiceTest
@Import(RepositoryHooks.class)
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:buy-rollback;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class BuyRollbackTest {

    @Autowired private TradingService trading;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private Long legia;
    private CurrentUser ola;

    @BeforeEach
    void setUp() {
        legia = SeedIds.question(jdbc, "legia");
        ola = new CurrentUser(SeedIds.account(jdbc, "ola@"), false);
    }

    @AfterEach
    void removeHook() {
        RepositoryHooks.clear();
    }

    private Map<String, Object> snapshot(Long question) {
        return Map.of(
                "question",
                jdbc.queryForMap(
                        "select shares_yes, shares_no, version, status from question where id = ?",
                        question),
                "wallet",
                jdbc.queryForMap(
                        "select balance, version from wallet where account_id = ?", ola.id()),
                "holdings",
                jdbc.queryForList("select * from holding order by id"),
                "trades",
                jdbc.queryForList("select * from trade order by id"));
    }

    @Test
    @DisplayName(
            "A failure on the last step leaves question, wallet, holding and trades as they were")
    void failedBuyChangesNothing() {
        Map<String, Object> before = snapshot(legia);
        int holdingsBefore = jdbc.queryForObject("select count(*) from holding", Integer.class);

        RepositoryHooks.afterCall(
                call -> {
                    if (call.getMethod().getName().equals("save")
                            && call.getArguments()[0] instanceof Trade) {
                        // Push the market and wallet updates to the database, then fail.
                        entityManager.flush();
                        throw new IllegalStateException("boom after the trade was written");
                    }
                });

        assertThatThrownBy(() -> trading.buy(legia, ola, Outcome.YES, new BigDecimal("25"), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("boom");

        assertThat(snapshot(legia)).isEqualTo(before);

        // Ola has no holding in this question, so the one the buy created is gone too.
        assertThat(jdbc.queryForObject("select count(*) from holding", Integer.class))
                .isEqualTo(holdingsBefore);
        MarketInvariants.assertHold(jdbc);
    }

    @Test
    @DisplayName("Control: without the failure the same buy does change all four")
    void successfulBuyChangesAll() {
        Long euro = SeedIds.question(jdbc, "quarter-finals");
        Map<String, Object> before = snapshot(euro);

        trading.buy(euro, ola, Outcome.YES, new BigDecimal("25"), null);

        Map<String, Object> after = snapshot(euro);
        assertThat(after.get("question")).isNotEqualTo(before.get("question"));
        assertThat(after.get("wallet")).isNotEqualTo(before.get("wallet"));
        assertThat((List<?>) after.get("holdings"))
                .hasSize(((List<?>) before.get("holdings")).size() + 1);
        assertThat((List<?>) after.get("trades"))
                .hasSize(((List<?>) before.get("trades")).size() + 1);
        MarketInvariants.assertHold(jdbc);
    }
}
