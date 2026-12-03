#!/bin/bash
# Ariadne Development Startup Script
# Kills any existing processes and starts both OpenSimulator and Ariadne4j

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
ARIADNE_DIR="$PROJECT_ROOT/VERSE/src/ariadne4j"
OPENSIM_DIR="$HOME/opensimulator/bin"

# shellcheck source=lib/mongo.sh
source "$SCRIPT_DIR/lib/mongo.sh"

echo "=== Ariadne Development Environment Startup ==="
echo "Project root: $PROJECT_ROOT"
echo ""

# Kill existing processes
echo "Stopping existing processes..."
pkill -f "ariadne4j-2.0.0.jar" 2>/dev/null && echo "  Killed Ariadne4j" || echo "  Ariadne4j not running"
pkill -f "OpenSim.dll" 2>/dev/null && echo "  Killed OpenSimulator" || echo "  OpenSimulator not running"
sleep 2

# Verify MongoDB is running
echo ""
echo "Checking MongoDB..."
if ! ensure_mongo; then
    echo ""
    echo "Aborting: Ariadne4j runs with ARIADNE_STORE=mongo and cannot start without it."
    exit 1
fi

# Start Ariadne4j
# ARIADNE_STORE=mongo is required: without it the app boots the in-memory store
# and every authored map looks missing. The console user and pass come from
# [Network] in OpenSim.ini; without them scene loads fail with HTTP 401.
echo ""
echo "Starting Ariadne4j..."
cd "$ARIADNE_DIR"
OPENSIM_INI="$OPENSIM_DIR/OpenSim.ini"
CONSOLE_USER=$(sed -n 's/^[[:space:]]*ConsoleUser[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$OPENSIM_INI" | head -1)
CONSOLE_PASS=$(sed -n 's/^[[:space:]]*ConsolePass[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$OPENSIM_INI" | head -1)
if [ -z "$CONSOLE_USER" ] || [ -z "$CONSOLE_PASS" ]; then
    echo "  Warning: ConsoleUser/ConsolePass not found in $OPENSIM_INI; scene loads will 401"
fi
ARIADNE_STORE=mongo nohup java \
    -Dopensim.console.user="$CONSOLE_USER" \
    -Dopensim.console.pass="$CONSOLE_PASS" \
    -jar target/ariadne4j-2.0.0.jar > logs/ariadne-console.log 2>&1 &
ARIADNE_PID=$!
echo "  Ariadne4j started (PID: $ARIADNE_PID)"
sleep 3

# Verify Ariadne4j is running
if curl -s "http://localhost:8080/ariadne/api/node/1?sessionId=test" > /dev/null 2>&1; then
    echo "  Ariadne4j API responding ✓"
else
    echo "  Warning: Ariadne4j API not responding yet (may still be starting)"
fi

# Start OpenSimulator
echo ""
echo "Starting OpenSimulator..."
cd "$OPENSIM_DIR"
echo "$(date '+%F %T') - Starting OpenSimulator with REST console (-console=rest)" >> opensim-console.log
nohup dotnet OpenSim.dll -console=rest >> opensim-console.log 2>&1 &
OPENSIM_PID=$!
echo "  OpenSimulator started (PID: $OPENSIM_PID)"
sleep 5

# Verify OpenSimulator is running
if curl -s "http://localhost:9000/simstatus/" 2>/dev/null | grep -q "OK"; then
    echo "  OpenSimulator responding ✓"
else
    echo "  Warning: OpenSimulator not responding yet (may still be starting)"
fi

echo ""
echo "=== Startup Complete ==="
echo "Ariadne4j:    http://localhost:8080/ariadne"
echo "OpenSimulator: http://localhost:9000"
echo ""
echo "Logs:"
echo "  Ariadne4j:    $ARIADNE_DIR/logs/ariadne-console.log"
echo "  OpenSimulator: $OPENSIM_DIR/opensim-console.log"
echo ""
echo "To stop: ./scripts/stop-ariadne.sh"
