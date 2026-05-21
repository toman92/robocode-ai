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
        // Decouple the vehicle, gun, and radar. (DO NOT TOUCH)
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setColors(Color.DARK_GRAY, Color.CYAN, Color.RED);

        while (true) {
            // =====================================================================
            // SECTION 2: YOUR STRATEGY LOGIC GOES HERE
            // THIS IS THE ONLY SECTION YOU SHOULD EDIT.
            // Remember: Commands like ahead(), turnRadarRight(), and fire() are 
            // blocking. They must complete before the next line of code runs.
            // =====================================================================
            
            // Example Strategy (Delete and replace with your own logic):
            
            // 1. Move to a new position
            // ahead(75);
            // turnRight(30);

            // 2. Scan for enemies (Blocking command, guarantees a full 360 sweep)
            // turnRadarRight(360);

            // 3. Evaluate state and fire if a target was found during the scan
            // if (targetFound) {
            //     aimAtTarget();
            //     if (getEnergy() > 10) {
            //         fire(1); // Fire with power 1
            //     }
            //     targetFound = false; // Reset state for the next loop iteration
            // }

            // =====================================================================
            // END OF STRATEGY LOGIC
            // =====================================================================
        }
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
