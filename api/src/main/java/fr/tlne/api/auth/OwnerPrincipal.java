package fr.tlne.api.auth;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Propriétaire connecté. Porte son identifiant : les futurs contrôleurs d'administration
 * filtrent sur universe.owner_id avec {@code @AuthenticationPrincipal OwnerPrincipal owner}.
 *
 * <p>Sérialisé (Java) dans la session en base : changer cette classe, ou monter Spring Security
 * de version majeure, impose de vider la table spring_session au déploiement (voir deploy/SETUP.md).
 */
public final class OwnerPrincipal implements UserDetails, CredentialsContainer, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
    private static final List<GrantedAuthority> AUTHORITIES = List.of(new SimpleGrantedAuthority("ROLE_OWNER"));

    private final UUID id;
    private final String username;
    private String passwordHash;

    public OwnerPrincipal(UUID id, String username, String passwordHash) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
    }

    public UUID id() { return id; }

    @Override public String getUsername() { return username; }
    @Override public String getPassword() { return passwordHash; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() { return AUTHORITIES; }

    /** Appelé après la connexion : le haché ne part pas dans la session stockée. */
    @Override public void eraseCredentials() { passwordHash = null; }
}
