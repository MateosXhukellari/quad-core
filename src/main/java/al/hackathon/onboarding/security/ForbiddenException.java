package al.hackathon.onboarding.security;

/** The caller is authenticated but not allowed to see or do this (HTTP 403). */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
