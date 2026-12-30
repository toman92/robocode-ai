package aibots;

import robocode.*;
import java.awt.Color;
import static robocode.util.Utils.normalRelativeAngle;

public class DeepseekFlash extends TelemetryRobot {
    private double enemyBearing;
    private double enemyDistance;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyX, enemyY;
    private double lastEnemyEnergy = 100;
    private double direction = 1;
    private double moveDirection = 1;
    private double firePower = 2.0;
    private boolean enemyDetected = false;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setColors(Color.BLACK, Color.RED, Color.YELLOW);

        turnRadarRight(360);

        while (true) {
            if (enemyDetected) {
                double radarTurn = normalRelativeAngle(enemyBearing - getRadarHeadingRadians());
                turnRadarRight(Math.toDegrees(radarTurn * 2));
                doMovement();
                doGun();
            } else {
                turnRadarRight(45);
            }
            execute();
        }
    }

    private void doMovement() {
        double angleToEnemy = Math.toDegrees(Math.atan2(enemyX - getX(), enemyY - getY()));
        double bearing = normalRelativeAngle(Math.toRadians(angleToEnemy - getHeading()));

        double desiredDistance = 250;
        if (enemyDistance < desiredDistance - 50) {
            moveDirection = -1;
        } else if (enemyDistance > desiredDistance + 50) {
            moveDirection = 1;
        } else {
            moveDirection = 1;
        }

        double moveAngle = bearing + (Math.PI / 2) * direction;

        double x = getX(), y = getY();
        double margin = 60;
        if (x < margin || x > getBattleFieldWidth() - margin || y < margin || y > getBattleFieldHeight() - margin) {
            double centerAngle = Math.toDegrees(Math.atan2(getBattleFieldWidth() / 2 - x, getBattleFieldHeight() / 2 - y));
            moveAngle = normalRelativeAngle(Math.toRadians(centerAngle - getHeading()));
        }

        setTurnRight(Math.toDegrees(normalRelativeAngle(moveAngle - getHeading())));
        setAhead(100 * moveDirection);

        if (Math.random() < 0.01) {
            direction *= -1;
        }
    }

    private void doGun() {
        if (enemyDistance < 200) firePower = 3.0;
        else if (enemyDistance < 400) firePower = 2.0;
        else firePower = 1.0;

        double bulletSpeed = 20 - 3 * firePower;
        double t = 0;
        double predictedX = enemyX, predictedY = enemyY;

        for (int i = 0; i < 10; i++) {
            double dx = enemyX - getX();
            double dy = enemyY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            t = dist / bulletSpeed;
            predictedX = enemyX + Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity * t;
            predictedY = enemyY + Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity * t;
        }

        double angleToPredicted = Math.toDegrees(Math.atan2(predictedX - getX(), predictedY - getY()));
        double gunTurn = normalRelativeAngle(Math.toRadians(angleToPredicted - getGunHeading()));
        setTurnGunRight(Math.toDegrees(gunTurn));

        if (Math.abs(gunTurn) < Math.toRadians(5) && getEnergy() > firePower) {
            fire(firePower);
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyDetected = true;
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();

        double angle = getHeadingRadians() + e.getBearingRadians();
        enemyX = getX() + Math.sin(angle) * e.getDistance();
        enemyY = getY() + Math.cos(angle) * e.getDistance();

        if (lastEnemyEnergy - e.getEnergy() > 0) {
            direction *= -1;
        }
        lastEnemyEnergy = e.getEnergy();
    }
}