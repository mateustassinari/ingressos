package br.com.ingressos.demo.application;

/** A cena não pôde começar: um serviço não respondeu ou o estoque não chegou ao Inventário. */
public class SceneFailedException extends RuntimeException {

    public SceneFailedException(String message) {
        super(message);
    }

    public SceneFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
