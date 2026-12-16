package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import pl.wsb.likely.MarketInvariants;
import pl.wsb.likely.MutableClock;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.QuestionDetailView;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.ResolutionView;
import pl.wsb.likely.market.api.TradeResultView;
import pl.wsb.likely.market.entity.LmsrState;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.scoring.api.RankingRowView;
import pl.wsb.likely.scoring.application.ScoringService;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The whole life of a question on the seed data, with real commits on a private in-memory database
 * that no other test reads.
 */
@ServiceTest
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:trading-flow;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class TradingFlowTest {

    @Autowired private TradingService trading;
    @Autowired private ResolutionService resolution;
    @Autowired private QuestionService questions;
    @Autowired private ScoringService scoring;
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
    @DisplayName("Buys move the market, a resolution pays winners and scores every net position")
    void buyThenResolve() {
        Long legia = SeedIds.question(jdbc, "legia");
        Long olaWallet = SeedIds.wallet(jdbc, "ola@");
        BigDecimal olaBefore = balance(olaWallet);
        long versionBefore =
                jdbc.queryForObject("select version from question where id = ?", Long.class, legia);

        // Seed state of the question: 10 YES, 30 NO, b = 100.
        LmsrState expectedMarket = new LmsrState(new BigDecimal("100.0000"));
        expectedMarket.add(Outcome.YES, new BigDecimal("10"));
        expectedMarket.add(Outcome.NO, new BigDecimal("30"));

        // Computed by hand from the LMSR cost function: 25 YES from this state cost 12.0321.
        Lmsr.Quote first = Lmsr.quote(expectedMarket, Outcome.YES, new BigDecimal("25"));
        assertThat(first.cost()).isEqualByComparingTo("12.0321");
        TradeResultView olaBuy = trading.buy(legia, ola, Outcome.YES, new BigDecimal("25"), null);
        expectedMarket.add(Outcome.YES, new BigDecimal("25"));

        assertThat(olaBuy.trade().amount()).isEqualTo(first.cost());
        assertThat(olaBuy.trade().priceAfter()).isEqualTo(first.probabilityAfter());
        assertThat(olaBuy.probabilityBefore()).isEqualByComparingTo("0.450166");
        assertThat(olaBuy.balanceAfter()).isEqualByComparingTo(olaBefore.subtract(first.cost()));
        assertThat(olaBuy.position().sharesYes()).isEqualByComparingTo("25");
        assertThat(olaBuy.position().costBasis()).isEqualByComparingTo("12.0321");
        assertThat(olaBuy.position().payout()).isNull();

        Map<String, Object> tradeRow =
                jdbc.queryForMap("select * from trade where id = ?", olaBuy.trade().id());
        assertThat((BigDecimal) tradeRow.get("amount")).isEqualByComparingTo(first.cost());
        assertThat((BigDecimal) tradeRow.get("price_after"))
                .isEqualByComparingTo(first.probabilityAfter());
        assertThat((BigDecimal) tradeRow.get("shares")).isEqualByComparingTo("25");
        assertThat(tradeRow.get("side")).isEqualTo("YES");
        assertThat(balance(olaWallet)).isEqualByComparingTo(olaBefore.subtract(first.cost()));
        assertThat(
                        jdbc.queryForObject(
                                "select shares_yes from holding where wallet_id = ? and question_id = ?",
                                BigDecimal.class,
                                olaWallet,
                                legia))
                .isEqualByComparingTo("25");
        assertThat(
                        jdbc.queryForObject(
                                "select version from question where id = ?", Long.class, legia))
                .isGreaterThan(versionBefore);

        // A player with a holding adds to it instead of creating a second one.
        Lmsr.Quote second = Lmsr.quote(expectedMarket, Outcome.YES, new BigDecimal("5"));
        TradeResultView piotrBuy =
                trading.buy(legia, piotr, Outcome.YES, new BigDecimal("5"), second.cost());
        expectedMarket.add(Outcome.YES, new BigDecimal("5"));

        assertThat(piotrBuy.trade().amount()).isEqualTo(second.cost());
        assertThat(piotrBuy.position().sharesYes()).isEqualByComparingTo("15");
        assertThat(piotrBuy.position().costBasis())
                .isEqualByComparingTo(new BigDecimal("5.1250").add(second.cost()));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from holding where question_id = ?",
                                Integer.class,
                                legia))
                .isEqualTo(3);

        Lmsr.Quote third = Lmsr.quote(expectedMarket, Outcome.NO, new BigDecimal("40"));
        trading.buy(legia, jakub, Outcome.NO, new BigDecimal("40"), null);
        expectedMarket.add(Outcome.NO, new BigDecimal("40"));

        QuestionDetailView open = questions.detail(legia, Optional.of(firma));
        assertThat(open.status()).isEqualTo("OPEN");
        assertThat(open.sharesYes()).isEqualByComparingTo("40");
        assertThat(open.sharesNo()).isEqualByComparingTo("70");
        assertThat(open.probabilityYes()).isEqualTo(Lmsr.probabilityYes(expectedMarket));
        assertThat(open.probabilityYes()).isEqualTo(third.probabilityAfter());
        assertThat(open.tradeCount()).isEqualTo(5);
        assertThat(open.canResolve()).isTrue();
        MarketInvariants.assertHold(jdbc);

        // The question closes on its own with time: effective CLOSED, trading refused.
        clock.advance(Duration.ofDays(31));
        assertThat(questions.detail(legia, Optional.empty()).status()).isEqualTo("CLOSED");
        assertThatThrownBy(() -> trading.buy(legia, ola, Outcome.YES, new BigDecimal("1"), null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.QUESTION_NOT_OPEN));

        Map<Long, BigDecimal> balancesBefore = balances();
        ResolutionView resolved =
                resolution.resolve(legia, firma, ResolutionChoice.YES, " Official table ");

        // Payout 1 point per winning share: Piotr 10 + 5, Ola 25, Jakub (NO) nothing.
        assertThat(resolved.status()).isEqualTo("RESOLVED");
        assertThat(resolved.outcome()).isEqualTo("YES");
        assertThat(resolved.source()).isEqualTo("Official table");
        assertThat(resolved.holdersPaid()).isEqualTo(2);
        assertThat(resolved.totalPaid()).isEqualByComparingTo("40");
        assertThat(resolved.scoredParticipants()).isEqualTo(3);

        assertThat(payout(legia, "piotr.lis@")).isEqualByComparingTo("15");
        assertThat(payout(legia, "ola@")).isEqualByComparingTo("25");
        assertThat(payout(legia, "jakub.kucharski@")).isEqualByComparingTo("0");
        assertThat(balance(olaWallet))
                .isEqualByComparingTo(balancesBefore.get(olaWallet).add(new BigDecimal("25")));
        assertThat(
                        jdbc.queryForObject(
                                "select status from question where id = ?", String.class, legia))
                .isEqualTo("RESOLVED");
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from resolution where question_id = ?",
                                Integer.class,
                                legia))
                .isEqualTo(1);
        MarketInvariants.assertHold(jdbc);

        // Scores: the last price of each player, kept on the side of their net position.
        List<Map<String, Object>> scores =
                jdbc.queryForList(
                        """
                        select a.email, s.forecast, s.brier from score_result s
                        join user_account a on a.id = s.account_id
                        where s.question_id = ? order by a.email
                        """,
                        legia);

        assertThat(scores).hasSize(3);

        for (Map<String, Object> row : scores) {
            String email = (String) row.get("email");
            BigDecimal lastPrice = lastPrice(legia, email);
            boolean netYes = !email.startsWith("jakub");
            BigDecimal forecast =
                    netYes
                            ? lastPrice.max(new BigDecimal("0.5"))
                            : lastPrice.min(new BigDecimal("0.5"));
            BigDecimal outcome = BigDecimal.ONE;
            BigDecimal brier = forecast.subtract(outcome).pow(2).setScale(6, RoundingMode.HALF_UP);

            assertThat((BigDecimal) row.get("forecast")).as(email).isEqualByComparingTo(forecast);
            assertThat((BigDecimal) row.get("brier")).as(email).isEqualByComparingTo(brier);
        }

        // Jakub is net NO and the outcome is YES, so his forecast is the price after his last
        // trade.
        assertThat(lastPrice(legia, "jakub.kucharski@"))
                .isEqualByComparingTo(third.probabilityAfter());

        // The ranking sees the new scores: three questions each, mean from the stored rows.
        List<RankingRowView> ranking = scoring.ranking(3, PageRequest.of(0, 10)).getContent();
        assertThat(ranking).hasSize(3);

        for (RankingRowView row : ranking) {
            BigDecimal sum =
                    jdbc.queryForObject(
                            "select sum(brier) from score_result where account_id = ?",
                            BigDecimal.class,
                            row.accountId());
            assertThat(row.meanBrier())
                    .isEqualTo(sum.divide(BigDecimal.valueOf(3), 6, RoundingMode.HALF_UP));
            assertThat(row.scoredQuestions()).isEqualTo(3);
        }

        assertThat(ranking).extracting(RankingRowView::rank).containsExactly(1, 2, 3);

        assertThatThrownBy(() -> resolution.resolve(legia, firma, ResolutionChoice.NO, null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.ALREADY_FINISHED));
    }

    @Test
    @DisplayName("Cancelling refunds exactly what each player spent and scores nobody")
    void cancelRefunds() {
        Long euro = SeedIds.question(jdbc, "quarter-finals");
        Long olaWallet = SeedIds.wallet(jdbc, "ola@");
        Long jakubWallet = SeedIds.wallet(jdbc, "jakub.kucharski@");
        BigDecimal olaBefore = balance(olaWallet);
        BigDecimal jakubBefore = balance(jakubWallet);
        int scoresBefore = jdbc.queryForObject("select count(*) from score_result", Integer.class);

        TradeResultView a = trading.buy(euro, ola, Outcome.YES, new BigDecimal("10"), null);
        TradeResultView b = trading.buy(euro, jakub, Outcome.NO, new BigDecimal("20"), null);
        TradeResultView c = trading.buy(euro, ola, Outcome.NO, new BigDecimal("5"), null);
        BigDecimal olaSpent = a.trade().amount().add(c.trade().amount());

        assertThat(balance(olaWallet)).isEqualByComparingTo(olaBefore.subtract(olaSpent));
        assertThat(c.position().costBasis()).isEqualByComparingTo(olaSpent);

        // An admin who is not the creator may cancel an open question.
        ResolutionView cancelled =
                resolution.resolve(euro, admin, ResolutionChoice.CANCEL, "ignored");

        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.outcome()).isNull();
        assertThat(cancelled.source()).isNull();
        assertThat(cancelled.resolvedAt()).isNull();
        assertThat(cancelled.holdersPaid()).isEqualTo(2);
        assertThat(cancelled.totalPaid()).isEqualByComparingTo(olaSpent.add(b.trade().amount()));
        assertThat(cancelled.scoredParticipants()).isZero();

        assertThat(balance(olaWallet)).isEqualByComparingTo(olaBefore);
        assertThat(balance(jakubWallet)).isEqualByComparingTo(jakubBefore);
        assertThat(payout(euro, "ola@")).isEqualByComparingTo(olaSpent);
        assertThat(payout(euro, "jakub.kucharski@")).isEqualByComparingTo(b.trade().amount());
        assertThat(
                        jdbc.queryForObject(
                                "select status from question where id = ?", String.class, euro))
                .isEqualTo("CANCELLED");
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from resolution where question_id = ?",
                                Integer.class,
                                euro))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from score_result", Integer.class))
                .isEqualTo(scoresBefore);
        MarketInvariants.assertHold(jdbc);

        assertThatThrownBy(() -> trading.buy(euro, ola, Outcome.YES, new BigDecimal("1"), null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.QUESTION_NOT_OPEN));
        assertThatThrownBy(() -> resolution.resolve(euro, admin, ResolutionChoice.CANCEL, null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.ALREADY_FINISHED));
    }

    private BigDecimal balance(Long walletId) {
        return jdbc.queryForObject(
                "select balance from wallet where id = ?", BigDecimal.class, walletId);
    }

    private Map<Long, BigDecimal> balances() {
        return jdbc.queryForList("select id, balance from wallet").stream()
                .collect(
                        Collectors.toMap(
                                r -> ((Number) r.get("id")).longValue(),
                                r -> (BigDecimal) r.get("balance")));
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
