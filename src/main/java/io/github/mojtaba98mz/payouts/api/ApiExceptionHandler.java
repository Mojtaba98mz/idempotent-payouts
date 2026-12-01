package io.github.mojtaba98mz.payouts.api;

import io.github.mojtaba98mz.payouts.payout.IdempotencyKeyReuseException;
import io.github.mojtaba98mz.payouts.payout.PayoutNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    ProblemDetail idempotencyKeyReuse(IdempotencyKeyReuseException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        problem.setTitle("Idempotency key reused with a different request");
        return problem;
    }

    @ExceptionHandler(PayoutNotFoundException.class)
    ProblemDetail notFound(PayoutNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
