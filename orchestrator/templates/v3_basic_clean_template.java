package aibots;

import robocode.*;
import java.awt.Color;
import java.lang.Math;

public class [NAME] extends Robot {

    // =====================================================================
    // SECTION 1: READ-ONLY STATE VARIABLES
    // DO NOT MODIFY THESE. They are updated automatically.
    // =====================================================================
    double enemyX, enemyY;
    double enemyDistance, enemyVelocity;
    double enemyHeading, enemyBearing;
    String enemyName;
    boolean targetFound = false;

    public void run() {
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setColors(Color.BLUE, Color.WHITE, Color.CYAN);

        while (true) {
            // =====================================================================
            // SECTION 2: YOUR STRATEGY LOGIC GOES HERE
            // =====================================================================
            
            // Example minimal action:
            // turnRadarRight(360);
        }
    }

    // =====================================================================
    // SECTION 3: CORE SYSTEM & HELPER METHODS
    // DO NOT TOUCH.
    // =====================================================================

    public void onScannedRobot(ScannedRobotEvent e) {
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

    public void aimAtTarget() {
        double absoluteBearing = getAbsoluteBearing(getX(), getY(), enemyX, enemyY);
        double gunTurn = normalizeAngle(absoluteBearing - getGunHeading());
        turnGunRight(gunTurn);
    }

    public double getAbsoluteBearing(double x1, double y1, double x2, double y2) {
        double rawAngle = Math.toDegrees(Math.atan2(x2 - x1, y2 - y1));
        return rawAngle >= 0 ? rawAngle : rawAngle + 360;
    }

    public double normalizeAngle(double angle) {
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }
}
