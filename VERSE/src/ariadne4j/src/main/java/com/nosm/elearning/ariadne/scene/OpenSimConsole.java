package com.nosm.elearning.ariadne.scene;

/**
 * Minimal view of the OpenSimulator console: dispatch a command and receive
 * its response text. Implemented by {@link OpenSimConsoleClient}.
 */
public interface OpenSimConsole {

    String command(String consoleCommand);
}
