package br.com.ingressos.fakepsp.application;

import br.com.ingressos.fakepsp.domain.Charge;

/** Porta: avisa o cliente do PSP que uma cobrança foi decidida. */
public interface WebhookNotifier {

    void send(Charge decided);
}
