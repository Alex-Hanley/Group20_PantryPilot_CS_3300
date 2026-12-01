package edu.gatech.cs3300.pantrypilot.shopping;

import edu.gatech.cs3300.pantrypilot.common.ApiException;

// Where a shopping line came from. Stored as the lowercase code so the database check
// matches the values in the meal-plan contract.
public enum LineSource {
	PLAN,
	EXTRA;

	public String code() {
		return name().toLowerCase();
	}

	public static LineSource fromCode(String code) {
		if (code == null || code.isBlank()) {
			throw ApiException.badRequest("Say whether the line came from the plan or was added extra.");
		}
		for (LineSource source : values()) {
			if (source.code().equals(code.trim().toLowerCase())) {
				return source;
			}
		}
		throw ApiException.badRequest("A shopping line is either plan or extra.");
	}
}
