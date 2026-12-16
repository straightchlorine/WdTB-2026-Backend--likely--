package pl.wsb.likely.market.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.util.List;

@DataJpaTest
class VolumeByQuestionTest {

    @Autowired private TradeRepository trades;

    @Test
    @DisplayName(
            "P3 Which questions attract the most volume? Title, number of trades and total amount,"
                    + " largest first.")
    void volumePerQuestionLargestFirst() {
        List<QuestionVolume> rows = trades.volumeByQuestion();

        // four questions have trades; the rest are not listed.
        assertThat(rows)
                .extracting(QuestionVolume::getTitle)
                .containsExactly(
                        "Did Poland win the September match against Czechia?",
                        "Did the average temperature in Warsaw in August 2026 exceed 20 degrees C?",
                        "Will Legia Warsaw win the Polish championship in the 2026/27 season?",
                        "Will Netflix announce season 2 of series X by the end of the year?");
        assertThat(rows).extracting(QuestionVolume::getTrades).containsExactly(3L, 3L, 2L, 1L);
        assertThat(rows)
                .extracting(QuestionVolume::getVolume)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("23.5613"),
                        new BigDecimal("23.2793"),
                        new BigDecimal("20.4993"),
                        new BigDecimal("5.1250"));
    }
}
