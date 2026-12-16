package pl.wsb.likely.shared;

/** A business rule refusal. The detail is plain English written for the client. */
public class DomainException extends RuntimeException {

    private final ErrorCode code;
    private final String field;

    public DomainException(ErrorCode code, String detail) {
        this(code, detail, null);
    }

    /** For VALIDATION refusals that belong to one request field. */
    public DomainException(ErrorCode code, String detail, String field) {
        super(detail);
        this.code = code;
        this.field = field;
    }

    public String getField() {
        return field;
    }

    public ErrorCode getCode() {
        return code;
    }
}
