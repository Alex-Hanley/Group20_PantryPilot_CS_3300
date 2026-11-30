package edu.gatech.cs3300.pantrypilot.common;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Errors the API reports on purpose. Each becomes a problem-details response whose
// "detail" is the message, so the frontend can show it to the user as-is.
public class ApiException extends ResponseStatusException {

	private ApiException(HttpStatus status, String message) {
		super(status, message);
	}

	public static ApiException badRequest(String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, message);
	}

	public static ApiException unauthorized(String message) {
		return new ApiException(HttpStatus.UNAUTHORIZED, message);
	}

	public static ApiException forbidden(String message) {
		return new ApiException(HttpStatus.FORBIDDEN, message);
	}

	public static ApiException notFound(String message) {
		return new ApiException(HttpStatus.NOT_FOUND, message);
	}

	public static ApiException conflict(String message) {
		return new ApiException(HttpStatus.CONFLICT, message);
	}

}
