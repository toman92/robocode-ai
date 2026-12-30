package aibots;

import robocode.*;
import java.awt.Color;
import static robocode.util.Utils.normalRelativeAngle;

public class DeepseekFlash extends TelemetryRobot {
    private double enemyBearing, enemyDistance, enemyHeading, enemyVelocity;
    private double enemyX, enemyY;
    private double lastEnemyEnergy = 100;
    private double direction = 1;
    private double moveDirection = 1;
    private double firePower = 2.0;
    private boolean enemyDetected = false;
    private double lastEnemyHeading = 0;
    private double enemyTurnRate = 0;
    private long lastScanTime = 0;
    private double strafeDir = 1;
    private int wallStuck = 0;
    private double lastX, lastY;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setColors(Color.BLACK, Color.RED, Color.YELLOW);

        lastX = getX();
        lastY = getY();

        while (true) {
            if (enemyDetected) {
                // Radar lock: keep radar on enemy
                double radarTurn = normalRelativeAngle(enemyBearing + getHeadingRadians() - getRadarHeadingRadians());
                setTurnRadarRight(Math.toDegrees(radarTurn) * 1.8);
                doMovement();
                doGun();
            } else {
                setTurnRadarRight(45);
            }
            execute();
        }
    }

    private void doMovement() {
        double angleToEnemy = Math.atan2(enemyX - getX(), enemyY - getY());
        double bearing = normalRelativeAngle(angleToEnemy - getHeadingRadians());

        // Wall safety: check ahead
        double margin = 80;
        double x = getX(), y = getY();
        boolean nearWall = x < margin || x > getBattleFieldWidth() - margin
                        || y < margin || y > getBattleFieldHeight() - margin;

        // Detect if we're stuck
        if (Math.abs(getX() - lastX) < 1 && Math.abs(getY() - lastY) < 1) {
            wallStuck++;
        } else {
            wallStuck = 0;
        }
        lastX = getX();
        lastY = getY();

        if (nearWall || wallStuck > 3) {
            // Head toward center
            double centerAngle = Math.atan2(getBattleFieldWidth() / 2 - x, getBattleFieldHeight() / 2 - y);
            double turn = normalRelativeAngle(centerAngle - getHeadingRadians());
            setTurnRight(Math.toDegrees(turn));
            setAhead(150);
            if (wallStuck > 3) {
                strafeDir *= -1;
                wallStuck = 0;
            }
            return;
        }

        // Orbit at preferred distance with strafing
        double desiredDistance = 220;
        if (enemyDistance < desiredDistance - 40) {
            moveDirection = -1;
        } else if (enemyDistance > desiredDistance + 40) {
            moveDirection = 1;
        } else {
            moveDirection = 1;
        }

        // Perpendicular strafe with slight randomness
        double moveAngle = bearing + (Math.PI / 2) * strafeDir;

        // Add slight forward/back component to keep distance
        double distError = enemyDistance - desiredDistance;
        double radialComponent = Math.max(-0.5, Math.min(0.5, distError / 200.0));
        moveAngle = bearing + (Math.PI / 2) * strafeDir + radialComponent * Math.PI;

        setTurnRight(Math.toDegrees(normalRelativeAngle(moveAngle - getHeadingRadians())));
        setAhead(120 * moveDirection);

        // Flip strafe occasionally or when enemy fires
        if (Math.random() < 0.015) {
            strafeDir *= -1;
        }
    }

    private void doGun() {
        if (enemyDistance < 150) firePower = 3.0;
        else if (enemyDistance < 350) firePower = 2.0;
        else firePower = 1.5;

        double bulletSpeed = 20 - 3 * firePower;

        // Iterative linear prediction with turn-rate extrapolation
        double predictedX = enemyX, predictedY = enemyY;
        double predHeading = enemyHeading;
        double t = 0;

        for (int i = 0; i < 15; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            t = dist / bulletSpeed;
            predHeading = enemyHeading + enemyTurnRate * t;
            predictedX = enemyX + Math.sin(Math.toRadians(predHeading)) * enemyVelocity * t;
            predictedY = enemyY + Math.cos(Math.toRadians(predHeading)) * enemyVelocity * t;
        }

        // Clamp prediction to battlefield
        predictedX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predictedX));
        predictedY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predictedY));

        double angleToPredicted = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(angleToPredicted - getGunHeadingRadians());
        setTurnGunRight(Math.toDegrees(gunTurn));

        // Fire when gun is aligned and we have energy
        if (Math.abs(gunTurn) < Math.toRadians(3) && getEnergy() > firePower + 0.5) {
            fire(firePower);
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyDetected = true;
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();

        // Track enemy turn rate for better prediction
        double headingDelta = normalRelativeAngle(Math.toRadians(e.getHeading() - lastEnemyHeading));
        enemyTurnRate = headingDelta;
        lastEnemyHeading = e.getHeading();

        double angle = getHeadingRadians() + e.getBearingRadians();
        enemyX = getX() + Math.sin(angle) * e.getDistance();
        enemyY = getY() + Math.cos(angle) * e.getDistance();

        // Detect enemy firing (energy drop) and dodge
        if (lastEnemyEnergy - e.getEnergy() > 0 && lastEnemyEnergy - e.getEnergy() <= 3) {
            strafeDir *= -1;
            direction *= -1;
        }
        lastEnemyEnergy = e.getEnergy();
        lastScanTime = getTime();
    }

    public void onHitByBullet(HitByBulletEvent e) {
        // Change direction when hit
        strafeDir *= -1;
        direction *= -1;
    }

    public void onHitWall(HitWallEvent e) {
        strafeDir *= -1;
        moveDirection *= -1;
        wallStuck = 0;
    }
}