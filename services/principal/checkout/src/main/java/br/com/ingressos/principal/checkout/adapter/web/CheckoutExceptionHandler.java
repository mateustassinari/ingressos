package br.com.ingressos.principal.checkout.adapter.web;

import br.com.ingressos.principal.checkout.application.OrderForHoldExistsException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Os erros próprios do Checkout. Os comuns (regra de negócio, não encontrado, JSON inválido) ficam com o
 * tratamento geral do principal.
 */
@RestControllerAdvice(assignableTypes = OrderController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class CheckoutExceptionHandler {

    @ExceptionHandler(OrderForHoldExistsException.class)
    ProblemDetail orderExists(OrderForHoldExistsException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Pedido já existe");
        return problem;
    }
}
