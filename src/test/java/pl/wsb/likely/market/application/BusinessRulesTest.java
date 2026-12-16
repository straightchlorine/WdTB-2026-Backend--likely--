package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.MutableClock;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.QuoteView;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.TradeResultView;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Checks that trading, resolving and creating a question refuse what the rules forbid. */
@ServiceTest
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:business-rules;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@Transactional
class BusinessRulesTest {

    private static final BigDecimal TWENTY_FIVE = new BigDecimal("25");

    @Autowired private TradingService trading;
    @Autowired private ResolutionService resolution;
    @Autowired private QuestionService questions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;

    private Long legia;
    private Long euro;
    private Long gta;
    private CurrentUser ola;
    private CurrentUser piotr;
    private CurrentUser firma;
    private CurrentUser admin;

    @BeforeEach
    void setUp() {
        clock.reset();
        legia = SeedIds.question(jdbc, "legia");
        euro = SeedIds.question(jdbc, "quarter-finals");
        gta = SeedIds.question(jdbc, "gta vi");
        ola = new CurrentUser(SeedIds.account(jdbc, "ola@"), false);
        piotr = new CurrentUser(SeedIds.account(jdbc, "piotr.lis@"), false);
        firma = new CurrentUser(SeedIds.account(jdbc, "firma@"), false);
        admin = new CurrentUser(SeedIds.account(jdbc, "admin@"), true);
    }

    private static void assertRefused(Executable call, ErrorCode code) {
        assertThatThrownBy(call::execute)
                .isInstanceOfSatisfying(
                        DomainException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private BigDecimal balanceOf(CurrentUser user) {
        return jdbc.queryForObject(
                "select balance from wallet where account_id = ?", BigDecimal.class, user.id());
    }

    @Test
    @DisplayName("A question stored as CLOSED refuses trades, quotes and ladders")
    void closedQuestionRefusesTrading() {
        assertRefused(
                () -> trading.buy(gta, ola, Outcome.YES, TWENTY_FIVE, null),
                ErrorCode.QUESTION_NOT_OPEN);
        assertRefused(
                () -> trading.quote(gta, Optional.empty(), Outcome.YES, TWENTY_FIVE),
                ErrorCode.QUESTION_NOT_OPEN);
        assertRefused(() -> trading.ladder(gta, Optional.empty()), ErrorCode.QUESTION_NOT_OPEN);
    }

    @Test
    @DisplayName("An OPEN question whose close time has passed is CLOSED for trading")
    void passedCloseTimeRefusesTrading() {
        assertThat(trading.quote(euro, Optional.empty(), Outcome.YES, TWENTY_FIVE)).isNotNull();

        clock.advance(Duration.ofDays(6));

        assertRefused(
                () -> trading.buy(euro, ola, Outcome.YES, TWENTY_FIVE, null),
                ErrorCode.QUESTION_NOT_OPEN);
    }

    @Test
    @DisplayName("Resolved and cancelled questions refuse trades")
    void finishedQuestionRefusesTrading() {
        Long resolved = SeedIds.question(jdbc, "czechia");
        Long cancelled = SeedIds.question(jdbc, "netflix");

        assertRefused(
                () -> trading.buy(resolved, ola, Outcome.NO, TWENTY_FIVE, null),
                ErrorCode.QUESTION_NOT_OPEN);
        assertRefused(
                () -> trading.buy(cancelled, ola, Outcome.NO, TWENTY_FIVE, null),
                ErrorCode.QUESTION_NOT_OPEN);
    }

    @Test
    @DisplayName("A cost above the balance is refused and the quote reports canAfford false")
    void insufficientBalance() {
        jdbc.update("update wallet set balance = 5.0000 where account_id = ?", ola.id());

        assertThatThrownBy(() -> trading.buy(legia, ola, Outcome.YES, TWENTY_FIVE, null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> {
                            assertThat(e.getCode()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
                            assertThat(e.getMessage())
                                    .isEqualTo("Cost 12.0321 is more than the balance 5.0000.");
                        });

        QuoteView quote = trading.quote(legia, Optional.of(ola), Outcome.YES, TWENTY_FIVE);

        assertThat(quote.canAfford()).isFalse();
        assertThat(quote.balanceAfter()).isEqualByComparingTo("-7.0321");
    }

    @Test
    @DisplayName("A cost that is exactly the balance is accepted and leaves zero")
    void exactBalanceIsEnough() {
        jdbc.update("update wallet set balance = 12.0321 where account_id = ?", ola.id());

        TradeResultView result = trading.buy(legia, ola, Outcome.YES, TWENTY_FIVE, null);

        assertThat(result.balanceAfter()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("maxCost below the cost is PRICE_MOVED, equal to the cost is accepted")
    void maxCostGuard() {
        BigDecimal before = balanceOf(ola);

        assertThatThrownBy(
                        () ->
                                trading.buy(
                                        legia,
                                        ola,
                                        Outcome.YES,
                                        TWENTY_FIVE,
                                        new BigDecimal("12.0320")))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> {
                            assertThat(e.getCode()).isEqualTo(ErrorCode.PRICE_MOVED);
                            assertThat(e.getMessage())
                                    .isEqualTo("Cost 12.0321 is more than your limit 12.0320.");
                        });
        assertThat(balanceOf(ola)).isEqualByComparingTo(before);

        TradeResultView result =
                trading.buy(legia, ola, Outcome.YES, TWENTY_FIVE, new BigDecimal("12.0321"));

        assertThat(result.trade().amount()).isEqualByComparingTo("12.0321");
    }

    @ParameterizedTest(name = "shares {0} are refused")
    @ValueSource(strings = {"0", "-1", "0.009", "0.005", "1000.01", "1.005", "5000"})
    void sharesOutOfBounds(String shares) {
        BigDecimal value = new BigDecimal(shares);

        assertRefused(
                () -> trading.buy(legia, ola, Outcome.YES, value, null), ErrorCode.VALIDATION);
        assertRefused(
                () -> trading.quote(legia, Optional.empty(), Outcome.YES, value),
                ErrorCode.VALIDATION);
    }

    @ParameterizedTest(name = "shares {0} are quoted")
    @ValueSource(strings = {"0.01", "1", "1.5", "1.50", "1.55", "999.99", "1000", "1000.00"})
    void sharesInBounds(String shares) {
        QuoteView quote =
                trading.quote(legia, Optional.empty(), Outcome.NO, new BigDecimal(shares));

        assertThat(quote.shares()).isEqualByComparingTo(shares);
        assertThat(quote.shares().scale()).isEqualTo(4);
        assertThat(quote.cost()).isPositive();
    }

    @Test
    @DisplayName("The smallest buy, 0.01 shares, is stored with a positive cost")
    void smallestBuy() {
        TradeResultView result = trading.buy(legia, ola, Outcome.YES, new BigDecimal("0.01"), null);

        assertThat(result.trade().shares()).isEqualByComparingTo("0.01");
        assertThat(result.trade().amount()).isPositive();
        assertThat(result.trade().amount()).isLessThanOrEqualTo(new BigDecimal("0.01"));
    }

    @Test
    @DisplayName("The ladder is eight rows and each row is what a quote returns")
    void ladderRowsEqualQuotes() {
        var rows = trading.ladder(legia, Optional.of(ola));

        assertThat(rows).hasSize(8);
        assertThat(rows)
                .extracting(r -> r.side() + " " + r.shares().toBigInteger())
                .containsExactly(
                        "YES 100", "YES 50", "YES 25", "YES 10", "NO 10", "NO 25", "NO 50",
                        "NO 100");

        for (QuoteView row : rows) {
            assertThat(
                            trading.quote(
                                    legia,
                                    Optional.of(ola),
                                    Outcome.valueOf(row.side()),
                                    row.shares()))
                    .isEqualTo(row);
        }

        assertThat(rows.get(0).cost()).isEqualByComparingTo("57.2962");
        assertThat(rows.get(7).probabilityAfter()).isEqualByComparingTo("0.231475");
    }

    @Test
    @DisplayName("An anonymous quote has no affordability fields")
    void anonymousQuote() {
        QuoteView quote = trading.quote(legia, Optional.empty(), Outcome.YES, TWENTY_FIVE);

        assertThat(quote.canAfford()).isNull();
        assertThat(quote.balanceAfter()).isNull();
    }

    @Test
    @DisplayName("A caller without an account row cannot buy")
    void unknownAccount() {
        assertRefused(
                () ->
                        trading.buy(
                                legia,
                                new CurrentUser(987654L, false),
                                Outcome.YES,
                                TWENTY_FIVE,
                                null),
                ErrorCode.UNAUTHENTICATED);
    }

    @Test
    @DisplayName("YES and NO before the close time are NOT_CLOSED, CANCEL is allowed")
    void resolveBeforeClose() {
        assertRefused(
                () -> resolution.resolve(euro, firma, ResolutionChoice.YES, null),
                ErrorCode.NOT_CLOSED);
        assertRefused(
                () -> resolution.resolve(euro, firma, ResolutionChoice.NO, null),
                ErrorCode.NOT_CLOSED);

        assertThat(resolution.resolve(euro, firma, ResolutionChoice.CANCEL, null).status())
                .isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("A second resolution is ALREADY_FINISHED, also for a seeded one")
    void resolveTwice() {
        assertThat(resolution.resolve(gta, firma, ResolutionChoice.NO, "Release calendar").status())
                .isEqualTo("RESOLVED");

        assertRefused(
                () -> resolution.resolve(gta, firma, ResolutionChoice.YES, null),
                ErrorCode.ALREADY_FINISHED);
        assertRefused(
                () -> resolution.resolve(gta, admin, ResolutionChoice.CANCEL, null),
                ErrorCode.ALREADY_FINISHED);
        assertRefused(
                () ->
                        resolution.resolve(
                                SeedIds.question(jdbc, "czechia"),
                                firma,
                                ResolutionChoice.YES,
                                null),
                ErrorCode.ALREADY_FINISHED);
        assertRefused(
                () ->
                        resolution.resolve(
                                SeedIds.question(jdbc, "netflix"),
                                firma,
                                ResolutionChoice.CANCEL,
                                null),
                ErrorCode.ALREADY_FINISHED);
    }

    @Test
    @DisplayName("Only the creator or an admin may resolve; the check comes before the status")
    void notCreatorAndNotAdmin() {
        assertRefused(
                () -> resolution.resolve(gta, ola, ResolutionChoice.YES, null),
                ErrorCode.FORBIDDEN);
        assertRefused(
                () -> resolution.resolve(euro, piotr, ResolutionChoice.CANCEL, null),
                ErrorCode.FORBIDDEN);
        assertRefused(
                () ->
                        resolution.resolve(
                                SeedIds.question(jdbc, "czechia"), ola, ResolutionChoice.YES, null),
                ErrorCode.FORBIDDEN);

        assertThat(resolution.resolve(gta, admin, ResolutionChoice.YES, null).status())
                .isEqualTo("RESOLVED");
    }

    @Test
    @DisplayName("The creator cannot trade, and an admin who traded cannot pick the outcome")
    void noBetOnYourOwnCall() {
        assertRefused(
                () -> trading.buy(euro, firma, Outcome.YES, TWENTY_FIVE, null),
                ErrorCode.CREATOR_CANNOT_TRADE);

        trading.buy(euro, admin, Outcome.YES, TWENTY_FIVE, null);
        clock.advance(Duration.ofDays(30));

        assertRefused(
                () -> resolution.resolve(euro, admin, ResolutionChoice.YES, null),
                ErrorCode.FORBIDDEN);
        assertThat(resolution.resolve(euro, admin, ResolutionChoice.CANCEL, null).status())
                .isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("A refused resolution changes nothing")
    void refusedResolutionChangesNothing() {
        String before =
                jdbc.queryForObject("select status from question where id = ?", String.class, euro);

        assertRefused(
                () -> resolution.resolve(euro, ola, ResolutionChoice.CANCEL, null),
                ErrorCode.FORBIDDEN);
        assertRefused(
                () -> resolution.resolve(euro, firma, ResolutionChoice.YES, null),
                ErrorCode.NOT_CLOSED);

        assertThat(
                        jdbc.queryForObject(
                                "select status from question where id = ?", String.class, euro))
                .isEqualTo(before);
    }

    @Test
    @DisplayName("A blank source is stored as null and a source is trimmed")
    void sourceIsCleaned() {
        assertThat(resolution.resolve(gta, firma, ResolutionChoice.YES, "   ").source()).isNull();
    }

    @Test
    @DisplayName("Every question use case answers NOT_FOUND for an unknown id")
    void unknownQuestion() {
        Long missing = 987654L;

        assertRefused(
                () -> trading.buy(missing, ola, Outcome.YES, TWENTY_FIVE, null),
                ErrorCode.NOT_FOUND);
        assertRefused(
                () -> trading.quote(missing, Optional.empty(), Outcome.YES, TWENTY_FIVE),
                ErrorCode.NOT_FOUND);
        assertRefused(() -> trading.ladder(missing, Optional.empty()), ErrorCode.NOT_FOUND);
        assertRefused(() -> questions.detail(missing, Optional.empty()), ErrorCode.NOT_FOUND);
        assertRefused(() -> questions.history(missing), ErrorCode.NOT_FOUND);

        // Ola is neither creator nor admin, so NOT_FOUND shows the lookup comes first.
        assertRefused(
                () -> resolution.resolve(missing, ola, ResolutionChoice.CANCEL, null),
                ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("A question that closes in the past or now is refused")
    void createInThePast() {
        Instant now = clock.instant();

        assertRefused(
                () -> questions.create(piotr, "Title", null, now.minusSeconds(60), null),
                ErrorCode.VALIDATION);
        assertRefused(
                () -> questions.create(piotr, "Title", null, now, null), ErrorCode.VALIDATION);
    }
}
