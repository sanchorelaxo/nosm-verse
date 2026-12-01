package com.nosm.elearning.ariadne.scene;

/**
 * Signals a failure to talk to the OpenSimulator REST console: a non-2xx HTTP
 * status, the absence of a {@code <SessionID>} in the session response, or an
 * unreachable console endpoint.
 */
public class ConsoleException extends RuntimeException {

    public ConsoleException(String message) {
        super(message);
    }

    public ConsoleException(String message, Throwable cause) {
        super(message, cause);
    }
}
