package pl.wsb.likely.market.web;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** {@code maxCost} is an optional slippage guard. */
public record TradeRequest(
        @NotNull @Pattern(regexp = "YES|NO") String side,
        @NotNull @DecimalMin("0.01") @DecimalMax("1000") @Digits(integer = 4, fraction = 2)
                BigDecimal shares,
        @Positive @Digits(integer = 4, fraction = 4) BigDecimal maxCost) {}
