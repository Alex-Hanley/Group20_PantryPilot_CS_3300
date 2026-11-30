package edu.gatech.cs3300.pantrypilot.inventory;

import java.util.Arrays;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// Why food was thrown away. code is what the API and the frontend use (the same keys as
// discardReasons in src/pantry.ts); label is what people read.
public enum DiscardReason {

	EXPIRED("expired", "Expired"),
	SPOILED("spoiled", "Spoiled"),
	LEFTOVERS("leftovers", "Uneaten leftovers"),
	OTHER("other", "Other");

	private final String code;
	private final String label;

	DiscardReason(String code, String label) {
		this.code = code;
		this.label = label;
	}

	public String code() {
		return code;
	}

	public String label() {
		return label;
	}

	public static DiscardReason fromCode(String code) {
		return Arrays.stream(values())
			.filter(reason -> reason.code.equals(code))
			.findFirst()
			.orElseThrow(() -> ApiException.badRequest("Choose a discard reason: expired, spoiled, leftovers, or other."));
	}

}
