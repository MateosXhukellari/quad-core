package al.hackathon.onboarding.web;

import al.hackathon.onboarding.review.HumanReview;
import java.util.NoSuchElementException;
import al.hackathon.onboarding.inputs.InvalidInputException;
import al.hackathon.onboarding.security.ForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain exceptions to RFC 9457 problem JSON for the Angular client. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return problem(HttpStatus.NOT_FOUND, "not_found", e.getMessage());
    }

    /** #60: input type not allowed for the role, or invalid payload. */
    @ExceptionHandler(InvalidInputException.class)
    ProblemDetail invalidInput(InvalidInputException e) {
        return problem(HttpStatus.BAD_REQUEST, "invalid_input", e.getMessage());
    }

    /** #59: authenticated, but the role or case is not allowed. */
    @ExceptionHandler(ForbiddenException.class)
    ProblemDetail forbidden(ForbiddenException e) {
        return problem(HttpStatus.FORBIDDEN, "forbidden", e.getMessage());
    }

    /** RFC 9457 problem plus the {@code error} / {@code message} fields of the #59 contract. */
    static ProblemDetail problem(HttpStatus status, String error, String message) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, message);
        p.setProperty("error", error);
        p.setProperty("message", message);
        return p;
    }

    @ExceptionHandler(HumanReview.InvalidDecisionException.class)
    ProblemDetail invalidDecision(HumanReview.InvalidDecisionException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
