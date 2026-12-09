package fr.tlne.api.common;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Réponse commune aux saisies refusées : 422 et { "message": … } (lu par le front, admin). Limité aux
 * contrôleurs d'administration : une route publique ne renvoie jamais ce message.
 */
@RestControllerAdvice(annotations = AdminApi.class)
public class AdminErrorHandler {

    @ExceptionHandler(InvalidInputException.class)
    ResponseEntity<Map<String, String>> invalid(InvalidInputException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(Map.of("message", e.getMessage()));
    }
}
