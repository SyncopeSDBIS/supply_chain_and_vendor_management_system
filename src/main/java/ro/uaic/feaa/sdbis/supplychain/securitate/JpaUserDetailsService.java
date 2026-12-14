package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Serviciu clasic Spring Security UserDetailsService conectat la baza de date JPA (Bonus 2).
 */
@Service
public class JpaUserDetailsService implements UserDetailsService {

    private final UserAccountRepository userAccountRepository;

    public JpaUserDetailsService(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userAccountRepository.findByUsername(username != null ? username.trim() : "")
                .map(UserDetailsAdapter::new)
                .orElseThrow(() -> new UsernameNotFoundException("Utilizatorul '" + username + "' nu a fost gasit in sistem."));
    }
}
