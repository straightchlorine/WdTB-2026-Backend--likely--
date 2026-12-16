package pl.wsb.likely.market.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.market.api.PricePointView;
import pl.wsb.likely.market.api.QuestionDetailView;
import pl.wsb.likely.market.api.QuestionSort;
import pl.wsb.likely.market.api.QuestionSummaryView;
import pl.wsb.likely.market.application.QuestionService;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@WebMvcTest(QuestionController.class)
class QuestionControllerTest {

    private static final Instant T = Instant.parse("2027-01-01T12:00:00Z");
    private static final CurrentUser USER = new CurrentUser(7L, false);

    @Autowired MockMvc mvc;

    @MockitoBean QuestionService questions;
    @MockitoBean AccountService accounts;

    @BeforeEach
    void knownUser() {
        when(accounts.findCurrentUser(7L)).thenReturn(Optional.of(USER));
    }

    private static QuestionDetailView detail(long id, boolean canResolve) {
        return new QuestionDetailView(
                id,
                "Will it rain?",
                null,
                "OPEN",
                null,
                null,
                null,
                T,
                T.plusSeconds(3600),
                7L,
                "Ola",
                new BigDecimal("100.0000"),
                new BigDecimal("0.0000"),
                new BigDecimal("0.0000"),
                new BigDecimal("0.500000"),
                new BigDecimal("0.0000"),
                0,
                canResolve,
                null);
    }

    @Test
    void listPassesFiltersAndWrapsThePage() throws Exception {
        QuestionSummaryView row =
                new QuestionSummaryView(
                        1L,
                        "Will it rain?",
                        "OPEN",
                        null,
                        T,
                        T,
                        new BigDecimal("0.500000"),
                        new BigDecimal("0.0000"),
                        0);
        when(questions.search(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(1, 10), 11));

        mvc.perform(
                        get("/api/questions")
                                .param("status", "OPEN")
                                .param("q", "rain")
                                .param("creatorId", "7")
                                .param("sort", "closing")
                                .param("page", "1")
                                .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].title").value("Will it rain?"))
                .andExpect(jsonPath("$.items[0].outcome").isEmpty())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));

        verify(questions)
                .search(
                        QuestionStatus.OPEN,
                        "rain",
                        7L,
                        QuestionSort.CLOSING,
                        PageRequest.of(1, 10));
    }

    @Test
    void listDefaultsToNewestFirstPageOfTwenty() throws Exception {
        when(questions.search(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/questions")).andExpect(status().isOk());

        verify(questions)
                .search(
                        isNull(),
                        isNull(),
                        isNull(),
                        eq(QuestionSort.NEWEST),
                        eq(PageRequest.of(0, 20)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"status=open", "status=DONE", "sort=oldest", "size=101", "page=-1"})
    void badListParameterIs400AndServiceIsNotCalled(String query) throws Exception {
        mvc.perform(get("/api/questions?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());

        verifyNoInteractions(questions);
    }

    @Test
    void tooLongSearchTextIs400NamingTheField() throws Exception {
        mvc.perform(get("/api/questions").param("q", "x".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("q"));
    }

    @Test
    void detailWithoutHeaderAsksForAnonymousView() throws Exception {
        when(questions.detail(1L, Optional.empty())).thenReturn(detail(1, false));

        mvc.perform(get("/api/questions/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canResolve").value(false))
                .andExpect(jsonPath("$.myPosition").isEmpty())
                .andExpect(jsonPath("$.description").isEmpty());
    }

    @Test
    void detailWithHeaderAsksForTheCallersView() throws Exception {
        when(questions.detail(1L, Optional.of(USER))).thenReturn(detail(1, true));

        mvc.perform(get("/api/questions/1").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canResolve").value(true));
    }

    @Test
    void detailWithUnknownHeaderIs401EvenThoughIdentityIsOptional() throws Exception {
        mvc.perform(get("/api/questions/1").header("X-User-Id", "55"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/questions/1").header("X-User-Id", "abc"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(questions);
    }

    @Test
    void unknownQuestionIs404() throws Exception {
        when(questions.detail(404L, Optional.empty()))
                .thenThrow(
                        new DomainException(ErrorCode.NOT_FOUND, "Question 404 does not exist."));

        mvc.perform(get("/api/questions/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Question 404 does not exist."))
                .andExpect(jsonPath("$.instance").value("/api/questions/404"));
    }

    @Test
    void nonNumericIdIs400WithoutEchoingTheValue() throws Exception {
        mvc.perform(get("/api/questions/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(
                        content()
                                .string(org.hamcrest.Matchers.not(containsString("NumberFormat"))));
    }

    @Test
    void historyIsAPlainList() throws Exception {
        when(questions.history(1L))
                .thenReturn(
                        List.of(
                                new PricePointView(T, new BigDecimal("0.500000"), null, null),
                                new PricePointView(
                                        T.plusSeconds(5),
                                        new BigDecimal("0.524979"),
                                        "YES",
                                        new BigDecimal("10.0000"))));

        mvc.perform(get("/api/questions/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].side").isEmpty())
                .andExpect(jsonPath("$[1].side").value("YES"))
                .andExpect(jsonPath("$[1].probabilityYes").value(0.524979));
    }
}
