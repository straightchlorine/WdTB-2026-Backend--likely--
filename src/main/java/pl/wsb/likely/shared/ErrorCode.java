package pl.wsb.likely.shared;

import org.springframework.http.HttpStatus;

/** Stable machine-readable error codes of the API, each with its HTTP status. */
public enum ErrorCode {
    VALIDATION(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    CONCURRENT_UPDATE(HttpStatus.CONFLICT),
    PRICE_MOVED(HttpStatus.CONFLICT),
    ALREADY_FINISHED(HttpStatus.CONFLICT),
    QUESTION_NOT_OPEN(HttpStatus.UNPROCESSABLE_ENTITY),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY),
    NOT_CLOSED(HttpStatus.UNPROCESSABLE_ENTITY),
    CREATOR_CANNOT_TRADE(HttpStatus.UNPROCESSABLE_ENTITY),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
