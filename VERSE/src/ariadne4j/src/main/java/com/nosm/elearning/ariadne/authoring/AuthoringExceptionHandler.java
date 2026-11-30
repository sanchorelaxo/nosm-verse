package com.nosm.elearning.ariadne.authoring;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Turns any {@link AuthoringException} the authoring controllers raise into its
 * HTTP status and a one-field JSON body, {@code {"error":"<message>"}}. The
 * exception already carries the exact status the store intended, so the advice
 * is a pure translation and holds no policy of its own.
 */
@RestControllerAdvice
public class AuthoringExceptionHandler {

    @ExceptionHandler(AuthoringException.class)
    public ResponseEntity<Map<String, String>> handle(AuthoringException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage()));
    }
}
