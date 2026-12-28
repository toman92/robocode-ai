#!/bin/bash
# Ensure the shared robots directory exists
mkdir -p /arena/robots/aibots

# Create a symbolic link so Robocode uses the shared volume for robots and data
# This allows the orchestrator to read the telemetry.log files written by AdvancedRobots
rm -rf /opt/robocode/robots
ln -s /arena/robots /opt/robocode/robots

RECORD_VIDEO="${RECORD_VIDEO:-false}"
RECORD_RES="${RECORD_RES:-1920x1080}"
RECORD_FPS="${RECORD_FPS:-30}"

if [ "$RECORD_VIDEO" = "true" ]; then
  echo "🎥 Headless video recording enabled (${RECORD_RES} @ ${RECORD_FPS}fps on Xvfb :99)."
  export DISPLAY=:99
  export _JAVA_OPTIONS="-Dsun.java2d.uiScale=1"
  rm -f /tmp/.X99-lock
  Xvfb :99 -screen 0 "${RECORD_RES}x24" -nolisten tcp >/tmp/xvfb.log 2>&1 &
  # Functional requirement: wait for Xvfb socket before launching Robocode or FFmpeg.
  XVFB_WAIT=0
  while [ ! -S /tmp/.X11-unix/X99 ] && [ "$XVFB_WAIT" -lt 50 ]; do
    sleep 0.1
    XVFB_WAIT=$((XVFB_WAIT + 1))
  done
  if [ ! -S /tmp/.X11-unix/X99 ]; then
    echo "❌ CRITICAL: Xvfb failed to start. Check /tmp/xvfb.log:"
    cat /tmp/xvfb.log
    exit 1
  fi
fi

while true; do
  if [ -f "/arena/start_battle.flag" ]; then
    rm /arena/start_battle.flag
    echo "Battle flag detected. Prepping arena..."
    
    # Initialize BATTLE_READY for this match attempt
    BATTLE_READY=true
    
    # 1. Strict Compilation
    # Compile the base class first if it exists
    if [ -f "/arena/robots/aibots/TelemetryRobot.java" ]; then
        echo "Compiling TelemetryRobot base class..."
        javac -cp libs/robocode.jar -d /opt/robocode/robots /arena/robots/aibots/TelemetryRobot.java
    fi

    for file in /arena/robots/aibots/*.java; do
        bot_name=$(basename "$file" .java)
        if [ "$bot_name" = "TelemetryRobot" ]; then continue; fi
        echo "Compiling $bot_name..."
        
        # Capture the exact Java compiler errors to a log file for Python to read
        javac -cp libs/robocode.jar:/opt/robocode/robots -d /opt/robocode/robots "$file" > "/arena/${bot_name}_compile.log" 2>&1
        
        if [ $? -ne 0 ]; then
            echo "❌ CRITICAL: $bot_name failed to compile!"
            cat "/arena/${bot_name}_compile.log"
            BATTLE_READY=false
        else
            echo "✅ $bot_name compiled successfully."
            cat << EOF > /opt/robocode/robots/aibots/${bot_name}.properties
robot.java.source.included=true
robot.version=1.0
robot.author.name=AI
robot.classname=aibots.${bot_name}
robot.name=${bot_name}
EOF
        fi
    done
    
    # 2. Execution or Abort
    if [ "$BATTLE_READY" = true ]; then
        CURRENT_TPS=$(cat /arena/tps.config 2>/dev/null || echo 100)
        
        EXTRA_FLAGS=""
        if [ "$SPEED_RUN" = "true" ] && [ "$RECORD_VIDEO" != "true" ]; then
            echo "⚡ Speed-run mode: Adding -nodisplay flag."
            EXTRA_FLAGS="-nodisplay"
        fi

        FFMPEG_PID=""
        if [ "$RECORD_VIDEO" = "true" ]; then
            VIDEO_OUT="/arena/latest_battle.mp4"
            if [ -f "/arena/video_output.path" ]; then
                CUSTOM_OUT=$(cat /arena/video_output.path | tr -d '\r\n')
                if [ -n "$CUSTOM_OUT" ]; then
                    VIDEO_OUT="$CUSTOM_OUT"
                fi
            fi
            mkdir -p "$(dirname "$VIDEO_OUT")"
            echo "🎬 Recording battle to ${VIDEO_OUT}..."
            ffmpeg -y -loglevel warning \
                -f x11grab -framerate "${RECORD_FPS}" -video_size "${RECORD_RES}" \
                -i :99.0 \
                -c:v libx264 -preset fast -crf 16 -pix_fmt yuv420p -movflags +faststart \
                "$VIDEO_OUT" > /arena/ffmpeg.log 2>&1 &
            FFMPEG_PID=$!
        fi

        echo "Executing battle at TPS ${CURRENT_TPS}..."
        
        # Reverting to the official robocode.sh script as requested
        cd /opt/robocode
        # Run in background to allow auto-closing logic
        ./robocode.sh -nosound $EXTRA_FLAGS -tps ${CURRENT_TPS} -battle /arena/match.battle -results /arena/results.csv > /arena/battle.log 2>&1 &
        ROBO_PID=$!

        # Wait for the results file to be created
        while [ ! -f /arena/results.csv ]; do
            # Check if Robocode process is still alive
            if ! kill -0 $ROBO_PID 2>/dev/null; then
                break
            fi
            sleep 0.1
        done

        # If it's a GUI run or recorded run, wait 1 second then auto-close.
        # Functional Requirement: Allow final scoreboard/results to be captured in video recordings.
        if { [ "$SPEED_RUN" != "true" ] || [ "$RECORD_VIDEO" = "true" ]; } && [ -f /arena/results.csv ]; then
            echo "Results detected. Waiting 1 second for recording before auto-closing..."
            sleep 1
            # Kill the java process to close the UI and results dialog
            pkill -f "robocode.Robocode" 2>/dev/null
            # Also kill the shell script wrapper
            kill $ROBO_PID 2>/dev/null
        fi

        # Ensure Robocode process is fully reaped
        wait $ROBO_PID 2>/dev/null

        # Gracefully stop FFmpeg so the MP4 moov atom is flushed cleanly
        if [ -n "$FFMPEG_PID" ]; then
            kill -TERM "$FFMPEG_PID" 2>/dev/null || true
            wait "$FFMPEG_PID" 2>/dev/null || true
            echo "✅ Recording finalized: ${VIDEO_OUT}"
        fi
        echo "Battle execution cycle complete."
    else
        echo "⚠️ Compilation failed for one or more bots. Skipping GUI battle."
        # Unblock Python by creating the expected file, but mark it as a failure
        echo "COMPILATION_FAILED" > /arena/results.csv
    fi
  fi
  sleep 0.1
done
