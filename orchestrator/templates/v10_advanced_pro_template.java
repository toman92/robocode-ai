package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.lang.Math;

/**
 * [NAME] - A Professional Advanced AI Robot.
 * This bot includes advanced predictive aiming and wall avoidance helpers.
 */
public class [NAME] extends TelemetryRobot {

    // =====================================================================
    // SECTION 1: READ-ONLY STATE VARIABLES
    // DO NOT MODIFY THESE VARIABLES. They are updated automatically.
    // =====================================================================
    double enemyX, enemyY;
    double enemyDistance, enemyVelocity;
    double enemyHeading, enemyBearing;
    double enemyEnergy, enemyEnergyChange;
    String enemyName;
    boolean targetFound = false;

    public void run() {
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setColors(Color.BLACK, Color.YELLOW, Color.ORANGE);

        while (true) {
            // =====================================================================
            // SECTION 2: YOUR STRATEGY LOGIC GOES HERE
            // =====================================================================
            
            execute();
        }
    }

    // =====================================================================
    // SECTION 3: CORE SYSTEM & EVENT HANDLERS
    // DO NOT TOUCH. Required for telemetry.
    // =====================================================================

    public void onScannedRobot(ScannedRobotEvent e) {
        super.onScannedRobot(e);
        targetFound = true;
        enemyName = e.getName();
        enemyBearing = e.getBearing();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();
        
        double oldEnergy = enemyEnergy;
        enemyEnergy = e.getEnergy();
        enemyEnergyChange = oldEnergy - enemyEnergy;

        double absoluteBearing = getHeading() + enemyBearing;
        enemyX = getX() + enemyDistance * Math.sin(Math.toRadians(absoluteBearing));
        enemyY = getY() + enemyDistance * Math.cos(Math.toRadians(absoluteBearing));
    }

    public void onHitByBullet(HitByBulletEvent e) { super.onHitByBullet(e); }
    public void onHitRobot(HitRobotEvent e) { super.onHitRobot(e); }
    public void onHitWall(HitWallEvent e) { super.onHitWall(e); }
    public void onWin(WinEvent e) { super.onWin(e); }
    public void onDeath(DeathEvent e) { super.onDeath(e); }

    // =====================================================================
    // SECTION 4: ADVANCED HELPER METHODS
    // =====================================================================

    /**
     * Aims the gun using linear prediction.
     */
    public void aimAtTargetPredictive(double bulletPower) {
        if (!targetFound) return;
        double bulletSpeed = 20 - (3 * bulletPower);
        long time = (long)(enemyDistance / bulletSpeed);
        
        double futureX = enemyX + Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        double futureY = enemyY + Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        
        double absoluteBearing = getAbsoluteBearing(getX(), getY(), futureX, futureY);
        double gunTurn = normalizeAngle(absoluteBearing - getGunHeading());
        setTurnGunRight(gunTurn);
    }

    /**
     * Checks if the robot is near a wall.
     */
    public boolean isNearWall(double margin) {
        return (getX() < margin || getX() > getBattleFieldWidth() - margin ||
                getY() < margin || getY() > getBattleFieldHeight() - margin);
    }

    public double getAbsoluteBearing(double x1, double y1, double x2, double y2) {
        double rawAngle = Math.toDegrees(Math.atan2(x2 - x1, y2 - y1));
        return rawAngle >= 0 ? rawAngle : rawAngle + 360;
    }

    public double getDistance(double x1, double y1, double x2, double y2) {
        return Math.hypot(x2 - x1, y2 - y1);
    }

    public double normalizeAngle(double angle) {
        return Utils.normalRelativeAngleDegrees(angle);
    }
}
