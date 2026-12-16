package pl.wsb.likely.market.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The only status a client may set directly; RESOLVED goes through the resolution endpoint. */
public record StatusChangeRequest(@NotNull @Pattern(regexp = "CANCELLED") String status) {}
