package app.attention.web;

import app.attention.discordadapter.UserError;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

final class WebExceptions {

	private WebExceptions() {
	}

	static class UnauthorizedException extends RuntimeException {
		UnauthorizedException(String message) {
			super(message);
		}
	}

	static class ForbiddenException extends RuntimeException {
		ForbiddenException(String message) {
			super(message);
		}
	}

	static class NotFoundException extends RuntimeException {
		NotFoundException(String message) {
			super(message);
		}
	}

	record ErrorResponse(String error, String code) {
	}

	@RestControllerAdvice(basePackageClasses = WebExceptions.class)
	static class Handler {

		@ExceptionHandler(UnauthorizedException.class)
		ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException ex) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(ex.getMessage(), "UNAUTHORIZED"));
		}

		@ExceptionHandler(ForbiddenException.class)
		ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(ex.getMessage(), "FORBIDDEN"));
		}

		@ExceptionHandler(NotFoundException.class)
		ResponseEntity<ErrorResponse> handleNotFound(NotFoundException ex) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(ex.getMessage(), "NOT_FOUND"));
		}

		@ExceptionHandler(UserError.class)
		ResponseEntity<ErrorResponse> handleUserError(UserError ex) {
			String msg = ex.getMessage() == null ? "Invalid request." : ex.getMessage();
			boolean conflict = msg.contains("changed by someone else");
			return ResponseEntity.status(conflict ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST)
					.body(new ErrorResponse(msg, conflict ? "CONFLICT" : "BAD_REQUEST"));
		}

		@ExceptionHandler(IllegalArgumentException.class)
		ResponseEntity<ErrorResponse> handleBadArg(IllegalArgumentException ex) {
			return ResponseEntity.status(HttpStatus.BAD_REQUEST)
					.body(new ErrorResponse(ex.getMessage() == null ? "Invalid input." : ex.getMessage(), "BAD_REQUEST"));
		}
	}
}
