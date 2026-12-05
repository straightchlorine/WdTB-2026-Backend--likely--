-- Test data for AuthorsByQuestionStatusTest only. In data.sql every question comes from Firma,
-- so here Admin adds a RESOLVED question (must be listed) and Ola an OPEN one (must not be).
insert into question (creator_id, title, description, status, close_at, liquidity_b, shares_yes, shares_no, created_at, version) values
    ((select id from user_account where email = 'admin@example.com'),
     'Test question by Admin', null, 'RESOLVED',
     dateadd('DAY', -5, current_timestamp), 100.0000, 0.0000, 0.0000, dateadd('DAY', -10, current_timestamp), 0),
    ((select id from user_account where email = 'ola@student.merito.pl'),
     'Test question by Ola', null, 'OPEN',
     dateadd('DAY', 5, current_timestamp), 100.0000, 0.0000, 0.0000, dateadd('DAY', -1, current_timestamp), 0);
