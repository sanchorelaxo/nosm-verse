#!/bin/bash
# Hermetic tests for scripts/lib/mongo.sh.
#
# No real podman, no real systemd unit, no real MongoDB. The port probe is
# real: each case either starts a python listener on an unused port or leaves
# the port closed, and PATH stubs record what the library asked of podman,
# systemctl and sudo.

set -u

TESTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCRIPTS_DIR="$(dirname "$TESTS_DIR")"
LIB="$SCRIPTS_DIR/lib/mongo.sh"

WORK="$(mktemp -d)"
STUB_DIR="$WORK/bin"
STUB_LOG="$WORK/calls.log"
LISTENERS="$WORK/listeners"
mkdir -p "$STUB_DIR"
: > "$LISTENERS"

PASS=0
FAIL=0

cleanup() {
    if [ -s "$LISTENERS" ]; then
        while read -r pid; do
            kill "$pid" 2>/dev/null
        done < "$LISTENERS"
    fi
    rm -rf "$WORK"
}
trap cleanup EXIT

# Pick a port nothing else uses, then make sure it is closed before each test.
MONGO_PORT=27187
export MONGO_PORT
export WORK STUB_LOG LISTENERS

port_closed() {
    ! (exec 3<>"/dev/tcp/127.0.0.1/${MONGO_PORT}") >/dev/null 2>&1
}

start_listener() {
    python3 - "$MONGO_PORT" <<'PY' &
import socket, sys, time
s = socket.socket()
s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("127.0.0.1", int(sys.argv[1])))
s.listen(8)
time.sleep(30)
PY
    echo $! >> "$LISTENERS"
    for _ in $(seq 50); do
        (exec 3<>"/dev/tcp/127.0.0.1/${MONGO_PORT}") >/dev/null 2>&1 && return 0
        sleep 0.1
    done
    return 1
}

# --- stubs ---------------------------------------------------------------
write_stubs() {
    cat > "$STUB_DIR/podman" <<'STUB'
#!/bin/bash
echo "podman $*" >> "$STUB_LOG"
case "$1 $2" in
    "container exists")
        [ "${STUB_CONTAINER_EXISTS:-0}" = "1" ] && exit 0
        exit 1
        ;;
    "start "*)
        if [ "${STUB_START_OPENS_PORT:-0}" = "1" ]; then
            python3 - "$MONGO_PORT" <<'PY' &
import socket, sys, time
s = socket.socket()
s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("127.0.0.1", int(sys.argv[1])))
s.listen(8)
time.sleep(30)
PY
            echo $! >> "$LISTENERS"
        fi
        exit "${STUB_START_RC:-0}"
        ;;
    "logs "*)
        echo "stub mongo log: waiting for connections"
        exit 0
        ;;
esac
exit 0
STUB

    cat > "$STUB_DIR/systemctl" <<'STUB'
#!/bin/bash
echo "systemctl $*" >> "$STUB_LOG"
case "$1" in
    cat)
        [ "${STUB_HAS_UNIT:-0}" = "1" ] || exit 1
        echo "[Unit]"
        exit 0
        ;;
    start)
        if [ "${STUB_START_OPENS_PORT:-0}" = "1" ]; then
            python3 - "$MONGO_PORT" <<'PY' &
import socket, sys, time
s = socket.socket()
s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("127.0.0.1", int(sys.argv[1])))
s.listen(8)
time.sleep(30)
PY
            echo $! >> "$LISTENERS"
        fi
        exit 0
        ;;
esac
exit 0
STUB

    cat > "$STUB_DIR/sudo" <<'STUB'
#!/bin/bash
echo "sudo $*" >> "$STUB_LOG"
if [ "${STUB_SUDO_OK:-0}" != "1" ]; then
    echo "sudo: a password is required" >&2
    exit 1
fi
shift
exec "$@"
STUB

    chmod +x "$STUB_DIR/podman" "$STUB_DIR/systemctl" "$STUB_DIR/sudo"
}
write_stubs

# --- harness -------------------------------------------------------------
OUT=""
RC=0

run_ensure_mongo() {
    : > "$STUB_LOG"
    OUT="$(PATH="$STUB_DIR:$PATH" bash -c 'source "$1"; ensure_mongo' _ "$LIB" 2>&1)"
    RC=$?
}

check() {
    local name="$1"
    local ok=1
    shift
    # Remaining args are assertions: rc=<n>, has=<text>, hasnt=<text>
    for a in "$@"; do
        case "$a" in
            rc=*) [ "$RC" = "${a#rc=}" ] || { echo "    expected ${a}, got rc=$RC"; ok=0; } ;;
            has=*) grep -qF -- "${a#has=}" <<< "$OUT" || { echo "    missing output: ${a#has=}"; ok=0; } ;;
            hasnt=*) grep -qF -- "${a#hasnt=}" <<< "$OUT" && { echo "    unexpected output: ${a#hasnt=}"; ok=0; } || true ;;
        esac
    done
    if [ "$ok" = 1 ]; then
        echo "PASS  $name"
        PASS=$((PASS + 1))
    else
        echo "FAIL  $name"
        echo "    output was:"
        sed 's/^/      /' <<< "$OUT"
        FAIL=$((FAIL + 1))
    fi
}

reset_stubs() {
    unset STUB_CONTAINER_EXISTS STUB_START_OPENS_PORT STUB_START_RC STUB_HAS_UNIT STUB_SUDO_OK MONGO_WAIT_SECONDS
}

# --- cases ---------------------------------------------------------------

# 1. Mongo already listening: do not touch podman, systemd or sudo.
reset_stubs
start_listener || { echo "FAIL  setup: listener did not start"; exit 1; }
run_ensure_mongo
kill "$(tail -1 "$LISTENERS")" 2>/dev/null
check "already running: reports and does nothing" \
    rc=0 has="MongoDB is running" hasnt="podman" 
if grep -q "podman\|systemctl\|sudo" "$STUB_LOG"; then
    echo "FAIL  already running: touched podman/systemctl/sudo"
    sed 's/^/      /' "$STUB_LOG"
    FAIL=$((FAIL + 1))
else
    echo "PASS  already running: no podman/systemctl/sudo calls"
    PASS=$((PASS + 1))
fi

# 2. Container exists, stopped, podman start brings Mongo up.
reset_stubs
STUB_CONTAINER_EXISTS=1 STUB_START_OPENS_PORT=1 run_ensure_mongo
check "stopped container: started via podman" \
    rc=0 has="ariadne-mongo" hasnt="sudo"
grep -q "podman start ariadne-mongo" "$STUB_LOG" \
    && { echo "PASS  stopped container: podman start called"; PASS=$((PASS + 1)); } \
    || { echo "FAIL  stopped container: podman start not called"; FAIL=$((FAIL + 1)); }
kill "$(tail -1 "$LISTENERS")" 2>/dev/null

# 3. Container starts but never accepts connections: fail with logs.
reset_stubs
STUB_CONTAINER_EXISTS=1 MONGO_WAIT_SECONDS=1 run_ensure_mongo
check "container never becomes ready: hard failure" \
    rc=1 has="did not accept connections" has="stub mongo log"

# 4. Container start command itself fails.
reset_stubs
STUB_CONTAINER_EXISTS=1 STUB_START_RC=125 run_ensure_mongo
check "podman start fails: hard failure" rc=1 has="podman start" has="ERROR"

# 5. Nothing available: actionable message, no sudo prompt, no hang.
reset_stubs
run_ensure_mongo
check "no container and no unit: tells the user what to run" \
    rc=1 has="podman run -d --name ariadne-mongo" hasnt="Password:"

# 6. Systemd unit exists but sudo needs a password: fail fast, do not prompt.
reset_stubs
STUB_HAS_UNIT=1 run_ensure_mongo
check "unit without passwordless sudo: no interactive prompt" \
    rc=1 has="sudo systemctl start mongod" hasnt="Password:"

# 7. Systemd unit exists with passwordless sudo: starts and waits.
reset_stubs
STUB_HAS_UNIT=1 STUB_SUDO_OK=1 STUB_START_OPENS_PORT=1 run_ensure_mongo
check "unit with passwordless sudo: started via systemctl" \
    rc=0 has="MongoDB service is ready"
kill "$(tail -1 "$LISTENERS")" 2>/dev/null

echo
echo "passed: $PASS  failed: $FAIL"
[ "$FAIL" = 0 ] || exit 1
