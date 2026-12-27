package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.AdmissionCheckUnavailableException;
import br.com.ingressos.inventory.application.EventDayNotFoundException;
import br.com.ingressos.inventory.application.HoldNotActiveException;
import br.com.ingressos.inventory.application.HoldNotFoundException;
import br.com.ingressos.inventory.application.HoldNotReleasableException;
import br.com.ingressos.inventory.application.IdempotencyKeyReusedException;
import br.com.ingressos.inventory.application.InvalidAdmissionTokenException;
import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.inventory.domain.PurchaseLimitExceededException;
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

    /** {@code remaining} diz quantos a conta ainda pode pegar, para a página ajustar a escolha. */
    @ExceptionHandler(PurchaseLimitExceededException.class)
    ProblemDetail purchaseLimit(PurchaseLimitExceededException e) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, "Limite de ingressos", e.getMessage());
        problem.setProperty("remaining", e.remaining());
        return problem;
    }

    @ExceptionHandler(InvalidAdmissionTokenException.class)
    ProblemDetail invalidToken(InvalidAdmissionTokenException e) {
        return problem(HttpStatus.UNAUTHORIZED, "Token da fila inválido", e.getMessage());
    }

    /** Sem a chave da Fila, a resposta é "tente de novo", e não "o seu token não vale". */
    @ExceptionHandler(AdmissionCheckUnavailableException.class)
    ProblemDetail checkUnavailable(AdmissionCheckUnavailableException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Reserva indisponível", e.getMessage());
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

    @ExceptionHandler(EventDayNotFoundException.class)
    ProblemDetail eventDayNotFound(EventDayNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Sessão não encontrada", e.getMessage());
    }

    @ExceptionHandler(HoldNotFoundException.class)
    ProblemDetail holdNotFound(HoldNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Reserva não encontrada", e.getMessage());
    }

    /**
     * A reserva não está no estado que o comando pede. O estado atual vai em {@code holdStatus}: com ele,
     * o Checkout decide, por exemplo, estornar um pagamento aprovado para uma reserva expirada.
     */
    @ExceptionHandler(HoldNotActiveException.class)
    ProblemDetail holdNotActive(HoldNotActiveException e) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, "Reserva em outro estado", e.getMessage());
        problem.setProperty("holdStatus", e.status().name());
        return problem;
    }

    @ExceptionHandler(HoldNotReleasableException.class)
    ProblemDetail holdNotReleasable(HoldNotReleasableException e) {
        return problem(HttpStatus.CONFLICT, "Pagamento em andamento", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
