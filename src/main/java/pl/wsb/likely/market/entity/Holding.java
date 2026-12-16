package pl.wsb.likely.market.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * A player's position in one question. It joins wallet and question (N:M).
 *
 * <p>An entity is used instead of {@code @ManyToMany}, since the pair has its own data: the shares
 * held on each side and the payout.
 *
 * <p>A single wallet and question pair is one row.
 *
 * <p>The shares (YES/NO) equal the sum of the player's {@code Trade}s in this question. Kept here
 * so settlement does not have to sum the whole history.
 */
@Entity
@Table(
        name = "holding",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_holding_wallet_question",
                        columnNames = {"wallet_id", "question_id"}))
@Check(name = "ck_holding", constraints = "shares_yes >= 0 and shares_no >= 0 and payout >= 0")
public class Holding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id")
    private Wallet wallet;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id")
    private Question question;

    @Column(name = "shares_yes", nullable = false, precision = 19, scale = 4)
    private BigDecimal sharesYes;

    @Column(name = "shares_no", nullable = false, precision = 19, scale = 4)
    private BigDecimal sharesNo;

    // null until the question is settled.
    // Then the amount paid to the wallet.
    // if RESOLVED: 1 point per share of the winning side (0 for the losing side).
    // if CANCELLED: refund of the player's sum(trade.amount) in this question.
    @Column(name = "payout", precision = 19, scale = 4)
    private BigDecimal payout;

    protected Holding() {}

    public Holding(Wallet wallet, Question question) {
        this.wallet = wallet;
        this.question = question;
        this.sharesYes = new BigDecimal("0.0000");
        this.sharesNo = new BigDecimal("0.0000");
    }

    public void add(Outcome side, BigDecimal shares) {
        if (shares.signum() <= 0) {
            throw new IllegalArgumentException("shares must be positive");
        }

        if (side == Outcome.YES) {
            sharesYes = sharesYes.add(shares).setScale(4, RoundingMode.UNNECESSARY);
        } else {
            sharesNo = sharesNo.add(shares).setScale(4, RoundingMode.UNNECESSARY);
        }
    }

    /** Records what the question paid out (or refunded) to this player. Only once. */
    public void settle(BigDecimal amount) {
        if (payout != null) {
            throw new IllegalStateException("holding is already settled");
        }
        if (amount.signum() < 0) {
            throw new IllegalArgumentException("payout cannot be negative");
        }

        payout = amount;
    }

    /** True when the player holds more shares on one side than on the other. */
    public boolean hasNetPosition() {
        return sharesYes.compareTo(sharesNo) != 0;
    }

    public boolean isNetYes() {
        return sharesYes.compareTo(sharesNo) > 0;
    }

    public Long getId() {
        return id;
    }

    public Wallet getWallet() {
        return wallet;
    }

    public Question getQuestion() {
        return question;
    }

    public BigDecimal getSharesYes() {
        return sharesYes;
    }

    public BigDecimal getSharesNo() {
        return sharesNo;
    }

    public BigDecimal getPayout() {
        return payout;
    }
}
