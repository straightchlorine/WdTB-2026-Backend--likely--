package pl.wsb.likely.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.math.BigDecimal;

/** The real stack once, on its own in-memory database: read, price, buy, see the effect. */
@SpringBootTest(
        properties = {
            "spring.jpa.show-sql=false",
            "spring.h2.console.enabled=false",
            "spring.main.banner-mode=off",
            "logging.level.root=WARN"
        })
@AutoConfigureMockMvc
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:api-walk;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class ApiWalkThroughTest {

    @Autowired MockMvc mvc;

    private String read(String url, String user) throws Exception {
        var request = MockMvcRequestBuilders.get(url);
        if (user != null) {
            request.header("X-User-Id", user);
        }

        return mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    @Test
    void walksTheDemo() throws Exception {
        String users = read("/api/users", null);
        java.util.List<Object> olas = JsonPath.read(users, "$[?(@.displayName=='Ola')].id");
        String ola = String.valueOf(olas.get(0));
        assertThat(JsonPath.<Integer>read(users, "$.length()")).isGreaterThanOrEqualTo(4);

        String page = read("/api/questions?q=legia&status=OPEN", null);
        long id = ((Number) JsonPath.read(page, "$.items[0].id")).longValue();
        assertThat(JsonPath.<Integer>read(page, "$.totalItems")).isEqualTo(1);
        assertThat(JsonPath.<Double>read(page, "$.items[0].probabilityYes")).isEqualTo(0.450166);

        String detail = read("/api/questions/" + id, ola);
        assertThat(JsonPath.<Boolean>read(detail, "$.canResolve")).isFalse();
        assertThat(JsonPath.<Object>read(detail, "$.myPosition")).isNull();

        String ladder = read("/api/questions/" + id + "/ladder", ola);
        assertThat(JsonPath.<Integer>read(ladder, "$.length()")).isEqualTo(8);
        assertThat(JsonPath.<Double>read(ladder, "$[0].cost")).isEqualTo(57.2962);
        assertThat(JsonPath.<Double>read(ladder, "$[0].probabilityAfter")).isEqualTo(0.689974);
        assertThat(JsonPath.<Boolean>read(ladder, "$[0].canAfford")).isTrue();

        String quote = read("/api/questions/" + id + "/quote?side=YES&shares=10", null);
        assertThat(JsonPath.<Double>read(quote, "$.cost")).isEqualTo(4.6258);
        assertThat(JsonPath.<Object>read(quote, "$.canAfford")).isNull();

        int before =
                JsonPath.<Integer>read(
                        read("/api/questions/" + id + "/history", null), "$.length()");
        BigDecimal balanceBefore =
                new BigDecimal(JsonPath.read(read("/api/me", ola), "$.balance").toString());

        String bought =
                mvc.perform(
                                post("/api/questions/" + id + "/trades")
                                        .header("X-User-Id", ola)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"side\":\"YES\",\"shares\":10,\"maxCost\":5}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.trade.amount").value(4.6258))
                        .andExpect(jsonPath("$.trade.shares").value(10.0))
                        .andExpect(jsonPath("$.position.sharesYes").value(10.0))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(bought).contains("\"amount\":4.6258").contains("\"shares\":10.0000");

        String wallet = read("/api/me/wallet", ola);
        assertThat(new BigDecimal(JsonPath.read(wallet, "$.balance").toString()))
                .isEqualByComparingTo(balanceBefore.subtract(new BigDecimal("4.6258")));
        java.util.List<Object> held =
                JsonPath.read(wallet, "$.positions[?(@.questionId==" + id + ")]");
        assertThat(held).hasSize(1);

        String history = read("/api/questions/" + id + "/history", null);
        assertThat(JsonPath.<Integer>read(history, "$.length()")).isEqualTo(before + 1);
        java.util.List<String> sides = JsonPath.read(history, "$[*].side");
        assertThat(sides.get(sides.size() - 1)).isEqualTo("YES");

        String trades = read("/api/me/trades", ola);
        assertThat(JsonPath.<Integer>read(trades, "$.items.length()")).isGreaterThanOrEqualTo(1);

        String detailAfter = read("/api/questions/" + id, ola);
        assertThat(JsonPath.<Double>read(detailAfter, "$.myPosition.sharesYes")).isEqualTo(10.0);
        assertThat(JsonPath.<Double>read(detailAfter, "$.sharesYes")).isEqualTo(20.0);
    }

    @Test
    void errorsAreProblemJsonOnTheRealStack() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/questions/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/questions/abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/nothing-here"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void reportsAndRankingMatchTheSeed() throws Exception {
        mvc.perform(get("/api/reports/status-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(2))
                .andExpect(jsonPath("$.resolved").value(3));
        mvc.perform(get("/api/ranking?minScored=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].displayName").value("Piotr"))
                .andExpect(jsonPath("$.items[0].meanBrier").value(0.20831))
                .andExpect(jsonPath("$.items[0].rank").value(1));
    }

    @Test
    void swaggerDescribesTheApiKeyScheme() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.userId.name").value("X-User-Id"))
                .andExpect(jsonPath("$.components.securitySchemes.userId.in").value("header"))
                .andExpect(jsonPath("$.info.title").value("Likely API"));
    }
}
