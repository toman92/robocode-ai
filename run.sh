#!/bin/bash

# Default values
RESET=false
SPEED_RUN=false

# Parse flags
while [[ "$#" -gt 0 ]]; do
  case $1 in
    --reset)
      RESET=true
      ;;
    --speed-run)
      SPEED_RUN=true
      ;;
    *)
      echo "Unknown parameter passed: $1"
      exit 1
      ;;
  esac
  shift
done

if [ "$RESET" = true ]; then
  echo "🧹 Resetting arena directory..."
  # Use the orchestrator image to perform cleanup as root
  docker compose run --rm orchestrator sh -c "rm -rf /arena/robots/aibots/*.java /arena/*.log /arena/*.csv /arena/*.flag"
  echo "✅ Arena cleared."
fi

if [ "$SPEED_RUN" = true ]; then
  echo "⚡ Speed-run mode enabled (Headless, Max TPS)."
fi

export SPEED_RUN
echo "🚀 Starting Robocode AI Tournament..."
xhost +local:docker || true
docker compose up --build
