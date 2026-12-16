package pl.wsb.likely.market.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.market.api.MeView;
import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.TradeView;
import pl.wsb.likely.market.api.WalletView;
import pl.wsb.likely.market.application.WalletService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@WebMvcTest(MeController.class)
class MeControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean WalletService wallets;
    @MockitoBean AccountService accounts;

    @BeforeEach
    void knownUser() {
        when(accounts.findCurrentUser(7L)).thenReturn(Optional.of(new CurrentUser(7L, false)));
        when(accounts.findCurrentUser(99L)).thenReturn(Optional.empty());
    }

    @Test
    void meReturnsTheCaller() throws Exception {
        when(wallets.me(new CurrentUser(7L, false)))
                .thenReturn(new MeView(7L, "Ola", "USER", new BigDecimal("1000.0000")));

        mvc.perform(get("/api/me").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Ola"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("1000.0000")));
    }

    @Test
    void missingHeaderIs401() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.instance").value("/api/me"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "99", "1.5", " "})
    void badHeaderIs401(String value) throws Exception {
        mvc.perform(get("/api/me").header("X-User-Id", value))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void walletMapsNestedPositions() throws Exception {
        PositionView position =
                new PositionView(
                        3L,
                        "Will it rain?",
                        "OPEN",
                        new BigDecimal("10.0000"),
                        new BigDecimal("0.0000"),
                        new BigDecimal("5.1250"),
                        new BigDecimal("0.524979"),
                        new BigDecimal("5.2498"),
                        null);
        when(wallets.wallet(new CurrentUser(7L, false)))
                .thenReturn(
                        new WalletView(
                                new BigDecimal("994.8750"),
                                new BigDecimal("5.2498"),
                                new BigDecimal("1000.1248"),
                                List.of(position)));

        mvc.perform(get("/api/me/wallet").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.positions[0].questionId").value(3))
                .andExpect(jsonPath("$.positions[0].payout").isEmpty())
                .andExpect(jsonPath("$.totalValue").value(1000.1248));
    }

    @Test
    void tradesAreWrappedInAPageAndPagingIsPassedUnsorted() throws Exception {
        TradeView trade =
                new TradeView(
                        5L,
                        3L,
                        "Will it rain?",
                        "YES",
                        new BigDecimal("10.0000"),
                        new BigDecimal("5.1250"),
                        new BigDecimal("0.524979"),
                        Instant.parse("2026-12-06T10:15:30Z"));
        when(wallets.trades(eq(new CurrentUser(7L, false)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(trade), PageRequest.of(2, 5), 11));

        mvc.perform(get("/api/me/trades?page=2&size=5").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-06T10:15:30Z"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalItems").value(11))
                .andExpect(jsonPath("$.totalPages").value(3));

        ArgumentCaptor<Pageable> paging = ArgumentCaptor.forClass(Pageable.class);
        verify(wallets).trades(any(), paging.capture());
        org.assertj.core.api.Assertions.assertThat(paging.getValue())
                .isEqualTo(PageRequest.of(2, 5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "size=abc"})
    void badPagingIs400WithErrors(String query) throws Exception {
        mvc.perform(get("/api/me/trades?" + query).header("X-User-Id", "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].field").isNotEmpty());
    }

    @Test
    void tradesWithoutHeaderIs401() throws Exception {
        mvc.perform(get("/api/me/trades"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
