package fr.tlne.api.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Charge le propriétaire pour Spring Security. */
@Service
public class OwnerUserDetailsService implements UserDetailsService {

    private final OwnerRepository owners;

    public OwnerUserDetailsService(OwnerRepository owners) {
        this.owners = owners;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return owners.findByUsername(username)
            .map(owner -> new OwnerPrincipal(owner.getId(), owner.getUsername(), owner.getPasswordHash()))
            .orElseThrow(() -> new UsernameNotFoundException("Compte inconnu"));
    }
}
