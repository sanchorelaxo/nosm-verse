#!/bin/bash
# Shared helper: make sure a MongoDB is reachable before Ariadne4j boots.
#
# Sourced by start-ariadne.sh. Kept in its own file so scripts/tests/ can
# exercise the decision logic without a real podman, systemd or MongoDB.
#
# Why this is not just `systemctl start mongod`:
#   On this host MongoDB runs as the podman container "ariadne-mongo"
#   (127.0.0.1:27017). There is no mongod systemd unit and no mongod binary,
#   so the old check reported "not running" and then failed at sudo.

MONGO_HOST="${MONGO_HOST:-127.0.0.1}"
MONGO_PORT="${MONGO_PORT:-27017}"
MONGO_CONTAINER="${MONGO_CONTAINER:-ariadne-mongo}"
# Seconds to wait for the port to accept connections after a start attempt.
MONGO_WAIT_SECONDS="${MONGO_WAIT_SECONDS:-20}"

# True when something accepts TCP connections on MONGO_HOST:MONGO_PORT.
mongo_port_open() {
    (exec 3<>"/dev/tcp/${MONGO_HOST}/${MONGO_PORT}") >/dev/null 2>&1
}

# Poll the port until it opens or MONGO_WAIT_SECONDS runs out.
mongo_wait_until_ready() {
    local deadline=$((SECONDS + MONGO_WAIT_SECONDS))
    while :; do
        mongo_port_open && return 0
        [ "$SECONDS" -ge "$deadline" ] && return 1
        sleep 0.25
    done
}

mongo_dump_logs() {
    podman logs --tail 20 "$MONGO_CONTAINER" 2>&1 | sed 's/^/    /'
}

# Ensure a MongoDB is up. Returns 0 when reachable, 1 when it cannot be.
# Never prompts: if a password would be needed it prints the command instead.
ensure_mongo() {
    if mongo_port_open; then
        echo "  MongoDB is running (${MONGO_HOST}:${MONGO_PORT})"
        return 0
    fi

    if command -v podman >/dev/null 2>&1 &&
        podman container exists "$MONGO_CONTAINER" >/dev/null 2>&1; then
        echo "  Starting MongoDB container ${MONGO_CONTAINER}..."
        if ! podman start "$MONGO_CONTAINER" >/dev/null 2>&1; then
            echo "  ERROR: podman start ${MONGO_CONTAINER} failed"
            mongo_dump_logs
            return 1
        fi
        if mongo_wait_until_ready; then
            echo "  MongoDB container ${MONGO_CONTAINER} is ready"
            return 0
        fi
        echo "  ERROR: ${MONGO_CONTAINER} did not accept connections on ${MONGO_HOST}:${MONGO_PORT} within ${MONGO_WAIT_SECONDS}s"
        mongo_dump_logs
        return 1
    fi

    if command -v systemctl >/dev/null 2>&1 &&
        systemctl cat mongod.service >/dev/null 2>&1; then
        echo "  Starting MongoDB systemd service..."
        if ! sudo -n systemctl start mongod >/dev/null 2>&1; then
            echo "  ERROR: mongod.service exists but cannot be started without a password."
            echo "         Run it yourself, then re-run this script:"
            echo "           sudo systemctl start mongod"
            return 1
        fi
        if mongo_wait_until_ready; then
            echo "  MongoDB service is ready"
            return 0
        fi
        echo "  ERROR: mongod.service started but ${MONGO_HOST}:${MONGO_PORT} never opened"
        return 1
    fi

    echo "  ERROR: no MongoDB on ${MONGO_HOST}:${MONGO_PORT}."
    echo "         No podman container named '${MONGO_CONTAINER}' and no mongod.service unit."
    echo "         Create the container once with:"
    echo "           podman run -d --name ${MONGO_CONTAINER} \\"
    echo "             -p ${MONGO_HOST}:${MONGO_PORT}:27017 \\"
    echo "             -v ariadne-mongo-data:/data/db docker.io/library/mongo:7"
    return 1
}
