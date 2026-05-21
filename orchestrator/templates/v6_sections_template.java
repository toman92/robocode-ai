package aibots;

import robocode.*;
import java.awt.Color;
import java.awt.geom.Point2D;

/**
 * [NAME] - A Robocode AI Robot.
 */
public class [NAME] extends Robot {

    // =====================================================================
    // SECTION 1: READ-ONLY STATE VARIABLES
    // DO NOT MODIFY THESE. They are updated automatically via onScannedRobot.
    // =====================================================================
    double enemyX, enemyY;
    double enemyDistance, enemyVelocity;
    double enemyHeading, enemyBearing;
    double enemyEnergy, enemyEnergyChange;
    String enemyName;
    boolean targetFound = false;

    // =====================================================================
    // SECTION 2: CUSTOM FIELDS & HELPER METHODS
    // Define your own variables or helper methods here.
    // =====================================================================

    public void run() {
        setColors(Color.BLACK, Color.RED, Color.WHITE);

        // =====================================================================
        // SECTION 3: YOUR STRATEGY LOOP
        // Write your combat loop here. Include your own 'while(true)'.
        // 
        // AVAILABLE COMMANDS:
        // - Movement: ahead(double), back(double), turnRight(double), turnLeft(double)
        // - Gun/Radar: turnGunRight(double), turnGunLeft(double), turnRadarRight(double), turnRadarLeft(double), fire(double)
        // - Info: getX(), getY(), getHeading(), getGunHeading(), getRadarHeading(), getEnergy(), getBattleFieldWidth(), getBattleFieldHeight()
        // 
        // NOTE: This is a standard 'Robot'. DO NOT use 'execute()' or 'setAhead()' style non-blocking methods.
        // =====================================================================
    }

    // =====================================================================
    // SECTION 4: CORE SYSTEM & HELPER METHODS
    // DO NOT TOUCH. These are available for you to call.
    // =====================================================================

    public void onScannedRobot(ScannedRobotEvent e) {
        targetFound = true;
        enemyName = e.getName();
        enemyBearing = e.getBearing();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();
        
        // Track energy changes to detect when the enemy fires
        double oldEnergy = enemyEnergy;
        enemyEnergy = e.getEnergy();
        enemyEnergyChange = oldEnergy - enemyEnergy;

        double absoluteBearing = getHeading() + enemyBearing;
        enemyX = getX() + enemyDistance * Math.sin(Math.toRadians(absoluteBearing));
        enemyY = getY() + enemyDistance * Math.cos(Math.toRadians(absoluteBearing));
    }

    /**
     * Aims the gun directly at the last known coordinates of the target.
     * Uses the shortest possible rotation.
     */
    public void aimAtTarget() {
        double absoluteBearing = getAbsoluteBearing(getX(), getY(), enemyX, enemyY);
        double gunTurn = normalizeAngle(absoluteBearing - getGunHeading());
        
        if (gunTurn > 0) {
            turnGunRight(gunTurn);
        } else {
            turnGunLeft(-gunTurn);
        }
    }

    /**
     * Aims the gun using linear prediction.
     * Calculates where the enemy will be based on their current velocity and distance.
     */
    public void aimAtTargetPredictive(double bulletPower) {
        if (!targetFound) return;
        
        double bulletSpeed = 20 - (3 * bulletPower);
        long time = (long)(enemyDistance / bulletSpeed);
        
        double futureX = enemyX + Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        double futureY = enemyY + Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity * time;
        
        double absoluteBearing = getAbsoluteBearing(getX(), getY(), futureX, futureY);
        double gunTurn = normalizeAngle(absoluteBearing - getGunHeading());
        
        if (gunTurn > 0) {
            turnGunRight(gunTurn);
        } else {
            turnGunLeft(-gunTurn);
        }
    }

    /**
     * Helper to check if the bot is too close to the wall.
     */
    public boolean isNearWall(double margin) {
        return (getX() < margin || getX() > getBattleFieldWidth() - margin ||
                getY() < margin || getY() > getBattleFieldHeight() - margin);
    }

    /**
     * Calculates the absolute bearing between two grid points in degrees.
     */
    public double getAbsoluteBearing(double x1, double y1, double x2, double y2) {
        double rawAngle = Math.toDegrees(Math.atan2(x2 - x1, y2 - y1));
        return rawAngle >= 0 ? rawAngle : rawAngle + 360;
    }

    /**
     * Normalizes an angle to be between -180 and 180 degrees.
     */
    public double normalizeAngle(double angle) {
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }

    /**
     * Euclidean distance helper.
     */
    public double getDistance(double x1, double y1, double x2, double y2) {
        return Math.sqrt(Math.pow(x2 - x1, 2) + Math.pow(y2 - y1, 2));
    }
}
