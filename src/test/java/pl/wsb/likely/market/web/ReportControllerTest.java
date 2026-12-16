package pl.wsb.likely.market.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.market.api.QuestionVolumeView;
import pl.wsb.likely.market.api.StatusCountsView;
import pl.wsb.likely.market.application.QuestionService;

import java.math.BigDecimal;
import java.util.List;

@WebMvcTest(ReportController.class)
class ReportControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean QuestionService questions;
    @MockitoBean AccountService accounts;

    @Test
    void statusCountsAreWritten() throws Exception {
        when(questions.statusCounts()).thenReturn(new StatusCountsView(2, 1, 3, 1));

        mvc.perform(get("/api/reports/status-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(2))
                .andExpect(jsonPath("$.closed").value(1))
                .andExpect(jsonPath("$.resolved").value(3))
                .andExpect(jsonPath("$.cancelled").value(1));
    }

    @Test
    void volumeKeepsTheServiceOrderAndPlainAmounts() throws Exception {
        when(questions.volumeByQuestion())
                .thenReturn(
                        List.of(
                                new QuestionVolumeView("Rain?", 3, new BigDecimal("40.0000")),
                                new QuestionVolumeView("Snow?", 1, new BigDecimal("5.0000"))));

        mvc.perform(get("/api/reports/volume"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Rain?"))
                .andExpect(jsonPath("$[0].trades").value(3))
                .andExpect(content().string(containsString("\"volume\":40.0000")))
                .andExpect(jsonPath("$[1].title").value("Snow?"));
    }

    @Test
    void anyOtherFailureIs500WithAGenericDetail() throws Exception {
        when(questions.statusCounts())
                .thenThrow(new IllegalStateException("select secret from hidden_table"));

        mvc.perform(get("/api/reports/status-counts"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.detail").value("Unexpected error."))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void uniqueConstraintFailureIs409WithoutSql() throws Exception {
        when(questions.statusCounts())
                .thenThrow(
                        new DataIntegrityViolationException(
                                "could not execute statement [Unique index violation: UK_HOLDING]"));

        mvc.perform(get("/api/reports/status-counts"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"))
                .andExpect(content().string(not(containsString("UK_HOLDING"))));
    }
}
