package pl.wsb.likely.market.application;

import pl.wsb.likely.market.entity.LmsrState;
import pl.wsb.likely.market.entity.Outcome;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Logarithmic market scoring rule: the price and the cost of a buy.
 *
 * <p>The maths runs in {@code double}. Results are rounded the way {@code data.sql} was built;
 * {@code SeedConsistencyTest} replays every seed trade and compares it to the last digit.
 */
public final class Lmsr {

    /** The smallest amount a trade may cost (the database requires {@code amount > 0}). */
    static final BigDecimal MIN_COST = new BigDecimal("0.0001");

    private Lmsr() {}

    /** The result of a buy: what it costs and the YES price around it. */
    public record Quote(
            BigDecimal cost, BigDecimal probabilityBefore, BigDecimal probabilityAfter) {}

    /** YES price as a probability, scale 6. */
    public static BigDecimal probabilityYes(LmsrState state) {
        return round6(priceYes(b(state), yes(state), no(state)));
    }

    /** Prices a buy of {@code shares} on {@code side}; the state is not changed. */
    public static Quote quote(LmsrState state, Outcome side, BigDecimal shares) {
        double b = b(state);
        double yesBefore = yes(state);
        double noBefore = no(state);
        double yesAfter =
                side == Outcome.YES ? state.getSharesYes().add(shares).doubleValue() : yesBefore;
        double noAfter =
                side == Outcome.NO ? state.getSharesNo().add(shares).doubleValue() : noBefore;

        double raw = cost(b, yesAfter, noAfter) - cost(b, yesBefore, noBefore);
        // A share pays at most 1 point, so the cost is capped at one point per share.
        BigDecimal cost =
                BigDecimal.valueOf(raw).setScale(4, RoundingMode.CEILING).min(shares.setScale(4));
        if (cost.signum() <= 0) {
            cost = MIN_COST;
        }

        return new Quote(
                cost,
                round6(priceYes(b, yesBefore, noBefore)),
                round6(priceYes(b, yesAfter, noAfter)));
    }

    // C(q) = b * ln(exp(qYes/b) + exp(qNo/b)); the maximum is factored out so exp cannot overflow.
    private static double cost(double b, double yes, double no) {
        double a = yes / b;
        double c = no / b;
        double m = Math.max(a, c);
        return b * (m + Math.log(Math.exp(a - m) + Math.exp(c - m)));
    }

    private static double priceYes(double b, double yes, double no) {
        return 1 / (1 + Math.exp((no - yes) / b));
    }

    private static BigDecimal round6(double price) {
        return BigDecimal.valueOf(price).setScale(6, RoundingMode.HALF_UP);
    }

    private static double b(LmsrState state) {
        return state.getLiquidityB().doubleValue();
    }

    private static double yes(LmsrState state) {
        return state.getSharesYes().doubleValue();
    }

    private static double no(LmsrState state) {
        return state.getSharesNo().doubleValue();
    }
}
