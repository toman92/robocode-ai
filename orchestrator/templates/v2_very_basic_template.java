package aibots;

import robocode.*;
import java.awt.Color;
import java.lang.Math;

public class [NAME] extends Robot {

    // =====================================================================
    // SECTION 1: READ-ONLY STATE VARIABLES
    // DO NOT MODIFY THESE VARIABLES. They are updated automatically.
    // You can read these variables to make strategy decisions.
    // =====================================================================
    double enemyX, enemyY;
    double enemyDistance, enemyVelocity;
    double enemyHeading, enemyBearing;
    String enemyName;
    boolean targetFound = false;

    public void run() {
        setColors(Color.BLACK, Color.RED, Color.WHITE);

        // =====================================================================
        // SECTION 2: YOUR STRATEGY LOOP
        // Write your combat loop here. Include your own 'while(true)'.
        // 
        // AVAILABLE COMMANDS:
        // - Movement: ahead(double), back(double), turnRight(double), turnLeft(double)
        // - Gun/Radar: turnGunRight(double), turnGunLeft(double), turnRadarRight(double), turnRadarLeft(double), fire(double)
        // - Info: getX(), getY(), getHeading(), getGunHeading(), getRadarHeading(), getEnergy(), getBattleFieldWidth(), getBattleFieldHeight()
        // - Helper Methods: aimAtTarget(), getAbsoluteBearing(double, double, double, double), getDistance(double, double, double, double), normalizeAngle(double)
        // =====================================================================
    }

    // =====================================================================
    // SECTION 3: CORE SYSTEM & HELPER METHODS
    // DO NOT TOUCH ANYTHING BELOW THIS LINE.
    // =====================================================================

    public void onScannedRobot(ScannedRobotEvent e) {
        // Automatically updates the state variables when the radar detects a bot.
        targetFound = true;
        enemyName = e.getName();
        enemyBearing = e.getBearing();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();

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
        turnGunRight(gunTurn);
    }

    /**
     * Calculates the absolute bearing between two grid points in degrees.
     * Robocode's grid has 0 degrees pointing North.
     */
    public double getAbsoluteBearing(double x1, double y1, double x2, double y2) {
        double rawAngle = Math.toDegrees(Math.atan2(x2 - x1, y2 - y1));
        return rawAngle >= 0 ? rawAngle : rawAngle + 360;
    }

    /**
     * Calculates the direct distance between two coordinates.
     */
    public double getDistance(double x1, double y1, double x2, double y2) {
        return Math.hypot(x2 - x1, y2 - y1);
    }

    /**
     * Normalizes an angle to be between -180 and 180 degrees.
     */
    public double normalizeAngle(double angle) {
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }
}
