package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import pl.wsb.likely.market.entity.LmsrState;
import pl.wsb.likely.market.entity.Outcome;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/**
 * The expected numbers match the trades in data.sql. SeedConsistencyTest replays every seed trade
 * through this same class.
 */
class LmsrTest {

    private static LmsrState state(String b, String yes, String no) {
        LmsrState state = new LmsrState(new BigDecimal(b));
        if (new BigDecimal(yes).signum() > 0) {
            state.add(Outcome.YES, new BigDecimal(yes));
        }
        if (new BigDecimal(no).signum() > 0) {
            state.add(Outcome.NO, new BigDecimal(no));
        }

        return state;
    }

    private static LmsrState state(String yes, String no) {
        return state("100", yes, no);
    }

    @ParameterizedTest(name = "{0}/{1} + {3} {2} costs {4}, price {5} -> {6}")
    @CsvSource({
        "0, 0, YES, 10, 5.1250, 0.500000, 0.524979",
        "10, 0, NO, 30, 15.3743, 0.524979, 0.450166",
        "20, 10, YES, 15, 8.1543, 0.524979, 0.562177",
        "20, 15, NO, 12, 6.0300, 0.512497, 0.482507",
        // quotes on the seeded Legia question, which holds 10 YES and 30 NO shares
        "10, 30, YES, 100, 57.2962, 0.450166, 0.689974",
        "10, 30, YES, 50, 25.6217, 0.450166, 0.574443",
        "10, 30, YES, 25, 12.0321, 0.450166, 0.512497",
        "10, 30, YES, 10, 4.6258, 0.450166, 0.475021",
        "10, 30, NO, 10, 5.6217, 0.450166, 0.425557",
        "10, 30, NO, 25, 14.5111, 0.450166, 0.389361",
        "10, 30, NO, 50, 30.5048, 0.450166, 0.331812",
        "10, 30, NO, 100, 66.5144, 0.450166, 0.231475"
    })
    @DisplayName("Worked examples from the contract")
    void workedExamples(
            String yes,
            String no,
            Outcome side,
            String shares,
            String cost,
            String before,
            String after) {
        Lmsr.Quote quote = Lmsr.quote(state(yes, no), side, new BigDecimal(shares));

        assertThat(quote.cost()).isEqualTo(new BigDecimal(cost));
        assertThat(quote.probabilityBefore()).isEqualTo(new BigDecimal(before));
        assertThat(quote.probabilityAfter()).isEqualTo(new BigDecimal(after));
    }

    @Test
    @DisplayName("Quote does not change the state")
    void quoteLeavesStateAlone() {
        LmsrState state = state("10", "30");

        Lmsr.quote(state, Outcome.YES, new BigDecimal("25"));

        assertThat(state.getSharesYes()).isEqualByComparingTo("10");
        assertThat(state.getSharesNo()).isEqualByComparingTo("30");
    }

    @ParameterizedTest
    @CsvSource({"0", "7.5", "100", "12345"})
    @DisplayName("Equal shares on both sides give 0.5")
    void equalSharesGiveHalf(String q) {
        assertThat(Lmsr.probabilityYes(state(q, q))).isEqualTo(new BigDecimal("0.500000"));
    }

    static Stream<Arguments> states() {
        return Stream.of(
                arguments("0", "0"),
                arguments("10", "30"),
                arguments("250", "5"),
                arguments("5", "250"),
                arguments("0", "999.9999"));
    }

    @ParameterizedTest
    @MethodSource("states")
    @DisplayName("YES price + NO price = 1")
    void yesAndNoPricesSumToOne(String yes, String no) {
        // The NO price is the YES price of the mirrored market.
        BigDecimal yesPrice = Lmsr.probabilityYes(state(yes, no));
        BigDecimal noPrice = Lmsr.probabilityYes(state(no, yes));

        assertThat(yesPrice.add(noPrice).doubleValue()).isCloseTo(1.0, within(0.000001));
    }

    @ParameterizedTest
    @MethodSource("states")
    @DisplayName("Cost is above 0 and never above the number of shares")
    void costIsBetweenZeroAndShares(String yes, String no) {
        for (Outcome side : Outcome.values()) {
            for (String shares : List.of("0.01", "1", "10", "999.99", "1000")) {
                BigDecimal s = new BigDecimal(shares);

                BigDecimal cost = Lmsr.quote(state(yes, no), side, s).cost();

                assertThat(cost).isPositive().isLessThanOrEqualTo(s);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("states")
    @DisplayName("Buying more shares never costs less")
    void costGrowsWithShares(String yes, String no) {
        for (Outcome side : Outcome.values()) {
            BigDecimal previous = BigDecimal.ZERO;

            for (String shares : List.of("0.01", "0.5", "1", "5", "20", "100", "500", "1000")) {
                BigDecimal cost = Lmsr.quote(state(yes, no), side, new BigDecimal(shares)).cost();

                assertThat(cost).isGreaterThanOrEqualTo(previous);
                previous = cost;
            }
        }
    }

    @Test
    @DisplayName("Buying YES moves the price up, buying NO moves it down")
    void buyMovesPriceInItsDirection() {
        LmsrState state = state("10", "30");
        BigDecimal shares = new BigDecimal("10");

        assertThat(Lmsr.quote(state, Outcome.YES, shares).probabilityAfter())
                .isGreaterThan(Lmsr.probabilityYes(state));
        assertThat(Lmsr.quote(state, Outcome.NO, shares).probabilityAfter())
                .isLessThan(Lmsr.probabilityYes(state));
    }

    @Test
    @DisplayName("A huge q/b does not overflow")
    void hugeSharesDoNotOverflow() {
        // q/b = 100000, so a plain exp(q/b) would be infinite.
        LmsrState yesHeavy = state("10", "1000000", "0");
        LmsrState noHeavy = state("10", "0", "1000000");
        BigDecimal shares = new BigDecimal("1000");

        Lmsr.Quote buyYes = Lmsr.quote(yesHeavy, Outcome.YES, shares);
        Lmsr.Quote buyNo = Lmsr.quote(yesHeavy, Outcome.NO, shares);
        Lmsr.Quote mirrored = Lmsr.quote(noHeavy, Outcome.NO, shares);

        assertThat(Lmsr.probabilityYes(yesHeavy)).isEqualTo(new BigDecimal("1.000000"));
        assertThat(Lmsr.probabilityYes(noHeavy)).isEqualTo(new BigDecimal("0.000000"));
        // Buying YES costs about 1 per share. Buying NO costs next to nothing and hits the floor.
        assertThat(buyYes.cost()).isBetween(new BigDecimal("0.0001"), shares);
        assertThat(buyNo.cost()).isBetween(new BigDecimal("0.0001"), shares);
        assertThat(mirrored.cost()).isEqualTo(buyYes.cost());
        assertThat(buyYes.probabilityAfter()).isEqualTo(new BigDecimal("1.000000"));
    }

    @Test
    @DisplayName("A buy that rounds to zero costs 0.0001")
    void costNeverRoundsToZero() {
        LmsrState state = state("10", "1000", "0");

        Lmsr.Quote quote = Lmsr.quote(state, Outcome.NO, new BigDecimal("0.01"));

        assertThat(quote.cost()).isEqualTo(new BigDecimal("0.0001"));
    }

    @Test
    @DisplayName("A small b makes the price move faster")
    void smallerLiquidityMovesPriceMore() {
        BigDecimal shares = new BigDecimal("10");

        BigDecimal small =
                Lmsr.quote(state("10", "0", "0"), Outcome.YES, shares).probabilityAfter();
        BigDecimal large =
                Lmsr.quote(state("1000", "0", "0"), Outcome.YES, shares).probabilityAfter();

        assertThat(small).isGreaterThan(large);
    }
}
