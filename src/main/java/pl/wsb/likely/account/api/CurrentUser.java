package pl.wsb.likely.account.api;

/** Who is calling. Built from the {@code X-User-Id} header, which is a stand-in for login. */
public record CurrentUser(Long id, boolean admin) {}
