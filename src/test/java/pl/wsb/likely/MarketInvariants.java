package pl.wsb.likely;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.jdbc.core.JdbcTemplate;

import pl.wsb.likely.market.entity.Wallet;

/** The rules that must hold after any mix of buys and settlements; each query lists violations. */
public final class MarketInvariants {

    private MarketInvariants() {}

    public static void assertHold(JdbcTemplate jdbc) {
        assertThat(
                        jdbc.queryForList(
                                """
                                select q.id from question q
                                where q.shares_yes <> coalesce((select sum(t.shares) from trade t where t.question_id = q.id and t.side = 'YES'), 0)
                                   or q.shares_no <> coalesce((select sum(t.shares) from trade t where t.question_id = q.id and t.side = 'NO'), 0)
                                """))
                .as("shares in a question = sum over its trades")
                .isEmpty();

        assertThat(
                        jdbc.queryForList(
                                """
                                select w.id from wallet w
                                where w.balance <> %s
                                        - coalesce((select sum(t.amount) from trade t where t.wallet_id = w.id), 0)
                                        + coalesce((select sum(h.payout) from holding h where h.wallet_id = w.id), 0)
                                """
                                        .formatted(Wallet.STARTING_BALANCE.toPlainString())))
                .as("balance = 1000 - sum(amount) + sum(payout)")
                .isEmpty();

        assertThat(
                        jdbc.queryForList(
                                """
                                select h.id from holding h
                                where h.shares_yes <> coalesce((select sum(t.shares) from trade t
                                        where t.wallet_id = h.wallet_id and t.question_id = h.question_id and t.side = 'YES'), 0)
                                   or h.shares_no <> coalesce((select sum(t.shares) from trade t
                                        where t.wallet_id = h.wallet_id and t.question_id = h.question_id and t.side = 'NO'), 0)
                                """))
                .as("holding = sum of the player's trades")
                .isEmpty();

        assertThat(
                        jdbc.queryForList(
                                """
                                select t.id from trade t
                                where not exists (select 1 from holding h
                                        where h.wallet_id = t.wallet_id and h.question_id = t.question_id)
                                """))
                .as("every trade has a holding")
                .isEmpty();
    }
}
