package pl.wsb.likely.market.repository;

import pl.wsb.likely.market.entity.QuestionStatus;

/** Number of questions with one stored status. */
public interface StatusCount {

    QuestionStatus getStatus();

    long getTotal();
}
