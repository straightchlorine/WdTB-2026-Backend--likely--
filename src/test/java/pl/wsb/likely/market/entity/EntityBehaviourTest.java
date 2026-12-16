package pl.wsb.likely.market.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pl.wsb.likely.account.domain.AccountRole;
import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.scoring.entity.ScoreResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Plain unit tests: no database, no Spring. */
class EntityBehaviourTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 1, 1, 12, 0);

    private final UserAccount account = new UserAccount("a@example.com", "A", AccountRole.USER);

    private Question question() {
        return new Question(
                account, "Title?", null, T0.plusDays(7), new BigDecimal("100.0000"), T0);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Test
    @DisplayName("A fresh market has zero shares at scale 4")
    void freshMarketIsZero() {
        LmsrState market = new LmsrState(bd("100.0000"));

        assertThat(market.getSharesYes()).isEqualTo(bd("0.0000"));
        assertThat(market.getSharesNo()).isEqualTo(bd("0.0000"));
    }

    @Test
    @DisplayName("Buying adds shares to one side only, exactly")
    void marketAddsToOneSide() {
        LmsrState market = new LmsrState(bd("100.0000"));

        market.add(Outcome.YES, bd("0.1"));
        market.add(Outcome.YES, bd("0.2"));
        market.add(Outcome.NO, bd("5"));

        assertThat(market.getSharesYes()).isEqualTo(bd("0.3000"));
        assertThat(market.getSharesNo()).isEqualTo(bd("5.0000"));
        assertThat(market.getLiquidityB()).isEqualTo(bd("100.0000"));
    }

    @Test
    @DisplayName("Shares must be positive and have at most 4 decimals")
    void marketRejectsBadShares() {
        LmsrState market = new LmsrState(bd("100.0000"));

        assertThatThrownBy(() -> market.add(Outcome.YES, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> market.add(Outcome.NO, bd("-1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> market.add(Outcome.NO, bd("0.00001")))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    @DisplayName("OPEN reads as CLOSED from the close time on; other statuses are unchanged")
    void effectiveStatus() {
        Question question = question();

        assertThat(question.effectiveStatus(T0.plusDays(7).minusNanos(1)))
                .isEqualTo(QuestionStatus.OPEN);
        assertThat(question.effectiveStatus(T0.plusDays(7))).isEqualTo(QuestionStatus.CLOSED);

        question.resolve();

        assertThat(question.effectiveStatus(T0)).isEqualTo(QuestionStatus.RESOLVED);
        assertThat(question.effectiveStatus(T0.plusYears(1))).isEqualTo(QuestionStatus.RESOLVED);
    }

    @Test
    @DisplayName("A buy moves the market of the question")
    void questionBuy() {
        Question question = question();

        question.buy(Outcome.NO, bd("12.5"));

        assertThat(question.getMarket().getSharesNo()).isEqualTo(bd("12.5000"));
        assertThat(question.getMarket().getSharesYes()).isEqualTo(bd("0.0000"));
    }

    @Test
    @DisplayName("A question is finished once: resolved or cancelled, never both")
    void finishOnlyOnce() {
        Question resolved = question();
        Question cancelled = question();

        resolved.resolve();
        cancelled.cancel();

        assertThat(resolved.getStatus()).isEqualTo(QuestionStatus.RESOLVED);
        assertThat(cancelled.getStatus()).isEqualTo(QuestionStatus.CANCELLED);
        assertThatThrownBy(resolved::cancel).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(cancelled::resolve).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(resolved::resolve).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("A question needs b > 0 and a close time after creation")
    void questionInvariants() {
        assertThatThrownBy(
                        () -> new Question(account, "T", null, T0.plusDays(1), BigDecimal.ZERO, T0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Question(account, "T", null, T0, bd("100.0000"), T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A wallet debits and credits, and never goes below zero")
    void walletMovesPoints() {
        Wallet wallet = new Wallet(account, T0);

        wallet.debit(bd("400.5"));
        wallet.credit(bd("20"));

        assertThat(wallet.getBalance()).isEqualByComparingTo("619.5");
        assertThatThrownBy(() -> wallet.debit(bd("619.5001")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(wallet.getBalance()).isEqualByComparingTo("619.5");

        wallet.debit(bd("619.5"));

        assertThat(wallet.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Wallet amounts must be positive")
    void walletRejectsNonPositive() {
        Wallet wallet = new Wallet(account, T0);

        assertThatThrownBy(() -> wallet.debit(BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> wallet.credit(bd("-1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A holding adds shares per side and knows its net position")
    void holdingPosition() {
        Holding holding = new Holding(new Wallet(account, T0), question());

        assertThat(holding.hasNetPosition()).isFalse();
        assertThat(holding.getPayout()).isNull();

        holding.add(Outcome.YES, bd("10"));
        holding.add(Outcome.YES, bd("5.5"));

        assertThat(holding.getSharesYes()).isEqualTo(bd("15.5000"));
        assertThat(holding.hasNetPosition()).isTrue();
        assertThat(holding.isNetYes()).isTrue();

        holding.add(Outcome.NO, bd("15.5"));

        assertThat(holding.hasNetPosition()).isFalse();

        holding.add(Outcome.NO, bd("1"));

        assertThat(holding.hasNetPosition()).isTrue();
        assertThat(holding.isNetYes()).isFalse();
    }

    @Test
    @DisplayName("A holding is settled once and with a non-negative payout")
    void holdingSettlesOnce() {
        Holding holding = new Holding(new Wallet(account, T0), question());

        assertThatThrownBy(() -> holding.settle(bd("-0.0001")))
                .isInstanceOf(IllegalArgumentException.class);

        holding.settle(bd("0"));

        assertThat(holding.getPayout()).isEqualByComparingTo("0");
        assertThatThrownBy(() -> holding.settle(bd("1"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("A trade keeps what ck_trade requires")
    void tradeInvariants() {
        Question question = question();
        Wallet wallet = new Wallet(account, T0);

        Trade ok = trade(question, wallet, "0.01", "0.0001", "1");
        assertThat(ok.getAmount()).isEqualByComparingTo("0.0001");

        assertThatThrownBy(() -> trade(question, wallet, "0.0099", "0.0001", "0.5"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trade(question, wallet, "10", "0", "0.5"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trade(question, wallet, "10", "10.0001", "0.5"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trade(question, wallet, "10", "5", "1.000001"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> trade(question, wallet, "10", "5", "-0.1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private Trade trade(Question q, Wallet w, String shares, String amount, String price) {
        return new Trade(q, w, Outcome.YES, bd(shares), bd(amount), bd(price), T0);
    }

    @Test
    @DisplayName("A score keeps forecast and Brier between 0 and 1")
    void scoreInvariants() {
        Question question = question();

        assertThat(new ScoreResult(account, question, bd("1"), bd("0")).getBrier())
                .isEqualByComparingTo("0");
        assertThatThrownBy(() -> new ScoreResult(account, question, bd("1.1"), bd("0.5")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScoreResult(account, question, bd("0.5"), bd("-0.1")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
