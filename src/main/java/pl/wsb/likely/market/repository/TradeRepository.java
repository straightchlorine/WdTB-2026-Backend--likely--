package pl.wsb.likely.market.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Trade;

import java.util.Collection;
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

    @Query(
            """
            select t.question.id as refId, count(t) as trades, sum(t.amount) as amount
            from Trade t
            where t.question.id in :ids
            group by t.question.id
            """)
    List<QuestionStats> statsByQuestion(@Param("ids") Collection<Long> ids);

    // Newest first. The caller asks for one row more than it shows, to learn whether there are
    // more.
    @Query("select t from Trade t where t.question.id = :id order by t.id desc")
    List<Trade> findNewestInQuestion(@Param("id") Long id, Pageable pageable);

    @Query(
            value =
                    "select t from Trade t join fetch t.question"
                            + " where t.wallet.account.id = :accountId",
            countQuery = "select count(t) from Trade t where t.wallet.account.id = :accountId")
    Page<Trade> findPageByAccountId(@Param("accountId") Long accountId, Pageable pageable);

    @Query(
            """
            select t.question.id as refId, sum(t.amount) as amount
            from Trade t
            where t.wallet.id = :walletId
            group by t.question.id
            """)
    List<SpentBy> spentByQuestion(@Param("walletId") Long walletId);

    @Query(
            """
            select t.wallet.id as refId, sum(t.amount) as amount
            from Trade t
            where t.question.id = :questionId
            group by t.wallet.id
            """)
    List<SpentBy> spentByWallet(@Param("questionId") Long questionId);

    // Each player's last trade in the question (the highest id).
    @Query(
            """
            select t from Trade t
            where t.id in (select max(t2.id) from Trade t2
                           where t2.question.id = :questionId
                           group by t2.wallet.id)
            """)
    List<Trade> findLastTradesInQuestion(@Param("questionId") Long questionId);
}
