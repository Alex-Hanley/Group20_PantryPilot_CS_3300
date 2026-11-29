package edu.gatech.cs3300.pantrypilot.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class AuthApiTests extends ApiTestSupport {

	@Test
	void registeringLogsInWithoutExposingThePassword() throws Exception {
		String email = uniqueEmail();
		MockHttpSession session = register(email, "correct horse battery", "Sam");

		mvc.perform(get("/api/auth/me").session(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.displayName").value("Sam"))
			.andExpect(jsonPath("$.household").doesNotExist())
			.andExpect(jsonPath("$.password").doesNotExist())
			.andExpect(jsonPath("$.passwordHash").doesNotExist());
	}

	@Test
	void emailsAreUniqueIgnoringCase() throws Exception {
		String email = uniqueEmail();
		register(email, "correct horse battery", "Sam");
		mvc.perform(json(post("/api/auth/register"),
				"{\"email\": \"%s\", \"password\": \"another password\", \"displayName\": \"Sam 2\"}".formatted(email.toUpperCase())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("An account with this email already exists."));
	}

	@Test
	void invalidRegistrationsListTheProblemFields() throws Exception {
		mvc.perform(json(post("/api/auth/register"), "{\"email\": \"not-an-email\", \"password\": \"short\", \"displayName\": \"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").exists())
			.andExpect(jsonPath("$.errors.password").exists())
			.andExpect(jsonPath("$.errors.displayName").exists());
	}

	@Test
	void loginWorksWithAnyEmailCaseAndFailsWithTheSameMessageForBadPasswordsAndUnknownEmails() throws Exception {
		String email = uniqueEmail();
		register(email, "correct horse battery", "Sam");

		MockHttpSession session = (MockHttpSession) mvc.perform(json(post("/api/auth/login"),
				"{\"email\": \"%s\", \"password\": \"correct horse battery\"}".formatted(email.toUpperCase())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email))
			.andReturn().getRequest().getSession(false);
		mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());

		for (String body : new String[] {
				"{\"email\": \"%s\", \"password\": \"wrong password\"}".formatted(email),
				"{\"email\": \"%s\", \"password\": \"correct horse battery\"}".formatted(uniqueEmail()) }) {
			mvc.perform(json(post("/api/auth/login"), body))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.detail").value("Email or password is incorrect."));
		}
	}

	@Test
	void loggingInGivesANewSessionId() throws Exception {
		String email = uniqueEmail();
		register(email, "correct horse battery", "Sam");
		MockHttpSession before = new MockHttpSession();
		String idBefore = before.getId();

		MockHttpSession after = (MockHttpSession) mvc.perform(json(post("/api/auth/login"),
				"{\"email\": \"%s\", \"password\": \"correct horse battery\"}".formatted(email)).session(before))
			.andExpect(status().isOk())
			.andReturn().getRequest().getSession(false);
		assertThat(after.getId()).isNotEqualTo(idBefore);
	}

	@Test
	void theApiRequiresLoginExceptHealthRegisterAndLogin() throws Exception {
		mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/items")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/health")).andExpect(status().isOk());
	}

	@Test
	void loggingOutEndsTheSession() throws Exception {
		MockHttpSession session = register(uniqueEmail(), "correct horse battery", "Sam");
		mvc.perform(json(post("/api/auth/logout"), "").session(session)).andExpect(status().isNoContent());
		mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
	}

	@Test
	void changesWithoutACsrfTokenAreRejected() throws Exception {
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"%s\", \"password\": \"correct horse battery\", \"displayName\": \"Sam\"}".formatted(uniqueEmail())))
			.andExpect(status().isForbidden());
	}

	// The real browser flow, without the test helper that fakes a CSRF token: fetch the
	// cookie, then echo its value in the X-XSRF-TOKEN header.
	@Test
	void theCsrfCookieLetsTheFrontendMakeChanges() throws Exception {
		Cookie token = mvc.perform(get("/api/auth/csrf"))
			.andExpect(status().isNoContent())
			.andExpect(cookie().httpOnly("XSRF-TOKEN", false))
			.andReturn().getResponse().getCookie("XSRF-TOKEN");
		String body = "{\"email\": \"%s\", \"password\": \"correct horse battery\", \"displayName\": \"Sam\"}";

		mvc.perform(post("/api/auth/register").cookie(token).header("X-XSRF-TOKEN", token.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(body.formatted(uniqueEmail())))
			.andExpect(status().isCreated());
		mvc.perform(post("/api/auth/register").cookie(token).header("X-XSRF-TOKEN", "wrong")
				.contentType(MediaType.APPLICATION_JSON).content(body.formatted(uniqueEmail())))
			.andExpect(status().isForbidden());
	}

}
