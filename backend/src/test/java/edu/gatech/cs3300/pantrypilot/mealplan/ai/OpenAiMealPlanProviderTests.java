package edu.gatech.cs3300.pantrypilot.mealplan.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpServer;

import edu.gatech.cs3300.pantrypilot.mealplan.MealPlan;
import edu.gatech.cs3300.pantrypilot.mealplan.MealPlanRequest;
import edu.gatech.cs3300.pantrypilot.mealplan.MealType;
import edu.gatech.cs3300.pantrypilot.mealplan.RecipeIngredient;
import edu.gatech.cs3300.pantrypilot.mealplan.TestPlans;
import edu.gatech.cs3300.pantrypilot.mealplan.ai.ProviderException.Kind;
import edu.gatech.cs3300.pantrypilot.mealplan.validation.Violation;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Tests the OpenAI adapter against a local fake server (JDK HttpServer), so they cover the
// real HTTP path, timeouts included, without network access or an API key.
class OpenAiMealPlanProviderTests {

	private static final String KEY = "sk-test-not-a-real-key";

	private final JsonMapper json = JsonMapper.builder().build();
	private final MealPlanRequest request = TestPlans.request();
	private final List<Map<String, String>> received = new ArrayList<>();

	private HttpServer server;
	private int status;
	private String reply;
	private long delayMillis;

	@BeforeEach
	void startFakeOpenAi() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newCachedThreadPool());
		server.createContext("/v1/chat/completions", exchange -> {
			received.add(Map.of(
				"auth", String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")),
				"body", new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
			try {
				Thread.sleep(delayMillis);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			} catch (IOException ignored) {
				// The client gave up (timeout test).
			}
		});
		server.start();
		status = 200;
		delayMillis = 0;
	}

	@AfterEach
	void stopFakeOpenAi() {
		server.stop(0);
	}

	private OpenAiMealPlanProvider provider(String key, Duration timeout) {
		String baseUrl = "http://127.0.0.1:%d/v1".formatted(server.getAddress().getPort());
		return new OpenAiMealPlanProvider(new AiProperties(key, "test-model", baseUrl, timeout), json);
	}

	private OpenAiMealPlanProvider provider() {
		return provider(KEY, Duration.ofSeconds(5));
	}

	// A Chat Completions reply whose message content is the given text.
	private String completion(String content, String finishReason) {
		return json.writeValueAsString(Map.of("choices", List.of(Map.of(
			"finish_reason", finishReason,
			"message", Map.of("role", "assistant", "content", content)))));
	}

	private JsonNode sentBody(int index) {
		return json.readTree(received.get(index).get("body"));
	}

	@Test
	void proposeSendsAStrictSchemaRequestAndReadsThePlan() {
		MealPlan expected = TestPlans.validFor(request);
		reply = completion(json.writeValueAsString(expected), "stop");

		MealPlan plan = provider().propose(request);

		assertThat(plan).isEqualTo(expected);
		assertThat(received).hasSize(1);
		assertThat(received.get(0).get("auth")).isEqualTo("Bearer " + KEY);
		JsonNode body = sentBody(0);
		assertThat(body.path("model").asString()).isEqualTo("test-model");
		assertThat(body.path("response_format").path("type").asString()).isEqualTo("json_schema");
		assertThat(body.path("response_format").path("json_schema").path("strict").asBoolean()).isTrue();
		assertThat(body.path("messages")).hasSize(2);
		assertThat(body.path("messages").path(0).path("role").asString()).isEqualTo("system");
		assertThat(body.path("messages").path(1).path("content").asString())
			.contains("Exactly 5 days", "LUNCH, DINNER", "exactly 2 servings", "at most 30 minutes", "\"peanut\"", "\"Italian\"");
	}

	@Test
	void repairSendsThePreviousAnswerAndTheViolations() {
		reply = completion(json.writeValueAsString(TestPlans.validFor(request)), "stop");

		provider().repair(request, "{\"days\": []}", List.of(new Violation("days", "must contain exactly 5 days, found 0")));

		JsonNode messages = sentBody(0).path("messages");
		assertThat(messages).hasSize(4);
		assertThat(messages.path(2).path("role").asString()).isEqualTo("assistant");
		assertThat(messages.path(2).path("content").asString()).isEqualTo("{\"days\": []}");
		assertThat(messages.path(3).path("role").asString()).isEqualTo("user");
		assertThat(messages.path(3).path("content").asString()).contains("- days: must contain exactly 5 days, found 0");
	}

	@Test
	void theSchemaMatchesTheJavaModels() {
		JsonNode meal = OpenAiMealPlanProvider.loadSchema(json).path("properties").path("days").path("items")
			.path("properties").path("meals").path("items");
		List<String> mealTypes = new ArrayList<>();
		meal.path("properties").path("mealType").path("enum").forEach(node -> mealTypes.add(node.asString()));
		List<String> units = new ArrayList<>();
		meal.path("properties").path("recipe").path("properties").path("ingredients").path("items")
			.path("properties").path("unit").path("enum").forEach(node -> units.add(node.asString()));

		assertThat(mealTypes).containsExactly(java.util.Arrays.stream(MealType.values()).map(Enum::name).toArray(String[]::new));
		assertThat(units).isEqualTo(RecipeIngredient.UNITS);
	}

	// Credentials

	@Test
	void withoutAKeyItFailsBeforeCallingTheProvider() {
		assertThatThrownBy(() -> provider(" ", Duration.ofSeconds(5)).propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_CONFIGURED))
			.hasMessage("AI meal planning is not set up on this server.");
		assertThat(received).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = { 401, 403 })
	void rejectedCredentialsAreAConfigurationProblem(int code) {
		status = code;
		reply = "{\"error\": {\"message\": \"Incorrect API key provided\"}}";
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_CONFIGURED))
			.hasMessage("The AI provider rejected this server's credentials.");
	}

	// Provider failures

	@ParameterizedTest
	@ValueSource(ints = { 429, 500, 503 })
	void serverErrorsAndRateLimitsAreUnavailable(int code) {
		status = code;
		reply = "{\"error\": {\"message\": \"busy\"}}";
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNAVAILABLE))
			.hasMessageContaining("HTTP " + code)
			.message().doesNotContain(KEY);
	}

	@Test
	void aSlowProviderTimesOut() {
		delayMillis = 2_000;
		reply = completion("{}", "stop");
		assertThatThrownBy(() -> provider(KEY, Duration.ofMillis(300)).propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TIMEOUT))
			.hasMessage("The AI provider did not answer in time. Try again shortly.");
	}

	@Test
	void anUnreachableProviderIsUnavailable() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		AiProperties properties = new AiProperties(KEY, "test-model", "http://127.0.0.1:%d/v1".formatted(closedPort), Duration.ofSeconds(2));
		assertThatThrownBy(() -> new OpenAiMealPlanProvider(properties, json).propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNAVAILABLE))
			.hasMessage("Could not reach the AI provider. Try again shortly.");
	}

	// Malformed responses

	@Test
	void aReplyThatIsNotJsonIsMalformed() {
		reply = "<html>Bad gateway</html>";
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> {
				assertThat(e.kind()).isEqualTo(Kind.MALFORMED_RESPONSE);
				assertThat(e.rawResponse()).isEqualTo(reply);
			})
			.hasMessage("The AI provider's reply was not JSON.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"choices\": []}", "{\"choices\": [{\"message\": {\"content\": null}}]}" })
	void aReplyWithoutContentIsMalformed(String body) {
		reply = body;
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.MALFORMED_RESPONSE))
			.hasMessage("The AI provider's reply did not contain a plan.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "Sure! Here is your plan: ...", "[1, 2, 3]", "{\"days\": [{\"day\": \"Monday\"}]}" })
	void contentThatIsNotAPlanIsMalformedAndKeptForRepair(String content) {
		reply = completion(content, "stop");
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> {
				assertThat(e.kind()).isEqualTo(Kind.MALFORMED_RESPONSE);
				assertThat(e.rawResponse()).isEqualTo(content);
			})
			.hasMessage("The AI provider's plan was not in the expected format.");
	}

	@Test
	void aTruncatedPlanIsMalformed() {
		reply = completion("{\"days\": [{\"day\": 1, \"meals\": [", "length");
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.MALFORMED_RESPONSE))
			.hasMessage("The AI provider's plan was cut off before it was complete.");
	}

	@Test
	void aRefusalIsReportedWithTheModelsReason() {
		reply = "{\"choices\": [{\"finish_reason\": \"stop\", \"message\": {\"content\": null, \"refusal\": \"I can't help with that.\"}}]}";
		assertThatThrownBy(() -> provider().propose(request))
			.isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.REFUSED))
			.hasMessage("The AI model declined to make this plan: I can't help with that.");
	}

	@Test
	void validJsonWithMissingFieldsIsReturnedForTheValidatorToJudge() {
		reply = completion("{\"days\": [{\"day\": 1, \"meals\": []}]}", "stop");
		assertThat(provider().propose(request).days()).hasSize(1);
	}

}
