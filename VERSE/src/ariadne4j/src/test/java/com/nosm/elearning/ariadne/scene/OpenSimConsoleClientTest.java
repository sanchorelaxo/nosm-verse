package com.nosm.elearning.ariadne.scene;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenSimConsoleClientTest {

    /**
     * Faithful copy of the live {@code ReadResponses} body: the whole command
     * output is ONE {@code <Line>} element with attributes ({@code Level},
     * {@code Prompt}, {@code Command}, {@code Input}), a multi-line body that
     * XML-escapes {@code <}/{@code >} as {@code &lt;}/{@code &gt;}, and a final
     * prompt element flagged {@code Prompt="true"}.
     */
    private static final String RESPONSE_BODY =
            "<?xml version=\"1.0\"?><ConsoleSession>"
            + "<Line Number=\"1467\" Level=\"\" Prompt=\"false\" Command=\"false\" Input=\"true\">"
            + "show object pos &lt;0,0,0&gt; &lt;256,256,4096&gt;</Line>"
            + "<Line Number=\"1468\" Level=\"\" Prompt=\"false\" Command=\"false\" Input=\"false\">"
            + "Name        : delorean\nDescription : (No Description)\nLocal ID    : 354519311\n"
            + "UUID        : 58ee2740-49af-440b-8160-6e1ef9b51e3c\n"
            + "Location    : &lt;115.57465, 123.140045, 30.008644&gt; @ Ariadne Test Region\n"
            + "Parts       : 1\n</Line>"
            + "<Line Number=\"1469\" Level=\"\" Prompt=\"true\" Command=\"true\" Input=\"false\">"
            + "Region (Ariadne Test Region) # </Line>"
            + "</ConsoleSession>";

    /** Serves the three endpoints; only reports command output AFTER the command is sent. */
    private static HttpServer startConsole(
            AtomicReference<String> sessionCommand, AtomicReference<String> authHeader,
            int responseStatus) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);
            if (authHeader != null) {
                authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            }
            String resp;
            if (path.endsWith("/StartSession/")) {
                resp = "<ConsoleSession><SessionID>sid-1</SessionID></ConsoleSession>";
            } else if (path.endsWith("/SessionCommand/")) {
                sessionCommand.set(body);
                resp = "";
            } else if (path.contains("/ReadResponses/")) {
                resp = sessionCommand.get() == null ? "<ConsoleRsp></ConsoleRsp>" : RESPONSE_BODY;
            } else {
                resp = "";
            }
            byte[] bytes = resp.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus,
                    responseStatus == 200 ? bytes.length : -1);
            if (responseStatus == 200) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        s.start();
        return s;
    }

    private static OpenSimConsoleClient client(HttpServer s, String user, String pass, long settle) {
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        return new OpenSimConsoleClient(new OpenSimConsoleProperties(base, user, pass), settle);
    }

    @Test void command_parses_the_multi_line_element_and_excludes_the_prompt()
            throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        HttpServer s = startConsole(cmd, null, 200);
        try {
            String out = client(s, "u", "p", 0)
                    .command("show object pos <0,0,0> <256,256,4096>");
            // The UUID sits deep inside one multi-line <Line> element; it must survive.
            assertThat(out).contains("UUID        : 58ee2740-49af-440b-8160-6e1ef9b51e3c");
            // The completion prompt must not leak into the command output.
            assertThat(out).doesNotContain("Region (Ariadne Test Region)");
            assertThat(cmd.get()).contains("ID=sid-1");
            assertThat(cmd.get()).contains(
                    "COMMAND=show+object+pos+%3C0%2C0%2C0%3E+%3C256%2C256%2C4096%3E");
        } finally {
            s.stop(0);
        }
    }

    @Test void command_sends_basic_auth_when_credentials_are_present() throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        HttpServer s = startConsole(cmd, auth, 200);
        try {
            client(s, "scott", "tiger", 0).command("uptime");
            String expected = "Basic " + java.util.Base64.getEncoder()
                    .encodeToString("scott:tiger".getBytes(StandardCharsets.UTF_8));
            assertThat(auth.get()).isEqualTo(expected);
        } finally {
            s.stop(0);
        }
    }

    @Test void command_omits_the_authorization_header_without_credentials() throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        HttpServer s = startConsole(cmd, auth, 200);
        try {
            client(s, "", "", 0).command("uptime");
            assertThat(auth.get()).isNull();
        } finally {
            s.stop(0);
        }
    }

    @Test void command_throws_on_a_non_2xx_response() throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        HttpServer s = startConsole(cmd, null, 403);
        try {
            assertThatThrownBy(() -> client(s, "u", "p", 0).command("uptime"))
                    .isInstanceOf(ConsoleException.class);
        } finally {
            s.stop(0);
        }
    }

    @Test void a_401_names_the_setting_that_is_missing() throws Exception {
        // The REST console answers 401 when USER/PASS do not match [Network] in
        // OpenSim.ini. Left as a bare status code it reads like "console down",
        // which is how a blank opensim.console.user cost an afternoon.
        AtomicReference<String> cmd = new AtomicReference<>();
        HttpServer s = startConsole(cmd, null, 401);
        try {
            assertThatThrownBy(() -> client(s, "", "", 0).command("uptime"))
                    .isInstanceOf(ConsoleException.class)
                    .hasMessageContaining("401")
                    .hasMessageContaining("OPENSSIM_CONSOLE_USER");
        } finally {
            s.stop(0);
        }
    }

    @Test void command_throws_when_the_console_is_unreachable() {
        // A port we just stopped (or an unused one) -> connection refused.
        int port = 1; // almost certainly nothing is listening
        OpenSimConsoleClient c = new OpenSimConsoleClient(
                new OpenSimConsoleProperties("http://127.0.0.1:" + port, "u", "p"), 0);
        assertThatThrownBy(() -> c.command("uptime")).isInstanceOf(ConsoleException.class);
    }

    @Test void command_keeps_polling_until_the_prompt_arrives() throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        AtomicInteger reads = new AtomicInteger();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String resp;
            if (path.endsWith("/StartSession/")) {
                resp = "<ConsoleSession><SessionID>sid-1</SessionID></ConsoleSession>";
            } else if (path.endsWith("/SessionCommand/")) {
                cmd.set(new String(exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8));
                resp = "";
            } else if (path.contains("/ReadResponses/")) {
                if (cmd.get() == null) {
                    resp = "<ConsoleRsp></ConsoleRsp>"; // prime: nothing yet
                } else if (reads.incrementAndGet() < 3) {
                    resp = "<ConsoleRsp></ConsoleRsp>"; // async: prompt not yet present
                } else {
                    resp = RESPONSE_BODY;
                }
            } else {
                resp = "";
            }
            byte[] bytes = resp.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        try {
            OpenSimConsoleClient c = new OpenSimConsoleClient(
                    new OpenSimConsoleProperties(base, "u", "p"), 1, 5000);
            String out = c.command("show object pos <0,0,0> <256,256,4096>");
            assertThat(out).contains("UUID        : 58ee2740-49af-440b-8160-6e1ef9b51e3c");
            // It must have re-read the response log past the empty early returns.
            assertThat(reads.get()).isGreaterThanOrEqualTo(3);
        } finally {
            s.stop(0);
        }
    }
}
