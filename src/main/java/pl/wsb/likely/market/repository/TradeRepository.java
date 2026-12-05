package pl.wsb.likely.market.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Trade;

import java.util.List;

public interface TradeRepository extends JpaRepository<Trade, Long> {

    // Trades made on questions with the given status, newest first.
    // Two trades can share a time, so the id breaks the tie (the id always grows).
    List<Trade> findByQuestion_StatusOrderByCreatedAtDescIdDesc(QuestionStatus status);

    // Trading volume per question.
    // Largest total first; questions without trades are not listed.
    @Query(
            """
            select q.title as title, count(t) as trades, sum(t.amount) as volume
            from Trade t join t.question q
            group by q.id, q.title
            order by sum(t.amount) desc, q.id
            """)
    List<QuestionVolume> volumeByQuestion();
}
