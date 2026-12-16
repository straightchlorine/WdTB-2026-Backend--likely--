package pl.wsb.likely.market.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The source is stored only for YES and NO. */
public record ResolutionRequest(
        @NotNull @Pattern(regexp = "YES|NO|CANCEL") String outcome,
        @Size(max = 500) String source) {}
