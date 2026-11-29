package edu.gatech.cs3300.pantrypilot.auth;

import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import edu.gatech.cs3300.pantrypilot.common.ApiException;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService;
import edu.gatech.cs3300.pantrypilot.household.HouseholdService.HouseholdSummary;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Register, log in, "who am I", and the CSRF cookie. Logout is handled by Spring Security (POST /api/auth/logout).
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	// bcrypt only uses the first 72 bytes of a password, so longer ones are rejected.
	public record RegisterRequest(
		@NotBlank @Email @Size(max = 254) String email,
		@NotBlank @Size(min = 8, max = 72) String password,
		@NotBlank @Size(max = 50) String displayName) {
	}

	public record LoginRequest(@NotBlank String email, @NotBlank String password) {
	}

	// household is null until the user creates (or later, joins) one.
	public record MeResponse(UUID id, String email, String displayName, HouseholdSummary household) {
	}

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final AuthenticationManager authenticationManager;
	private final SecurityContextRepository contextRepository;
	private final HouseholdService households;
	private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

	public AuthController(UserRepository users, PasswordEncoder passwordEncoder, AuthenticationManager authenticationManager,
			SecurityContextRepository contextRepository, HouseholdService households) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.contextRepository = contextRepository;
		this.households = households;
	}

	static String normalizeEmail(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}

	// Creates the account and logs the new user in.
	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	MeResponse register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
		String email = normalizeEmail(body.email());
		if (users.existsByEmail(email)) {
			throw ApiException.conflict("An account with this email already exists.");
		}
		AppUser user = users.save(new AppUser(email, body.displayName().trim(), passwordEncoder.encode(body.password())));
		CurrentUser principal = new CurrentUser(user.getId(), user.getEmail(), null);
		startSession(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()), request, response);
		return describe(user);
	}

	// The same message for an unknown email and a wrong password, so it does not reveal which accounts exist.
	@PostMapping("/login")
	MeResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication;
		try {
			authentication = authenticationManager.authenticate(
				UsernamePasswordAuthenticationToken.unauthenticated(normalizeEmail(body.email()), body.password()));
		}
		catch (AuthenticationException e) {
			throw ApiException.unauthorized("Email or password is incorrect.");
		}
		startSession(authentication, request, response);
		CurrentUser principal = (CurrentUser) authentication.getPrincipal();
		return describe(users.findById(principal.id()).orElseThrow());
	}

	// Makes sure the browser has the XSRF-TOKEN cookie. The frontend calls this once at
	// startup, then copies the cookie's value into the X-XSRF-TOKEN header of every change.
	@GetMapping("/csrf")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void csrf(CsrfToken token) {
		token.getToken(); // reading the token is what makes Spring Security write the cookie
	}

	@GetMapping("/me")
	MeResponse me(@AuthenticationPrincipal CurrentUser principal) {
		return describe(users.findById(principal.id()).orElseThrow(() -> ApiException.unauthorized("Please log in again.")));
	}

	private MeResponse describe(AppUser user) {
		return new MeResponse(user.getId(), user.getEmail(), user.getDisplayName(), households.summaryFor(user.getId()).orElse(null));
	}

	// Stores the login in the session. The session id is replaced at login so an id
	// planted before login (session fixation) cannot be used afterwards.
	private void startSession(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
		request.getSession();
		request.changeSessionId();
		SecurityContext context = contextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		contextHolder.setContext(context);
		contextRepository.saveContext(context, request, response);
	}

}
