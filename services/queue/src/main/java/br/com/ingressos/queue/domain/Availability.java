package br.com.ingressos.queue.domain;

/**
 * Quantas vagas a sessão ainda tem, segundo o último aviso do Inventário. Pode estar um ou dois segundos atrasado.
 *
 * @param available livres agora
 * @param mayReturn reservadas e ainda não pagas: podem voltar
 */
public record Availability(int available, int mayReturn) {

    public Availability {
        if (available < 0 || mayReturn < 0) {
            throw new IllegalArgumentException("Quantidade de vagas negativa");
        }
    }

    /** Nenhuma livre agora, mas podem voltar algumas. */
    public boolean noneNow() {
        return available == 0;
    }

    /** Todas vendidas: nenhuma volta. */
    public boolean soldOut() {
        return available == 0 && mayReturn == 0;
    }

    /**
     * Quantas pessoas da fila ainda têm chance quando não há vaga livre. Mais de uma por vaga, porque nem todas aparecem
     * ou compram.
     */
    public long peopleWithAChance(int peoplePerTicket) {
        return (long) mayReturn * peoplePerTicket;
    }
}
