package pl.wsb.likely.account.web;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.application.AccountService;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.util.Optional;

/**
 * Resolves {@code CurrentUser} from {@code X-User-Id}. The header is required for a plain parameter
 * and optional for {@code Optional<CurrentUser>}.
 *
 * <p>This is a stand-in for login: anybody can send any id, so it protects nothing.
 */
@Component
public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

    static final String HEADER = "X-User-Id";

    private final AccountService accounts;

    public CurrentUserArgumentResolver(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.nestedIfOptional().getNestedParameterType() == CurrentUser.class;
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        boolean optional = parameter.getParameterType() == Optional.class;
        String header = webRequest.getHeader(HEADER);

        if (header == null || header.isBlank()) {
            if (optional) {
                return Optional.empty();
            }
            throw unauthenticated("Header X-User-Id is required.");
        }

        CurrentUser user =
                accounts.findCurrentUser(parse(header))
                        .orElseThrow(() -> unauthenticated("Unknown account."));

        return optional ? Optional.of(user) : user;
    }

    private static Long parse(String header) {
        try {
            return Long.valueOf(header.trim());
        } catch (NumberFormatException e) {
            throw unauthenticated("Header X-User-Id must be a number.");
        }
    }

    private static DomainException unauthenticated(String detail) {
        return new DomainException(ErrorCode.UNAUTHENTICATED, detail);
    }
}
