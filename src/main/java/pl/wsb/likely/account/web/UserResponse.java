package pl.wsb.likely.account.web;

import pl.wsb.likely.account.api.UserView;

public record UserResponse(Long id, String displayName, String role) {

    static UserResponse from(UserView v) {
        return new UserResponse(v.id(), v.displayName(), v.role());
    }
}
