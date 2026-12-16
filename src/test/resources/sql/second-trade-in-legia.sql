-- Test data for TradeQueriesTest only. In data.sql nobody trades twice in one question.
-- This gives Piotr a second trade in the Legia question, with a higher id than Jakub's trade.
insert into trade (question_id, wallet_id, side, shares, amount, price_after, created_at) values
    ((select id from question where title like 'Will Legia Warsaw%'),
     (select w.id from wallet w join user_account a on a.id = w.account_id where a.email = 'piotr.lis@student.merito.pl'),
     'YES', 5.0000, 2.2819, 0.462570, current_timestamp);
