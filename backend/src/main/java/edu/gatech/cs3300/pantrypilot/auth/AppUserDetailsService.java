package edu.gatech.cs3300.pantrypilot.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

// Looks up accounts by email for Spring Security's password check.
@Service
public class AppUserDetailsService implements UserDetailsService {

	private final UserRepository users;

	public AppUserDetailsService(UserRepository users) {
		this.users = users;
	}

	@Override
	public UserDetails loadUserByUsername(String email) {
		return users.findByEmail(AuthController.normalizeEmail(email))
			.map(CurrentUser::of)
			.orElseThrow(() -> new UsernameNotFoundException("No account for " + email));
	}

}
