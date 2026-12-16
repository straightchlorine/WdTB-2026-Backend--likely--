package pl.wsb.likely.market.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One buy trade. Trades are only appended and never changed.
 *
 * <p>The order of trades is given by {@code id}, not {@code createdAt}. Two trades can have the
 * same time, but the id always grows.
 *
 * <p>A player's "last trade" is the one with the highest id. The caller sets the time, as in {@link
 * Question}.
 */
@Entity
@Table(name = "trade")
// The constructor validates the same rules. The CHECK also stops writes that skip it, such as
// data.sql or manual SQL.
// amount <= shares because a share pays at most 1 point, so it cannot cost more.
@Check(
        name = "ck_trade",
        constraints =
                "shares >= 0.01 and amount > 0 and amount <= shares and price_after between 0 and"
                        + " 1")
public class Trade {

    private static final BigDecimal MIN_SHARES = new BigDecimal("0.01");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Owning side of the 1:N relation question -> trades.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id")
    private Question question;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id")
    private Wallet wallet;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, length = 3)
    private Outcome side;

    @Column(name = "shares", nullable = false, precision = 19, scale = 4)
    private BigDecimal shares;

    // Cost is calculated once, at buy time.
    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    // YES price after this trade.
    // The price before is price_after of the previous trade (or 0.5 at the start),
    // so it's not stored.
    // The forecast for the Brier score comes from this column.
    @Column(name = "price_after", nullable = false, precision = 9, scale = 6)
    private BigDecimal priceAfter;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected Trade() {}

    public Trade(
            Question question,
            Wallet wallet,
            Outcome side,
            BigDecimal shares,
            BigDecimal amount,
            BigDecimal priceAfter,
            LocalDateTime createdAt) {
        if (shares.compareTo(MIN_SHARES) < 0
                || amount.signum() <= 0
                || amount.compareTo(shares) > 0
                || priceAfter.signum() < 0
                || priceAfter.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("trade violates ck_trade");
        }

        this.question = question;
        this.wallet = wallet;
        this.side = side;
        this.shares = shares;
        this.amount = amount;
        this.priceAfter = priceAfter;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Question getQuestion() {
        return question;
    }

    public Wallet getWallet() {
        return wallet;
    }

    public Outcome getSide() {
        return side;
    }

    public BigDecimal getShares() {
        return shares;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getPriceAfter() {
        return priceAfter;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
