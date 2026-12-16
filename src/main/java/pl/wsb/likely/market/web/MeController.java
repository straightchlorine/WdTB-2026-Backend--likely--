package pl.wsb.likely.market.web;

import io.swagger.v3.oas.annotations.Parameter;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.application.WalletService;
import pl.wsb.likely.shared.PageResponse;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private final WalletService wallets;

    public MeController(WalletService wallets) {
        this.wallets = wallets;
    }

    @GetMapping
    public MeResponse me(@Parameter(hidden = true) CurrentUser user) {
        return MeResponse.from(wallets.me(user));
    }

    @GetMapping("/wallet")
    public WalletResponse wallet(@Parameter(hidden = true) CurrentUser user) {
        return WalletResponse.from(wallets.wallet(user));
    }

    @GetMapping("/trades")
    public PageResponse<TradeResponse> trades(
            @Parameter(hidden = true) CurrentUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(
                wallets.trades(user, PageRequest.of(page, size)), TradeResponse::from);
    }
}
