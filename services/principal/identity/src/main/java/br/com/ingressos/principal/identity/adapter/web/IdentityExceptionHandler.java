package br.com.ingressos.principal.identity.adapter.web;

import br.com.ingressos.principal.identity.application.AccountAlreadyExistsException;
import br.com.ingressos.principal.identity.application.CpfVerificationUnavailableException;
import br.com.ingressos.principal.identity.application.InvalidCredentialsException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Os erros próprios da Identidade. Os comuns ficam com o tratamento geral do principal. */
@RestControllerAdvice(assignableTypes = AccountController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class IdentityExceptionHandler {

    @ExceptionHandler
    ProblemDetail alreadyExists(AccountAlreadyExistsException e) {
        return problem(HttpStatus.CONFLICT, "Conta já existe", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail invalidCredentials(InvalidCredentialsException e) {
        return problem(HttpStatus.UNAUTHORIZED, "Login recusado", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail verificationUnavailable(CpfVerificationUnavailableException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Verificação indisponível", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
