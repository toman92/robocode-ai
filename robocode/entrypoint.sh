#!/bin/bash
# Ensure the shared robots directory exists
mkdir -p /arena/robots/aibots

# Create a symbolic link so Robocode uses the shared volume for robots and data
# This allows the orchestrator to read the telemetry.log files written by AdvancedRobots
rm -rf /opt/robocode/robots
ln -s /arena/robots /opt/robocode/robots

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
        if [ "$SPEED_RUN" = "true" ]; then
            echo "⚡ Speed-run mode: Adding -nodisplay flag."
            EXTRA_FLAGS="-nodisplay"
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

        # If it's a GUI run (not speed-run), wait 1 second then auto-close.
        # Functional Requirement: Allow results to be captured in screen recordings.
        if [ "$SPEED_RUN" != "true" ] && [ -f /arena/results.csv ]; then
            echo "Results detected. Waiting 1 second for recording before auto-closing..."
            sleep 1
            # Kill the java process to close the UI and results dialog
            pkill -f "robocode.Robocode" 2>/dev/null
            # Also kill the shell script wrapper
            kill $ROBO_PID 2>/dev/null
        fi

        # Ensure the process is fully reaped
        wait $ROBO_PID 2>/dev/null
        echo "Battle execution cycle complete."
    else
        echo "⚠️ Compilation failed for one or more bots. Skipping GUI battle."
        # Unblock Python by creating the expected file, but mark it as a failure
        echo "COMPILATION_FAILED" > /arena/results.csv
    fi
  fi
  sleep 0.1
done
