package edu.gatech.cs3300.pantrypilot.mealplan.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Adapter: makes the OpenAI Chat Completions API look like a MealPlanProvider.
//
// - Structured output: the request includes a strict JSON schema (resources/ai/meal-plan-schema.json),
//   so the model's answer is JSON in the MealPlan shape.
// - Credentials stay on the server: the key is read from configuration (OPENAI_API_KEY) and
//   sent only in the Authorization header. It never reaches the browser or an error message.
// - Every call has a timeout (pantrypilot.ai.timeout) for both connecting and the response.
// - Every failure becomes a ProviderException with a Kind the workflow can act on.
@Component
@EnableConfigurationProperties(AiProperties.class)
public class OpenAiMealPlanProvider implements MealPlanProvider {

	// How much of a bad answer to keep for the repair prompt.
	static final int MAX_RAW_RESPONSE = 30_000;

	private final AiProperties properties;
	private final JsonMapper json;
	private final RestClient http;
	private final JsonNode schema;

	public OpenAiMealPlanProvider(AiProperties properties, JsonMapper json) {
		this.properties = properties;
		this.json = json;
		HttpClient client = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
		requests.setReadTimeout(properties.timeout());
		this.http = RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requests).build();
		this.schema = loadSchema(json);
	}

	@Override
	public MealPlan propose(MealPlanRequest request) {
		return complete(List.of(
			message("system", MealPlanPrompts.SYSTEM),
			message("user", MealPlanPrompts.plan(request))));
	}

	@Override
	public MealPlan repair(MealPlanRequest request, String previousResponse, List<Violation> violations) {
		return complete(List.of(
			message("system", MealPlanPrompts.SYSTEM),
			message("user", MealPlanPrompts.plan(request)),
			message("assistant", truncate(previousResponse == null ? "" : previousResponse)),
			message("user", MealPlanPrompts.repair(violations))));
	}

	private MealPlan complete(List<Map<String, String>> messages) {
		if (!properties.hasApiKey()) {
			throw new ProviderException(Kind.NOT_CONFIGURED, "AI meal planning is not set up on this server.");
		}
		Map<String, Object> body = Map.of(
			"model", properties.model(),
			"messages", messages,
			"response_format", Map.of("type", "json_schema",
				"json_schema", Map.of("name", "meal_plan", "strict", true, "schema", schema)));
		return readPlan(send(json.writeValueAsString(body)));
	}

	private String send(String body) {
		try {
			return http.post().uri("/chat/completions")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				.body(String.class);
		} catch (RestClientResponseException e) {
			int status = e.getStatusCode().value();
			if (status == 401 || status == 403) {
				throw new ProviderException(Kind.NOT_CONFIGURED, "The AI provider rejected this server's credentials.", null, e);
			}
			throw new ProviderException(Kind.UNAVAILABLE, "The AI provider is unavailable right now (HTTP %d). Try again shortly.".formatted(status), null, e);
		} catch (ResourceAccessException e) {
			if (isTimeout(e)) {
				throw new ProviderException(Kind.TIMEOUT, "The AI provider did not answer in time. Try again shortly.", null, e);
			}
			throw new ProviderException(Kind.UNAVAILABLE, "Could not reach the AI provider. Try again shortly.", null, e);
		}
	}

	// Unwraps the Chat Completions envelope: choices[0].message.content holds the plan as a
	// JSON string, or choices[0].message.refusal explains why the model declined.
	private MealPlan readPlan(String body) {
		JsonNode root;
		try {
			root = json.readTree(body == null ? "" : body);
		} catch (JacksonException e) {
			throw malformed("The AI provider's reply was not JSON.", body, e);
		}
		JsonNode choice = root.path("choices").path(0);
		JsonNode message = choice.path("message");
		if (message.path("refusal").isString()) {
			throw new ProviderException(Kind.REFUSED, "The AI model declined to make this plan: " + truncate(message.path("refusal").asString(), 200));
		}
		JsonNode content = message.path("content");
		if (!content.isString()) {
			throw malformed("The AI provider's reply did not contain a plan.", body, null);
		}
		if (choice.path("finish_reason").isString() && "length".equals(choice.path("finish_reason").asString())) {
			throw malformed("The AI provider's plan was cut off before it was complete.", content.asString(), null);
		}
		try {
			return json.readValue(content.asString(), MealPlan.class);
		} catch (JacksonException e) {
			throw malformed("The AI provider's plan was not in the expected format.", content.asString(), e);
		}
	}

	private static ProviderException malformed(String message, String raw, Throwable cause) {
		return new ProviderException(Kind.MALFORMED_RESPONSE, message, raw == null ? null : truncate(raw), cause);
	}

	private static boolean isTimeout(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause()) {
			if (t instanceof HttpTimeoutException || t instanceof SocketTimeoutException) {
				return true;
			}
		}
		return false;
	}

	private static Map<String, String> message(String role, String content) {
		return Map.of("role", role, "content", content);
	}

	private static String truncate(String text) {
		return truncate(text, MAX_RAW_RESPONSE);
	}

	private static String truncate(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max);
	}

	static JsonNode loadSchema(JsonMapper json) {
		try (InputStream in = new ClassPathResource("ai/meal-plan-schema.json").getInputStream()) {
			return json.readTree(in);
		} catch (IOException e) {
			throw new UncheckedIOException("Missing ai/meal-plan-schema.json", e);
		}
	}

}
