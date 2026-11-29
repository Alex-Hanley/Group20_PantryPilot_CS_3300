package edu.gatech.cs3300.pantrypilot.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

import edu.gatech.cs3300.pantrypilot.TestcontainersConfiguration;

// Black-box API tests: the full application runs against a real PostgreSQL container and
// requests go through the real security filters. Every test registers fresh users with
// unique emails, so tests never share data and need no cleanup.
//
// CSRF works exactly as in the browser: fetch the XSRF-TOKEN cookie, then send its value
// back in the X-XSRF-TOKEN header. (Spring's csrf() test helper is avoided on purpose: it
// replaces the real token repository for later tests too.)
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
abstract class ApiTestSupport {

	@Autowired
	MockMvc mvc;

	static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

	private Cookie csrfCookie;

	// Adds the CSRF cookie and matching header, as the frontend will.
	MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
		if (csrfCookie == null) {
			csrfCookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		}
		return request.cookie(csrfCookie).header("X-XSRF-TOKEN", csrfCookie.getValue());
	}

	// A JSON change request with a valid CSRF token.
	MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) throws Exception {
		return withCsrf(request).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	MockHttpSession register(String email, String password, String displayName) throws Exception {
		return (MockHttpSession) mvc.perform(json(post("/api/auth/register"),
				"""
				{"email": "%s", "password": "%s", "displayName": "%s"}""".formatted(email, password, displayName)))
			.andExpect(status().isCreated())
			.andReturn().getRequest().getSession(false);
	}

	MockHttpSession userWithHousehold(String displayName) throws Exception {
		MockHttpSession session = register(uniqueEmail(), "correct horse battery", displayName);
		mvc.perform(json(post("/api/households"), "{\"name\": \"%s's home\"}".formatted(displayName)).session(session))
			.andExpect(status().isCreated());
		return session;
	}

	static <T> T read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

}
