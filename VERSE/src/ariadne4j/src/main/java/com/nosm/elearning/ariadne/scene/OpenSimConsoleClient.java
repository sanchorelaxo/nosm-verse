package com.nosm.elearning.ariadne.scene;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * <p>The console emits each command's output as a single {@code <Line>}
 * element carrying attributes ({@code Level}, {@code Prompt}, {@code Command},
 * {@code Input}) and a multi-line body with XML-escaped text. Commands run
 * asynchronously, and the console prints a prompt line (flagged
 * {@code Prompt="true"}) once a command has finished. This client therefore
 * drains the response log until it sees that prompt (or a hard timeout),
 * returning the non-prompt lines the command produced.</p>
 */
@Component
public class OpenSimConsoleClient implements OpenSimConsole {

    private static final Logger log = LoggerFactory.getLogger(OpenSimConsoleClient.class);

    private static final long DEFAULT_POLL_MILLIS = 200L;
    private static final long DEFAULT_TIMEOUT_MILLIS = 120_000L;

    private static final Pattern SESSION_ID = Pattern.compile("<SessionID>(.*?)</SessionID>");
    private static final Pattern LINE = Pattern.compile(
            "<Line Number=\"(\\d+)\"([^>]*)>(.*?)</Line>", Pattern.DOTALL);

    private final OpenSimConsoleProperties props;
    private final long pollMillis;
    private final long timeoutMillis;
    private final HttpClient http;

    @Autowired
    public OpenSimConsoleClient(
            @Value("${opensim.console.url:http://127.0.0.1:9000}") String baseUrl,
            @Value("${opensim.console.user:}") String user,
            @Value("${opensim.console.pass:}") String pass) {
        this(new OpenSimConsoleProperties(baseUrl, user, pass),
                DEFAULT_POLL_MILLIS, DEFAULT_TIMEOUT_MILLIS);
    }

    OpenSimConsoleClient(OpenSimConsoleProperties props, long pollMillis) {
        this(props, pollMillis, DEFAULT_TIMEOUT_MILLIS);
    }

    OpenSimConsoleClient(OpenSimConsoleProperties props, long pollMillis, long timeoutMillis) {
        this.props = props;
        this.pollMillis = pollMillis;
        this.timeoutMillis = timeoutMillis;
        this.http = HttpClient.newHttpClient();
        // Say what the client actually received, lengths only: a blank pair turns
        // every scene swap into a 401, and that must be visible at startup rather
        // than after a click in world.
        log.info("OpenSim console {} credentials user_len={} pass_len={} (0 = unset)",
                props.baseUrl(), props.user().length(), props.pass().length());
    }

    /** One parsed {@code <Line>} entry from {@code ReadResponses}. */
    private record RespLine(long number, String text, boolean prompt) {
    }

    /**
     * Sends a console command and returns the response lines it produced (the
     * prompt excluded), joined with {@code \n} in their original order.
     */
    public String command(String consoleCommand) {
        String sessionId = startSession();
        long last = maxNumber(readResponses(sessionId));
        sendCommand(sessionId, consoleCommand);
        return drain(sessionId, last);
    }

    /** Polls until the prompt line arrives, returning every non-prompt line it produced. */
    private String drain(String sessionId, long last) {
        long seen = last;
        long deadline = System.currentTimeMillis() + timeoutMillis;
        List<String> fresh = new ArrayList<>();
        boolean completed = false;
        while (!completed) {
            for (RespLine line : readResponses(sessionId)) {
                if (line.number() > seen) {
                    seen = line.number();
                    if (line.prompt()) {
                        completed = true;
                    } else {
                        fresh.add(line.text());
                    }
                }
            }
            if (!completed && System.currentTimeMillis() >= deadline) {
                break;
            }
            if (!completed) {
                sleepPoll();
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
                throw new ConsoleException(startSessionFailure(response.statusCode()));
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

    /**
     * Explains a rejected session instead of echoing a bare status code: a 401
     * here always means the app's console credentials do not match
     * {@code [Network] ConsoleUser/ConsolePass} in OpenSim.ini.
     */
    private String startSessionFailure(int status) {
        String base = "StartSession returned HTTP " + status;
        if (status == 401 || status == 403) {
            boolean blank = props.user() == null || props.user().isBlank()
                    || props.pass() == null || props.pass().isBlank();
            return base + (blank
                    ? ": opensim.console.user/pass are blank. Set them (env OPENSSIM_CONSOLE_USER /"
                            + " OPENSSIM_CONSOLE_PASS) to the ConsoleUser/ConsolePass from [Network]"
                            + " in OpenSim.ini."
                    : ": the OpenSim REST console rejected opensim.console.user/pass. They must match"
                            + " ConsoleUser/ConsolePass under [Network] in OpenSim.ini.");
        }
        return base;
    }

    private List<RespLine> readResponses(String sessionId) {
        try {
            HttpResponse<String> response = http.send(
                    request("/ReadResponses/" + sessionId + "/", null, false),
                    HttpResponse.BodyHandlers.ofString());
            if (!is2xx(response)) {
                throw new ConsoleException(
                        "ReadResponses returned HTTP " + response.statusCode());
            }
            List<RespLine> lines = new ArrayList<>();
            Matcher m = LINE.matcher(response.body());
            while (m.find()) {
                long number;
                try {
                    number = Long.parseLong(m.group(1));
                } catch (NumberFormatException ignored) {
                    continue;
                }
                boolean prompt = m.group(2).contains("Prompt=\"true\"");
                lines.add(new RespLine(number, m.group(3), prompt));
            }
            return lines;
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

    private static long maxNumber(List<RespLine> lines) {
        long max = 0;
        for (RespLine line : lines) {
            max = Math.max(max, line.number());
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

    private void sleepPoll() {
        if (pollMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(pollMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConsoleException("Interrupted waiting on OpenSim console", e);
        }
    }
}