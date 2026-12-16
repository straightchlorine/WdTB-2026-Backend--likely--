package pl.wsb.likely.market.web;

import io.swagger.v3.oas.annotations.Parameter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.application.TradingService;
import pl.wsb.likely.market.entity.Outcome;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/questions/{id}")
public class TradeController {

    private final TradingService trading;

    public TradeController(TradingService trading) {
        this.trading = trading;
    }

    @GetMapping("/quote")
    public QuoteResponse quote(
            @PathVariable Long id,
            @Parameter(hidden = true) Optional<CurrentUser> user,
            @RequestParam @NotNull @Pattern(regexp = "YES|NO") String side,
            @RequestParam
                    @NotNull
                    @DecimalMin("0.01")
                    @DecimalMax("1000")
                    @Digits(integer = 4, fraction = 2)
                    BigDecimal shares) {
        return QuoteResponse.from(trading.quote(id, user, Outcome.valueOf(side), shares));
    }

    @GetMapping("/ladder")
    public List<QuoteResponse> ladder(
            @PathVariable Long id, @Parameter(hidden = true) Optional<CurrentUser> user) {
        return trading.ladder(id, user).stream().map(QuoteResponse::from).toList();
    }

    @PostMapping("/trades")
    @ResponseStatus(HttpStatus.CREATED)
    public TradeResultResponse buy(
            @PathVariable Long id,
            @Parameter(hidden = true) CurrentUser user,
            @Valid @RequestBody TradeRequest request) {
        return TradeResultResponse.from(
                trading.buy(
                        id,
                        user,
                        Outcome.valueOf(request.side()),
                        request.shares(),
                        request.maxCost()));
    }
}
