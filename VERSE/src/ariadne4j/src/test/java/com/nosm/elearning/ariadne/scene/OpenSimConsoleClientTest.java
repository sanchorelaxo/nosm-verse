package com.nosm.elearning.ariadne.scene;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenSimConsoleClientTest {

    private static final String UUID_LINE =
            "<ConsoleRsp><Line Number=\"1\">hello</Line>"
            + "<Line Number=\"2\">world</Line></ConsoleRsp>";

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
                resp = sessionCommand.get() == null ? "<ConsoleRsp></ConsoleRsp>" : UUID_LINE;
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

    @Test void command_starts_a_session_sends_the_command_and_returns_new_lines()
            throws Exception {
        AtomicReference<String> cmd = new AtomicReference<>();
        HttpServer s = startConsole(cmd, null, 200);
        try {
            String out = client(s, "u", "p", 0)
                    .command("show object pos 0,0,0 256,256,4096");
            assertThat(out).isEqualTo("hello\nworld");
            assertThat(cmd.get()).contains("ID=sid-1");
            assertThat(cmd.get()).contains(
                    "COMMAND=show+object+pos+0%2C0%2C0+256%2C256%2C4096"); // '+' because urlencoded uses +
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

    @Test void command_throws_when_the_console_is_unreachable() {
        // A port we just stopped (or an unused one) -> connection refused.
        int port = 1; // almost certainly nothing is listening
        OpenSimConsoleClient c = new OpenSimConsoleClient(
                new OpenSimConsoleProperties("http://127.0.0.1:" + port, "u", "p"), 0);
        assertThatThrownBy(() -> c.command("uptime")).isInstanceOf(ConsoleException.class);
    }
}
