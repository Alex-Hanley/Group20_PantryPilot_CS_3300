package edu.gatech.cs3300.pantrypilot.mealplan.ai;

// Why the AI provider did not return a usable plan. Messages are safe to show to users:
// they never include the API key or the provider's raw error body.
public class ProviderException extends RuntimeException {

	public enum Kind {
		// No API key is set, or the provider rejected it. Retrying will not help.
		NOT_CONFIGURED,
		// No answer within the configured timeout.
		TIMEOUT,
		// Network failure, rate limit, or a server error at the provider.
		UNAVAILABLE,
		// The provider answered, but not with a plan we can read. Worth one repair attempt.
		MALFORMED_RESPONSE,
		// The model declined the request.
		REFUSED
	}

	private final Kind kind;
	private final String rawResponse;

	public ProviderException(Kind kind, String message) {
		this(kind, message, null, null);
	}

	public ProviderException(Kind kind, String message, String rawResponse, Throwable cause) {
		super(message, cause);
		this.kind = kind;
		this.rawResponse = rawResponse;
	}

	public Kind kind() {
		return kind;
	}

	// For MALFORMED_RESPONSE: the text the model returned, so a repair prompt can quote it.
	public String rawResponse() {
		return rawResponse;
	}

}
