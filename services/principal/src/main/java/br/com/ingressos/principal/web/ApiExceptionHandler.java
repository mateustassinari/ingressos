package br.com.ingressos.principal.web;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.NotFoundException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Traduz as exceções para respostas HTTP no formato padrão de erro (RFC 9457, Problem Details).
 * Os erros do próprio Spring (JSON inválido, campo obrigatório) vêm da classe mãe, no mesmo formato.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /** Pedido bem formado, mas que fere uma regra de negócio: 422. */
    @ExceptionHandler(DomainRuleViolation.class)
    ProblemDetail domainRule(DomainRuleViolation e) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Regra de negócio violada", e.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Não encontrado", e.getMessage());
    }

    /** Outra requisição mudou o mesmo recurso ao mesmo tempo (lock otimista ou índice único): 409. */
    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, DataIntegrityViolationException.class})
    ProblemDetail conflict(RuntimeException e) {
        return problem(HttpStatus.CONFLICT, "Conflito",
                "O recurso foi alterado por outra requisição ao mesmo tempo. Busque de novo e repita.");
    }

    // detail pode ser nulo: Throwable.getMessage() não garante mensagem.
    private static ProblemDetail problem(HttpStatus status, String title, @Nullable String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
