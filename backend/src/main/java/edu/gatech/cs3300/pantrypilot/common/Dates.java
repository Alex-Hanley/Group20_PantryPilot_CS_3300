package edu.gatech.cs3300.pantrypilot.common;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

// Calendar dates and time zones sent by the frontend as text. Parsing them here (rather
// than letting Jackson or Spring do it) gives the user a readable message for each field,
// and rejects impossible dates such as 2026-02-30 instead of rolling them over.
public final class Dates {

	private Dates() {
	}

	// A YYYY-MM-DD date, or null when the text is null or blank.
	public static LocalDate optional(String text, String message) {
		if (text == null || text.isBlank()) {
			return null;
		}
		try {
			return LocalDate.parse(text.trim());
		} catch (DateTimeException e) {
			throw ApiException.badRequest(message);
		}
	}

	// A YYYY-MM-DD date that must be present.
	public static LocalDate required(String text, String message) {
		LocalDate date = optional(text, message);
		if (date == null) {
			throw ApiException.badRequest(message);
		}
		return date;
	}

	// An IANA time zone such as America/New_York. Blank means UTC.
	public static ZoneId zone(String text) {
		if (text == null || text.isBlank()) {
			return ZoneId.of("UTC");
		}
		try {
			return ZoneId.of(text.trim());
		} catch (DateTimeException e) {
			throw ApiException.badRequest("Unknown time zone: " + text.trim());
		}
	}

}
