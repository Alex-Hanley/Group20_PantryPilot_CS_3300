package edu.gatech.cs3300.pantrypilot.auth;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

// The logged-in user as Spring Security sees it. It is stored in the session, so it holds
// only the id and email; the password hash is dropped once login succeeds.
public class CurrentUser implements UserDetails, CredentialsContainer {

	private final UUID id;
	private final String email;
	private String passwordHash;

	public CurrentUser(UUID id, String email, String passwordHash) {
		this.id = id;
		this.email = email;
		this.passwordHash = passwordHash;
	}

	public static CurrentUser of(AppUser user) {
		return new CurrentUser(user.getId(), user.getEmail(), user.getPasswordHash());
	}

	public UUID id() {
		return id;
	}

	@Override
	public String getUsername() {
		return email;
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of();
	}

	@Override
	public void eraseCredentials() {
		passwordHash = null;
	}

}
