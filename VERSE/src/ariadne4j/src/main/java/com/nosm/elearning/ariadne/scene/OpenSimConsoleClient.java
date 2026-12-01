package com.nosm.elearning.ariadne.scene;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin client for the headless OpenSimulator REST console.
 *
 * <p>Executes a console command by opening a session, priming the response log,
 * sending the command, then returning only the response lines that arrived
 * after the command was issued. HTTP is handled by a single {@link HttpClient}
 * created once per instance.</p>
 */
@Component
public class OpenSimConsoleClient implements OpenSimConsole {

    private static final long DEFAULT_SETTLE_MILLIS = 1500L;

    private static final Pattern SESSION_ID = Pattern.compile("<SessionID>(.*?)</SessionID>");
    private static final Pattern LINE = Pattern.compile("<Line Number=\"(\\d+)\">([^<]*)</Line>");

    private final OpenSimConsoleProperties props;
    private final long settleMillis;
    private final HttpClient http;

    @Autowired
    public OpenSimConsoleClient(
            @Value("${opensim.console.url:http://127.0.0.1:9000}") String baseUrl,
            @Value("${opensim.console.user:}") String user,
            @Value("${opensim.console.pass:}") String pass) {
        this(new OpenSimConsoleProperties(baseUrl, user, pass), DEFAULT_SETTLE_MILLIS);
    }

    OpenSimConsoleClient(OpenSimConsoleProperties props, long settleMillis) {
        this.props = props;
        this.settleMillis = settleMillis;
        this.http = HttpClient.newHttpClient();
    }

    /**
     * Sends a console command and returns the new response lines (the ones the
     * console produced after the command was issued), joined with {@code \n}
     * in their original order.
     */
    public String command(String consoleCommand) {
        String sessionId = startSession();
        long last = maxLineNumber(readResponses(sessionId));
        sendCommand(sessionId, consoleCommand);
        if (settleMillis > 0) {
            sleepSettle();
        }
        List<String> lines = readResponses(sessionId);
        List<String> fresh = new ArrayList<>();
        for (String line : lines) {
            Matcher m = LINE.matcher(line);
            while (m.find()) {
                try {
                    if (Long.parseLong(m.group(1)) > last) {
                        fresh.add(m.group(2));
                    }
                } catch (NumberFormatException ignored) {
                    // Not a parsable line number; ignore.
                }
            }
        }
        return String.join("\n", fresh);
    }

    private String startSession() {
        String body = "USER=" + encode(props.user()) + "&PASS=" + encode(props.pass());
        try {
            HttpResponse<String> response = http.send(
                    request("/StartSession/", body, true),
                    HttpResponse.BodyHandlers.ofString());
            if (!is2xx(response)) {
                throw new ConsoleException(
                        "StartSession returned HTTP " + response.statusCode());
            }
            Matcher m = SESSION_ID.matcher(response.body());
            if (!m.find()) {
                throw new ConsoleException("No <SessionID> in StartSession response");
            }
            return m.group(1);
        } catch (IOException e) {
            throw new ConsoleException("OpenSim console unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConsoleException("Interrupted talking to OpenSim console", e);
        }
    }

    private List<String> readResponses(String sessionId) {
        try {
            HttpResponse<String> response = http.send(
                    request("/ReadResponses/" + sessionId + "/", null, false),
                    HttpResponse.BodyHandlers.ofString());
            if (!is2xx(response)) {
                throw new ConsoleException(
                        "ReadResponses returned HTTP " + response.statusCode());
            }
            return List.of(response.body().split("\n"));
        } catch (IOException e) {
            throw new ConsoleException("OpenSim console unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConsoleException("Interrupted talking to OpenSim console", e);
        }
    }

    private void sendCommand(String sessionId, String consoleCommand) {
        String body = "ID=" + encode(sessionId) + "&COMMAND=" + encode(consoleCommand);
        try {
            HttpResponse<String> response = http.send(
                    request("/SessionCommand/", body, true),
                    HttpResponse.BodyHandlers.ofString());
            if (!is2xx(response)) {
                throw new ConsoleException(
                        "SessionCommand returned HTTP " + response.statusCode());
            }
        } catch (IOException e) {
            throw new ConsoleException("OpenSim console unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConsoleException("Interrupted talking to OpenSim console", e);
        }
    }

    private HttpRequest request(String path, String formBody, boolean post) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(props.baseUrl() + path));
        if (hasCredentials()) {
            String token = Base64.getEncoder().encodeToString(
                    (props.user() + ":" + props.pass()).getBytes(StandardCharsets.UTF_8));
            builder.header("Authorization", "Basic " + token);
        }
        if (post) {
            builder.header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            formBody == null ? "" : formBody, StandardCharsets.UTF_8));
        } else {
            builder.GET();
        }
        return builder.build();
    }

    private boolean hasCredentials() {
        return !props.user().isEmpty() && !props.pass().isEmpty();
    }

    private static long maxLineNumber(List<String> lines) {
        long max = 0;
        for (String line : lines) {
            Matcher m = LINE.matcher(line);
            while (m.find()) {
                try {
                    max = Math.max(max, Long.parseLong(m.group(1)));
                } catch (NumberFormatException ignored) {
                    // Ignore.
                }
            }
        }
        return max;
    }

    private static boolean is2xx(HttpResponse<?> response) {
        int status = response.statusCode();
        return status >= 200 && status < 300;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private void sleepSettle() {
        try {
            Thread.sleep(settleMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConsoleException("Interrupted during console settle", e);
        }
    }
}
