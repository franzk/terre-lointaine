package fr.tlne.api.common;

/** Saisie d'administration refusée : réponse 422 avec un message affiché tel quel (AdminErrorHandler). */
public class InvalidInputException extends RuntimeException {

    public InvalidInputException(String message) {
        super(message);
    }
}
