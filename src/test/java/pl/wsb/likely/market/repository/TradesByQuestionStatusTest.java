package pl.wsb.likely.market.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Trade;

import java.math.BigDecimal;
import java.util.List;

@DataJpaTest
class TradesByQuestionStatusTest {

    @Autowired private TradeRepository trades;

    @Test
    @DisplayName(
            "P1 Which trades were made on questions with a given status (e.g. OPEN)? Newest first.")
    void tradesOnOpenQuestionsNewestFirst() {
        List<Trade> found =
                trades.findByQuestion_StatusOrderByCreatedAtDescIdDesc(QuestionStatus.OPEN);

        // Only the Legia question has trades among OPEN ones - Piotr's (20 h ago),
        // then Jakub's (10 h ago). Newest first, so Jakub's comes first.
        assertThat(found)
                .extracting(Trade::getAmount)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("15.3743"), new BigDecimal("5.1250"));
    }
}
