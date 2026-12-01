package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

public class MatchDomainException extends RuntimeException {
    public static final String INVALID_MATCH = "INVALID_MATCH";
    public static final String ROSTER_NOT_FOUND = "ROSTER_NOT_FOUND";
    public static final String ROSTER_UNAVAILABLE = "ROSTER_UNAVAILABLE";
    public static final String ROSTER_NOT_LOCKED = "ROSTER_NOT_LOCKED";
    public static final String ROSTER_ALREADY_SUBMITTED = "ROSTER_ALREADY_SUBMITTED";
    public static final String ROSTER_ARCHIVE_FAILED = "ROSTER_ARCHIVE_FAILED";
    public static final String MATCH_PERSISTENCE_FAILED = "MATCH_PERSISTENCE_FAILED";

    private final String code;

    public MatchDomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}