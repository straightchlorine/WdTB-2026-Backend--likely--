package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import pl.wsb.likely.MarketInvariants;
import pl.wsb.likely.MutableClock;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.ResolutionView;
import pl.wsb.likely.market.entity.Outcome;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A resolution to NO with real holdings, on a private database: the payout side, the player who
 * holds equal YES and NO, and the 0.5 clamp of the forecast on both sides.
 */
@ServiceTest
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:settlement-on-no;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class SettlementOnNoTest {

    private static final BigDecimal HALF = new BigDecimal("0.5");

    @Autowired private TradingService trading;
    @Autowired private ResolutionService resolution;
    @Autowired private QuestionService questions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;

    private CurrentUser ola;
    private CurrentUser piotr;
    private CurrentUser jakub;
    private CurrentUser firma;
    private CurrentUser admin;

    @BeforeEach
    void setUp() {
        clock.reset();
        ola = new CurrentUser(SeedIds.account(jdbc, "ola@"), false);
        piotr = new CurrentUser(SeedIds.account(jdbc, "piotr.lis@"), false);
        jakub = new CurrentUser(SeedIds.account(jdbc, "jakub.kucharski@"), false);
        firma = new CurrentUser(SeedIds.account(jdbc, "firma@"), false);
        admin = new CurrentUser(SeedIds.account(jdbc, "admin@"), true);
    }

    @Test
    @DisplayName("NO pays NO shares, a hedged holder is paid but not scored, forecasts are clamped")
    void resolveNo() {
        Long id =
                questions
                        .create(
                                firma,
                                "Settled on NO",
                                null,
                                clock.instant().plus(Duration.ofDays(10)),
                                new BigDecimal("100"))
                        .id();
        Map<String, BigDecimal> before = balances();

        // Ola ends net NO at a price above 0.5, Piotr net YES at a price below 0.5, so both clamp.
        trading.buy(id, admin, Outcome.YES, new BigDecimal("10"), null);
        trading.buy(id, ola, Outcome.NO, new BigDecimal("5"), null);
        trading.buy(id, admin, Outcome.NO, new BigDecimal("10"), null);
        trading.buy(id, jakub, Outcome.NO, new BigDecimal("80"), null);
        trading.buy(id, piotr, Outcome.YES, new BigDecimal("20"), null);

        assertThat(lastPrice(id, "ola@")).isGreaterThan(HALF);
        assertThat(lastPrice(id, "piotr.lis@")).isLessThan(HALF);
        assertThat(lastPrice(id, "jakub.kucharski@")).isLessThan(HALF);
        MarketInvariants.assertHold(jdbc);

        clock.advance(Duration.ofDays(11));
        ResolutionView resolved = resolution.resolve(id, firma, ResolutionChoice.NO, null);

        assertThat(resolved.outcome()).isEqualTo("NO");
        assertThat(resolved.holdersPaid()).isEqualTo(3);
        assertThat(resolved.totalPaid()).isEqualByComparingTo("95");
        assertThat(resolved.scoredParticipants()).isEqualTo(3);

        assertThat(payout(id, "ola@")).isEqualByComparingTo("5");
        assertThat(payout(id, "jakub.kucharski@")).isEqualByComparingTo("80");
        assertThat(payout(id, "piotr.lis@")).isEqualByComparingTo("0");
        assertThat(payout(id, "admin@")).isEqualByComparingTo("10");

        Map<String, BigDecimal> after = balances();
        assertThat(after.get("ola@").subtract(before.get("ola@")))
                .isEqualByComparingTo(new BigDecimal("5").subtract(spent(id, "ola@")));
        assertThat(after.get("piotr.lis@").subtract(before.get("piotr.lis@")))
                .isEqualByComparingTo(spent(id, "piotr.lis@").negate());
        assertThat(after.get("admin@").subtract(before.get("admin@")))
                .isEqualByComparingTo(new BigDecimal("10").subtract(spent(id, "admin@")));
        MarketInvariants.assertHold(jdbc);

        List<Map<String, Object>> scores =
                jdbc.queryForList(
                        """
                        select a.email, s.forecast, s.brier from score_result s
                        join user_account a on a.id = s.account_id
                        where s.question_id = ? order by a.email
                        """,
                        id);

        assertThat(scores).hasSize(3);
        assertThat(scores).noneMatch(r -> ((String) r.get("email")).startsWith("admin@"));

        for (Map<String, Object> row : scores) {
            String email = (String) row.get("email");
            BigDecimal forecast =
                    email.startsWith("jakub") ? lastPrice(id, "jakub.kucharski@") : HALF;
            BigDecimal brier = forecast.pow(2).setScale(6, RoundingMode.HALF_UP);

            assertThat((BigDecimal) row.get("forecast")).as(email).isEqualByComparingTo(forecast);
            assertThat((BigDecimal) row.get("brier")).as(email).isEqualByComparingTo(brier);
        }
    }

    private Map<String, BigDecimal> balances() {
        Map<String, BigDecimal> result = new HashMap<>();

        for (String prefix : List.of("ola@", "piotr.lis@", "jakub.kucharski@", "admin@")) {
            result.put(
                    prefix,
                    jdbc.queryForObject(
                            "select balance from wallet where id = ?",
                            BigDecimal.class,
                            SeedIds.wallet(jdbc, prefix)));
        }

        return result;
    }

    private BigDecimal spent(Long questionId, String emailPrefix) {
        return jdbc.queryForObject(
                """
                select coalesce(sum(t.amount), 0) from trade t
                join wallet w on w.id = t.wallet_id
                join user_account a on a.id = w.account_id
                where t.question_id = ? and a.email like ?
                """,
                BigDecimal.class,
                questionId,
                emailPrefix + "%");
    }

    private BigDecimal payout(Long questionId, String emailPrefix) {
        return jdbc.queryForObject(
                """
                select h.payout from holding h
                join wallet w on w.id = h.wallet_id
                join user_account a on a.id = w.account_id
                where h.question_id = ? and a.email like ?
                """,
                BigDecimal.class,
                questionId,
                emailPrefix + "%");
    }

    private BigDecimal lastPrice(Long questionId, String emailPrefix) {
        return jdbc.queryForObject(
                """
                select t.price_after from trade t
                join wallet w on w.id = t.wallet_id
                join user_account a on a.id = w.account_id
                where t.question_id = ? and a.email like ?
                order by t.id desc limit 1
                """,
                BigDecimal.class,
                questionId,
                emailPrefix + "%");
    }
}
