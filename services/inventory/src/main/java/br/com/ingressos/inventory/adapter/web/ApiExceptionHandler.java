package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.HoldNotFoundException;
import br.com.ingressos.inventory.application.IdempotencyKeyReusedException;
import br.com.ingressos.inventory.application.InvalidAdmissionTokenException;
import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.shared.DomainRuleViolation;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Erros no formato Problem Details (RFC 9457), como no principal. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(DomainRuleViolation.class)
    ProblemDetail domainRule(DomainRuleViolation e) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Regra de negócio violada", e.getMessage());
    }

    @ExceptionHandler(InvalidAdmissionTokenException.class)
    ProblemDetail invalidToken(InvalidAdmissionTokenException e) {
        return problem(HttpStatus.UNAUTHORIZED, "Token da fila inválido", e.getMessage());
    }

    /** Ninguém dos pedidos estava livre: o comprador escolhe outros assentos. */
    @ExceptionHandler(NoSeatAvailableException.class)
    ProblemDetail noSeat(NoSeatAvailableException e) {
        return problem(HttpStatus.CONFLICT, "Assentos indisponíveis", e.getMessage());
    }

    @ExceptionHandler(IdempotencyKeyReusedException.class)
    ProblemDetail keyReused(IdempotencyKeyReusedException e) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency-Key reutilizada", e.getMessage());
    }

    @ExceptionHandler(HoldNotFoundException.class)
    ProblemDetail holdNotFound(HoldNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Reserva não encontrada", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
