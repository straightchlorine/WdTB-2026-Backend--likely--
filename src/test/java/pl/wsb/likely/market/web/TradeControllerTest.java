package pl.wsb.likely.market.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.QuoteView;
import pl.wsb.likely.market.api.TradeResultView;
import pl.wsb.likely.market.api.TradeView;
import pl.wsb.likely.market.application.TradingService;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@WebMvcTest(TradeController.class)
class TradeControllerTest {

    private static final CurrentUser USER = new CurrentUser(7L, false);

    @Autowired MockMvc mvc;

    @MockitoBean TradingService trading;
    @MockitoBean AccountService accounts;

    @BeforeEach
    void knownUser() {
        when(accounts.findCurrentUser(7L)).thenReturn(Optional.of(USER));
    }

    private static QuoteView quote(Boolean canAfford, BigDecimal balanceAfter) {
        return new QuoteView(
                "YES",
                new BigDecimal("10.00"),
                new BigDecimal("5.1250"),
                new BigDecimal("0.500000"),
                new BigDecimal("0.524979"),
                canAfford,
                balanceAfter);
    }

    @Test
    void quoteWithoutHeaderLeavesAffordabilityNull() throws Exception {
        when(trading.quote(1L, Optional.empty(), Outcome.YES, new BigDecimal("10")))
                .thenReturn(quote(null, null));

        mvc.perform(get("/api/questions/1/quote?side=YES&shares=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cost").value(5.125))
                .andExpect(jsonPath("$.canAfford").isEmpty())
                .andExpect(jsonPath("$.balanceAfter").isEmpty());
    }

    @Test
    void quoteWithHeaderCarriesAffordability() throws Exception {
        when(trading.quote(1L, Optional.of(USER), Outcome.NO, new BigDecimal("2.5")))
                .thenReturn(quote(true, new BigDecimal("994.8750")));

        mvc.perform(get("/api/questions/1/quote?side=NO&shares=2.5").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canAfford").value(true))
                .andExpect(jsonPath("$.balanceAfter").value(994.875));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "shares=10",
                "side=YES",
                "side=MAYBE&shares=10",
                "side=YES&shares=0",
                "side=YES&shares=0.001",
                "side=YES&shares=1000.01",
                "side=YES&shares=1.234",
                "side=YES&shares=abc"
            })
    void badQuoteParametersAre400(String query) throws Exception {
        mvc.perform(get("/api/questions/1/quote?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].field").isNotEmpty());

        verifyNoInteractions(trading);
    }

    @Test
    void quoteOnAClosedQuestionIs422() throws Exception {
        when(trading.quote(any(), any(), any(), any()))
                .thenThrow(new DomainException(ErrorCode.QUESTION_NOT_OPEN, "Question is closed."));

        mvc.perform(get("/api/questions/1/quote?side=YES&shares=10"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("QUESTION_NOT_OPEN"));
    }

    @Test
    void ladderReturnsTheRows() throws Exception {
        when(trading.ladder(1L, Optional.empty()))
                .thenReturn(List.of(quote(null, null), quote(null, null)));

        mvc.perform(get("/api/questions/1/ladder"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].probabilityAfter").value(0.524979));
    }

    @Test
    void ladderWithUnknownAccountIs401() throws Exception {
        mvc.perform(get("/api/questions/1/ladder").header("X-User-Id", "55"))
                .andExpect(status().isUnauthorized());
    }

    private static TradeResultView result() {
        TradeView trade =
                new TradeView(
                        9L,
                        1L,
                        "Will it rain?",
                        "YES",
                        new BigDecimal("10.0000"),
                        new BigDecimal("5.1250"),
                        new BigDecimal("0.524979"),
                        Instant.parse("2026-12-06T10:15:30Z"));
        PositionView position =
                new PositionView(
                        1L,
                        "Will it rain?",
                        "OPEN",
                        new BigDecimal("10.0000"),
                        BigDecimal.ZERO.setScale(4),
                        new BigDecimal("5.1250"),
                        new BigDecimal("0.524979"),
                        new BigDecimal("5.2498"),
                        null);

        return new TradeResultView(
                trade, new BigDecimal("0.500000"), new BigDecimal("994.8750"), position);
    }

    @Test
    void buyAnswers201WithoutLocation() throws Exception {
        when(trading.buy(1L, USER, Outcome.YES, new BigDecimal("10"), new BigDecimal("6")))
                .thenReturn(result());

        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"YES\",\"shares\":10,\"maxCost\":6}"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.trade.id").value(9))
                .andExpect(jsonPath("$.trade.amount").value(5.125))
                .andExpect(jsonPath("$.position.sharesYes").value(10.0))
                .andExpect(jsonPath("$.balanceAfter").value(994.875));
    }

    @Test
    void buyWithoutMaxCostPassesNull() throws Exception {
        when(trading.buy(1L, USER, Outcome.NO, new BigDecimal("3.5"), null)).thenReturn(result());

        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"NO\",\"shares\":3.5}"))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"side\":\"YES\"}",
                "{\"side\":\"yes\",\"shares\":10}",
                "{\"side\":\"YES\",\"shares\":0}",
                "{\"side\":\"YES\",\"shares\":1001}",
                "{\"side\":\"YES\",\"shares\":10.123}",
                "{\"side\":\"YES\",\"shares\":10,\"maxCost\":0}",
                "{\"side\":\"YES\",\"shares\":10,\"maxCost\":-1}",
                "{\"side\":\"YES\",\"shares\":10,\"maxCost\":1.12345}"
            })
    void badTradeBodyIs400AndNothingIsBought(String body) throws Exception {
        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].field").isNotEmpty());

        verifyNoInteractions(trading);
    }

    @Test
    void sharesAsJsonStringOfTextIs400() throws Exception {
        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"YES\",\"shares\":\"lots\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
    }

    @Test
    void buyWithoutHeaderIs401AndNothingIsBought() throws Exception {
        mvc.perform(
                        post("/api/questions/1/trades")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"YES\",\"shares\":10}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(trading);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "NOT_FOUND:404",
                "PRICE_MOVED:409",
                "QUESTION_NOT_OPEN:422",
                "INSUFFICIENT_BALANCE:422"
            })
    void buyRefusalsKeepTheirStatusAndCode(String pair) throws Exception {
        String[] parts = pair.split(":");
        when(trading.buy(any(), any(), any(), any(), any()))
                .thenThrow(new DomainException(ErrorCode.valueOf(parts[0]), "Refused."));

        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"YES\",\"shares\":10}"))
                .andExpect(status().is(Integer.parseInt(parts[1])))
                .andExpect(jsonPath("$.code").value(parts[0]))
                .andExpect(jsonPath("$.instance").value("/api/questions/1/trades"));
    }

    @Test
    void lostRaceIs409ConcurrentUpdateWithoutLeakingTheCause() throws Exception {
        when(trading.buy(any(), any(), any(), any(), any()))
                .thenThrow(
                        new org.springframework.orm.ObjectOptimisticLockingFailureException(
                                "update question set version=? where id=?", null));

        mvc.perform(
                        post("/api/questions/1/trades")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"side\":\"YES\",\"shares\":10}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"))
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        "The data changed while the request was processed. Refresh and try again."));

        verify(trading).buy(any(), any(), any(), any(), any());
    }
}
