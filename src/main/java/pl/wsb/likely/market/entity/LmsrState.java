package pl.wsb.likely.market.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Market state of a single question: the liquidity {@code liquidityB} and the total shares sold on
 * each side.
 *
 * <p>The price is not stored - it follows from these three numbers. The columns live in the {@code
 * question} table.
 *
 * <p>The state is embedded, not a separate entity. It does not exist without its question, so a
 * separate table would only add a foreign key and a join on every read.
 */
@Embeddable
public class LmsrState {

    private static final BigDecimal ZERO_SHARES = new BigDecimal("0.0000");

    // Never changes after creation. A different b during play would change past prices.
    @Column(name = "liquidity_b", nullable = false, precision = 19, scale = 4)
    private BigDecimal liquidityB;

    @Column(name = "shares_yes", nullable = false, precision = 19, scale = 4)
    private BigDecimal sharesYes;

    @Column(name = "shares_no", nullable = false, precision = 19, scale = 4)
    private BigDecimal sharesNo;

    protected LmsrState() {}

    /** A fresh market: nobody has bought anything yet. */
    public LmsrState(BigDecimal liquidityB) {
        this.liquidityB = liquidityB;
        this.sharesYes = ZERO_SHARES;
        this.sharesNo = ZERO_SHARES;
    }

    /** Adds bought shares to one side. It throws if the total would need more than 4 decimals. */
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

    public BigDecimal getLiquidityB() {
        return liquidityB;
    }

    public BigDecimal getSharesYes() {
        return sharesYes;
    }

    public BigDecimal getSharesNo() {
        return sharesNo;
    }
}
