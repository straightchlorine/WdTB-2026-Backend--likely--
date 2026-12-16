package pl.wsb.likely.market.web;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

/** A null {@code liquidityB} means 100. */
public record CreateQuestionRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 1000) String description,
        @NotNull @Future Instant closeAt,
        @DecimalMin("10") @DecimalMax("1000") @Digits(integer = 4, fraction = 4)
                BigDecimal liquidityB) {}
