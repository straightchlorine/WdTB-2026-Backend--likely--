package pl.wsb.likely;

import org.springframework.jdbc.core.JdbcTemplate;

/** Looks up seed rows by something readable, since ids are given by the database. */
public final class SeedIds {

    private SeedIds() {}

    /** The question whose title contains the text (case-insensitive); it must be unique. */
    public static Long question(JdbcTemplate jdbc, String titlePart) {
        return jdbc.queryForObject(
                "select id from question where lower(title) like ?",
                Long.class,
                "%" + titlePart.toLowerCase() + "%");
    }

    public static Long account(JdbcTemplate jdbc, String emailPrefix) {
        return jdbc.queryForObject(
                "select id from user_account where email like ?", Long.class, emailPrefix + "%");
    }

    public static Long wallet(JdbcTemplate jdbc, String emailPrefix) {
        return jdbc.queryForObject(
                "select w.id from wallet w join user_account a on a.id = w.account_id"
                        + " where a.email like ?",
                Long.class,
                emailPrefix + "%");
    }
}
