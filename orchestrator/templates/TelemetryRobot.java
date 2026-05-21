package aibots;

import robocode.*;
import robocode.RobocodeFileWriter;
import java.io.IOException;

/**
 * [INTERNAL SYSTEM CLASS]
 * Handles telemetry logging for the commentary system.
 * DO NOT MODIFY THIS CLASS.
 */
public abstract class TelemetryRobot extends AdvancedRobot {
    private StringBuilder telemetryBuffer = new StringBuilder();

    protected void logTelemetry(String json) {
        telemetryBuffer.append("[TELEMETRY] ").append(json).append("\n");
    }

    @Override
    public void onRoundEnded(RoundEndedEvent e) {
        try {
            RobocodeFileWriter writer = new RobocodeFileWriter(getDataFile("telemetry.log").getAbsolutePath(), true);
            writer.write(telemetryBuffer.toString());
            writer.close();
            telemetryBuffer.setLength(0);
        } catch (IOException ex) {
            // Quietly fail
        }
    }

    // =====================================================================
    // SYSTEM TELEMETRY LOGGING
    // These methods ensure the commentary system has match data.
    // =====================================================================

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"scanned\", \"target\": \"" + e.getName() + "\"}");
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"hit_by_bullet\", \"shooter\": \"" + e.getName() + "\", \"damage\": " + (e.getPower() * 4 + Math.max(0, e.getPower() - 1) * 2) + "}");
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"bullet_hit\", \"target\": \"" + e.getName() + "\"}");
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"hit_robot\", \"target\": \"" + e.getName() + "\"}");
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"hit_wall\"}");
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"robot_death\", \"target\": \"" + e.getName() + "\"}");
    }

    @Override
    public void onDeath(DeathEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"death\"}");
    }

    @Override
    public void onWin(WinEvent e) {
        logTelemetry("{\"turn\": " + getTime() + ", \"bot\": \"" + getName() + "\", \"event\": \"win\"}");
    }
}
