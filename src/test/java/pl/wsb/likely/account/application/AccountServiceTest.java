package pl.wsb.likely.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.api.UserView;
import pl.wsb.likely.account.domain.AccountRole;
import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.account.repository.UserAccountRepository;

import java.util.List;
import java.util.Optional;

/** Wiring only: the ordering of the list is the repository's job and is tested there. */
class AccountServiceTest {

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final AccountService service = new AccountService(accounts);

    private static UserAccount account(Long id, String name, AccountRole role) {
        UserAccount account = mock(UserAccount.class);
        when(account.getId()).thenReturn(id);
        when(account.getDisplayName()).thenReturn(name);
        when(account.getRole()).thenReturn(role);
        return account;
    }

    @Test
    @DisplayName("The list has id, name and role, in the repository's order")
    void list() {
        UserAccount admin = account(2L, "Admin", AccountRole.ADMIN);
        UserAccount ola = account(1L, "Ola", AccountRole.USER);
        when(accounts.findAllByOrderByDisplayNameAscIdAsc()).thenReturn(List.of(admin, ola));

        assertThat(service.list())
                .containsExactly(
                        new UserView(2L, "Admin", "ADMIN"), new UserView(1L, "Ola", "USER"));
    }

    @Test
    @DisplayName("Only an ADMIN account is an admin caller; an unknown id is empty")
    void findCurrentUser() {
        UserAccount admin = account(1L, "Admin", AccountRole.ADMIN);
        UserAccount firma = account(2L, "Firma", AccountRole.PARTNER);
        when(accounts.findById(1L)).thenReturn(Optional.of(admin));
        when(accounts.findById(2L)).thenReturn(Optional.of(firma));
        when(accounts.findById(3L)).thenReturn(Optional.empty());

        assertThat(service.findCurrentUser(1L)).contains(new CurrentUser(1L, true));
        assertThat(service.findCurrentUser(2L)).contains(new CurrentUser(2L, false));
        assertThat(service.findCurrentUser(3L)).isEmpty();
    }
}
