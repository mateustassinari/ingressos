package br.com.ingressos.fakepsp.adapter.web;

import br.com.ingressos.fakepsp.application.ChargeNotFoundException;
import br.com.ingressos.fakepsp.application.PspDownException;
import br.com.ingressos.fakepsp.application.PspService;
import br.com.ingressos.fakepsp.domain.Behavior;
import br.com.ingressos.fakepsp.domain.Charge;
import br.com.ingressos.fakepsp.domain.ChargeStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A API do PSP falso: cobrar, consultar, estornar e, para testes e demonstrações, mudar o comportamento. */
@RestController
class PspController {

    private final PspService psp;

    PspController(PspService psp) {
        this.psp = psp;
    }

    @PostMapping("/charges")
    @ResponseStatus(HttpStatus.CREATED)
    ChargeResponse charge(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody ChargeRequest body) {
        return ChargeResponse.from(psp.charge(key, body.reference(), body.amountCents()));
    }

    @GetMapping("/charges/{id}")
    ChargeResponse find(@PathVariable String id) {
        return ChargeResponse.from(psp.find(id));
    }

    @PostMapping("/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, String> refund(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody RefundRequest body) {
        return Map.of("refundId", psp.refund(key, body.chargeId()), "status", "SUCCEEDED");
    }

    /** Se o PSP está no ar, sem cobrar ninguém. */
    @GetMapping("/health")
    Map<String, String> health() {
        psp.requireUp();
        return Map.of("status", "UP");
    }

    /** Derruba o PSP inteiro, ou o traz de volta. */
    @PostMapping("/admin/outage")
    OutageRequest outage(@Valid @RequestBody OutageRequest body) {
        psp.setDown(body.down());
        return body;
    }

    /** Muda o comportamento das próximas cobranças. */
    @PostMapping("/admin/behavior")
    BehaviorRequest behave(@Valid @RequestBody BehaviorRequest body) {
        psp.behave(new Behavior(body.decision(), body.immediate(), Duration.ofMillis(body.webhookDelayMillis()),
                body.sendWebhook()));
        return body;
    }

    @ExceptionHandler(ChargeNotFoundException.class)
    ProblemDetail notFound(ChargeNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(PspDownException.class)
    ProblemDetail down(PspDownException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    record OutageRequest(@NotNull Boolean down) {
    }

    record ChargeRequest(@NotBlank String reference, @Positive long amountCents) {
    }

    record RefundRequest(@NotBlank String chargeId, @Positive long amountCents) {
    }

    record BehaviorRequest(@NotNull ChargeStatus decision, boolean immediate, @PositiveOrZero long webhookDelayMillis,
            boolean sendWebhook) {
    }

    record ChargeResponse(String id, String reference, long amountCents, String status) {

        static ChargeResponse from(Charge charge) {
            return new ChargeResponse(charge.id(), charge.reference(), charge.amountCents(), charge.status().name());
        }
    }
}
