package pl.wsb.likely.market.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.market.api.PricePointView;
import pl.wsb.likely.market.api.QuestionDetailView;
import pl.wsb.likely.market.api.QuestionSort;
import pl.wsb.likely.market.api.QuestionSummaryView;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.ResolutionView;
import pl.wsb.likely.market.application.QuestionService;
import pl.wsb.likely.market.application.ResolutionService;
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
    @MockitoBean ResolutionService resolutions;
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

    @Test
    void createAnswers201WithLocation() throws Exception {
        when(questions.create(eq(USER), eq("Will it rain?"), any(), eq(T), any()))
                .thenReturn(detail(42, true));

        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"Will it rain?\",\"closeAt\":\"2027-01-01T12:00:00Z\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/questions/42"))
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.canResolve").value(true));
    }

    @Test
    void createWithBadFieldsListsEveryError() throws Exception {
        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\" \",\"closeAt\":\"2020-01-01T00:00:00Z\",\"liquidityB\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field=='title')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field=='closeAt')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field=='liquidityB')]").exists());

        verify(questions, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    void createWithTooManyDecimalsInLiquidityIs400() throws Exception {
        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"t\",\"closeAt\":\"2027-01-01T12:00:00Z\",\"liquidityB\":10.12345}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("liquidityB"));
    }

    @Test
    void closeAtInThePastRefusedByTheServiceNamesTheField() throws Exception {
        when(questions.create(any(), any(), any(), any(), any()))
                .thenThrow(
                        new DomainException(
                                ErrorCode.VALIDATION, "closeAt must be in the future.", "closeAt"));

        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"t\",\"closeAt\":\"2027-01-01T12:00:00Z\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.errors[0].field").value("closeAt"));
    }

    @Test
    void createWithoutHeaderIs401() throws Exception {
        mvc.perform(
                        post("/api/questions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"t\",\"closeAt\":\"2027-01-01T12:00:00Z\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void malformedJsonIs400WithGenericDetail() throws Exception {
        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(
                        jsonPath("$.detail").value("Request body is missing or not valid JSON."));
    }

    @Test
    void wrongMediaTypeIs415() throws Exception {
        mvc.perform(
                        post("/api/questions")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    private static ResolutionView resolved() {
        return new ResolutionView(
                1L, "RESOLVED", "YES", "report", T, 2, new BigDecimal("30.0000"), 2);
    }

    @Test
    void resolveMapsTheChoiceAndAnswers200() throws Exception {
        when(resolutions.resolve(1L, USER, ResolutionChoice.YES, "report")).thenReturn(resolved());

        mvc.perform(
                        post("/api/questions/1/resolution")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"YES\",\"source\":\"report\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.holdersPaid").value(2))
                .andExpect(jsonPath("$.totalPaid").value(30.0));
    }

    @Test
    void cancelHasNoOutcomeAndNoSource() throws Exception {
        when(resolutions.resolve(1L, USER, ResolutionChoice.CANCEL, null))
                .thenReturn(
                        new ResolutionView(
                                1L, "CANCELLED", null, null, null, 1, new BigDecimal("5.0000"), 0));

        mvc.perform(
                        post("/api/questions/1/resolution")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"CANCEL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").isEmpty())
                .andExpect(jsonPath("$.resolvedAt").isEmpty());
    }

    @Test
    void patchToCancelledCancelsTheQuestion() throws Exception {
        when(resolutions.resolve(1L, USER, ResolutionChoice.CANCEL, null))
                .thenReturn(
                        new ResolutionView(
                                1L, "CANCELLED", null, null, null, 1, new BigDecimal("5.0000"), 0));

        mvc.perform(
                        patch("/api/questions/1/status")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"status\":\"RESOLVED\"}", "{}"})
    void patchToAnyOtherStatusIs400AndNothingIsCancelled(String body) throws Exception {
        mvc.perform(
                        patch("/api/questions/1/status")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));

        verifyNoInteractions(resolutions);
    }

    @Test
    void unknownOutcomeIs400() throws Exception {
        mvc.perform(
                        post("/api/questions/1/resolution")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("outcome"));

        verifyNoInteractions(resolutions);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"FORBIDDEN:403", "NOT_FOUND:404", "ALREADY_FINISHED:409", "NOT_CLOSED:422"})
    void resolveRefusalsKeepTheirStatusAndCode(String pair) throws Exception {
        String[] parts = pair.split(":");
        when(resolutions.resolve(any(), any(), any(), any()))
                .thenThrow(new DomainException(ErrorCode.valueOf(parts[0]), "Refused."));

        mvc.perform(
                        post("/api/questions/1/resolution")
                                .header("X-User-Id", "7")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"NO\"}"))
                .andExpect(status().is(Integer.parseInt(parts[1])))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value(parts[0]))
                .andExpect(jsonPath("$.detail").value("Refused."));
    }
}
