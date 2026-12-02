package edu.gatech.cs3300.pantrypilot.mealplan.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

// AI provider settings (pantrypilot.ai.* in application.properties). The API key comes only
// from the OPENAI_API_KEY environment variable (Secret Manager on Cloud Run) and is never
// committed or logged.
@ConfigurationProperties("pantrypilot.ai")
public record AiProperties(String apiKey, String model, String baseUrl, Duration timeout) {

	public boolean hasApiKey() {
		return apiKey != null && !apiKey.isBlank();
	}

}
