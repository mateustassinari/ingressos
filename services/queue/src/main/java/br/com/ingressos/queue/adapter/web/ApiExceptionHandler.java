package br.com.ingressos.queue.adapter.web;

import br.com.ingressos.queue.application.NotYourTurnException;
import br.com.ingressos.queue.application.QueuePausedException;
import br.com.ingressos.queue.application.SoldOutException;
import br.com.ingressos.queue.application.VerificationTokenReusedException;
import br.com.ingressos.queue.application.WaitingRoomClosedException;
import br.com.ingressos.shared.NotFoundException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Erros no formato Problem Details (RFC 9457), como nos outros serviços. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /** O horário vai junto, para a página mostrar quando voltar. */
    @ExceptionHandler
    ProblemDetail notOpenYet(WaitingRoomClosedException e) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, "Sala fechada", e.getMessage());
        problem.setProperty("opensAt", e.opensAt());
        return problem;
    }

    @ExceptionHandler
    ProblemDetail tokenReused(VerificationTokenReusedException e) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Verificação já usada", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail notYourTurn(NotYourTurnException e) {
        return problem(HttpStatus.CONFLICT, "Não é a sua vez", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail paused(QueuePausedException e) {
        return problem(HttpStatus.CONFLICT, "Fila parada", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail soldOut(SoldOutException e) {
        return problem(HttpStatus.CONFLICT, "Esgotado", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail notFound(NotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Não encontrado", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
