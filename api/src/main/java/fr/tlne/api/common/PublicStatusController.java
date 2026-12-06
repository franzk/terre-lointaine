package fr.tlne.api.common;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Point de contrôle public minimal, utilisé par le front pour vérifier la chaîne Nuxt → API. */
@RestController
@RequestMapping("/api/public")
public class PublicStatusController {

    public record Status(String service, String status) {}

    @GetMapping("/status")
    public Status status() {
        return new Status("terre-lointaine-api", "ok");
    }
}
