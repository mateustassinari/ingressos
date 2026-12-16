package br.com.ingressos.demo.adapter.web;

import br.com.ingressos.demo.application.SceneFailedException;
import br.com.ingressos.demo.application.SceneNotFoundException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Erros no formato Problem Details (RFC 9457); a página mostra o {@code detail}. */
@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(SceneFailedException.class)
    ProblemDetail sceneFailed(SceneFailedException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "A cena não começou", e.getMessage());
    }

    @ExceptionHandler(SceneNotFoundException.class)
    ProblemDetail sceneNotFound(SceneNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Cena não encontrada", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
