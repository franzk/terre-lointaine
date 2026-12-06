package fr.tlne.api.universe;

import fr.tlne.api.auth.OwnerPrincipal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Univers administrés par le propriétaire connecté (un seul en V1). */
@RestController
@RequestMapping("/api/admin/universes")
public class UniverseAdminController {

    private final UniverseAccess access;

    public UniverseAdminController(UniverseAccess access) {
        this.access = access;
    }

    @GetMapping
    public List<UniverseAccess.OwnedUniverse> list(@AuthenticationPrincipal OwnerPrincipal owner) {
        return access.listOwned(owner);
    }
}
