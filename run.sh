#!/bin/bash

# Default values
RESET=false
SPEED_RUN=false
RECORD_VIDEO=false

# Parse flags
while [[ "$#" -gt 0 ]]; do
  case $1 in
    --reset)
      RESET=true
      ;;
    --speed-run)
      SPEED_RUN=true
      ;;
    --record)
      RECORD_VIDEO=true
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
  docker compose run --rm orchestrator sh -c "rm -rf /arena/robots/aibots/*.java /arena/*.log /arena/*.csv /arena/*.flag /arena/*.mp4 /arena/video_output.path"
  echo "✅ Arena cleared."
fi

if [ "$RECORD_VIDEO" = true ]; then
  echo "🎥 Headless video recording enabled (Xvfb + FFmpeg)."
elif [ "$SPEED_RUN" = true ]; then
  echo "⚡ Speed-run mode enabled (Headless, Max TPS)."
fi

export SPEED_RUN
export RECORD_VIDEO
echo "🚀 Starting Robocode AI Tournament..."
if [ "$RECORD_VIDEO" != true ]; then
  xhost +local:docker || true
fi
docker compose up --build
