package aibots;

import robocode.*;

public class [NAME] extends Robot {
    double enemyX, enemyY;
    boolean targetFound = false;

    public void run() {
        while (true) {
            // Write strategy here
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        targetFound = true;
        double absoluteBearing = getHeading() + e.getBearing();
        enemyX = getX() + e.getDistance() * Math.sin(Math.toRadians(absoluteBearing));
        enemyY = getY() + e.getDistance() * Math.cos(Math.toRadians(absoluteBearing));
    }

    public void aimAtTarget() {
        double absoluteBearing = Math.toDegrees(Math.atan2(enemyX - getX(), enemyY - getY()));
        double gunTurn = absoluteBearing - getGunHeading();
        while (gunTurn > 180) gunTurn -= 360;
        while (gunTurn < -180) gunTurn += 360;
        turnGunRight(gunTurn);
    }
}
