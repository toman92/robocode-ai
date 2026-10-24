package aibots;

import robocode.*;
import java.awt.Color;
import java.awt.geom.Point2D;

/**
 * [NAME] - A Professional Basic Robot.
 * This bot includes predictive aiming and wall avoidance.
 */
public class [NAME] extends Robot {

    // =====================================================================
    // SECTION 1: READ-ONLY STATE VARIABLES
    // =====================================================================
    double enemyX, enemyY;
    double enemyDistance, enemyVelocity;
    double enemyHeading, enemyBearing;
    double enemyEnergy, enemyEnergyChange;
    String enemyName;
    boolean targetFound = false;

    public void run() {
        setColors(Color.RED, Color.BLACK, Color.WHITE);

        while (true) {
            // =====================================================================
            // SECTION 2: YOUR STRATEGY LOOP
            // =====================================================================
            
            // turnRadarRight(360);
        }
    }

    // =====================================================================
    // SECTION 3: CORE SYSTEM & HELPER METHODS
    // =====================================================================

    public void onScannedRobot(ScannedRobotEvent e) {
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

    public void aimAtTargetPredictive(double bulletPower) {
        if (!targetFound) return;
        double bulletSpeed = 20 - (3 * bulletPower);
        long time = (long)(enemyDistance / bulletSpeed);
        double futureX = enemyX + Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        double futureY = enemyY + Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        double absoluteBearing = getAbsoluteBearing(getX(), getY(), futureX, futureY);
        double gunTurn = normalizeAngle(absoluteBearing - getGunHeading());
        turnGunRight(gunTurn);
    }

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
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }
}
