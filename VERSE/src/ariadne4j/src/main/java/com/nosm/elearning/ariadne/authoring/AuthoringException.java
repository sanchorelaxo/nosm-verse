package com.nosm.elearning.ariadne.authoring;

/**
 * An authoring failure that carries the HTTP status a controller should return
 * together with the human-readable message it should put in the body. A pure
 * value: no Spring, no I/O.
 */
public class AuthoringException extends RuntimeException {

    private final int status;

    private AuthoringException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }

    public String message() {
        return getMessage();
    }

    public static AuthoringException notFound(String message) {
        return new AuthoringException(404, message);
    }

    public static AuthoringException conflict(String message) {
        return new AuthoringException(409, message);
    }

    public static AuthoringException unprocessable(String message) {
        return new AuthoringException(422, message);
    }
}
