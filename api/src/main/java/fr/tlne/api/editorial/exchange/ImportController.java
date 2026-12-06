package fr.tlne.api.editorial.exchange;

import fr.tlne.api.auth.OwnerPrincipal;
import fr.tlne.api.universe.UniverseAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Import d'un lot JSON (contrat d'import 1.0). Le corps de la requête est le fichier JSON tel quel.
 *
 * <p>POST …/import/preview : aperçu sans écriture (200, même si le lot est invalide).
 * POST …/import?revision=N : confirmation. 200 importé ; 422 lot invalide (rapport en corps) ;
 * 409 l'état a changé depuis l'aperçu ; 413 fichier trop gros ; 404 univers inconnu ou d'un autre propriétaire.
 */
@RestController
@RequestMapping("/api/admin/universes/{universeId}/import")
public class ImportController {

    private final UniverseAccess access;
    private final ImportService imports;

    public ImportController(UniverseAccess access, ImportService imports) {
        this.access = access;
        this.imports = imports;
    }

    @PostMapping(path = "/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ImportReport preview(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                                HttpServletRequest request) throws IOException {
        access.requireOwned(owner, universeId);
        return imports.preview(universeId, readBody(request));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ImportReport> apply(@AuthenticationPrincipal OwnerPrincipal owner,
                                              @PathVariable String universeId, @RequestParam long revision,
                                              HttpServletRequest request) throws IOException {
        access.requireOwned(owner, universeId);
        ImportReport report = imports.apply(universeId, readBody(request), revision);
        return ResponseEntity.status(report.applied() ? HttpStatus.OK : HttpStatus.UNPROCESSABLE_CONTENT).body(report);
    }

    @ExceptionHandler(ImportService.StaleRevisionException.class)
    ResponseEntity<Void> stale() {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    /** Lecture bornée : un corps sans Content-Length ne peut pas dépasser la limite non plus. */
    private static byte[] readBody(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > ImportService.MAX_BYTES) throw tooLarge();
        try (InputStream in = request.getInputStream()) {
            byte[] body = in.readNBytes(ImportService.MAX_BYTES + 1);
            if (body.length > ImportService.MAX_BYTES) throw tooLarge();
            return body;
        }
    }

    private static ResponseStatusException tooLarge() {
        return new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
    }
}
