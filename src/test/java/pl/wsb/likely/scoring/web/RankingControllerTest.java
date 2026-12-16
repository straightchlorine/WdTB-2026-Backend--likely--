package pl.wsb.likely.scoring.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.scoring.api.RankingRowView;
import pl.wsb.likely.scoring.application.ScoringService;

import java.math.BigDecimal;
import java.util.List;

@WebMvcTest(RankingController.class)
class RankingControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean ScoringService scoring;
    @MockitoBean AccountService accounts;

    @Test
    void rankingIsPagedAndDefaultsToMinScoredOne() throws Exception {
        RankingRowView row =
                new RankingRowView(
                        1, 3L, "Piotr", new BigDecimal("0.208310"), 2, new BigDecimal("1011.5948"));
        when(scoring.ranking(eq(1), any())).thenReturn(new PageImpl<>(List.of(row)));

        mvc.perform(get("/api/ranking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rank").value(1))
                .andExpect(jsonPath("$.items[0].meanBrier").value(0.20831))
                .andExpect(jsonPath("$.items[0].balance").value(1011.5948))
                .andExpect(jsonPath("$.totalItems").value(1));

        verify(scoring).ranking(1, PageRequest.of(0, 20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"minScored=0", "minScored=1001", "minScored=x", "size=0"})
    void badParametersAre400(String query) throws Exception {
        mvc.perform(get("/api/ranking?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));

        verifyNoInteractions(scoring);
    }
}
