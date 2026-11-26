package al.hackathon.onboarding.inputs;

/** The input type is not allowed for the caller's role, or its payload is invalid (HTTP 400). */
public class InvalidInputException extends RuntimeException {
    public InvalidInputException(String message) {
        super(message);
    }
}
