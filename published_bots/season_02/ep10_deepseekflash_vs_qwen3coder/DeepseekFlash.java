package aibots;

import robocode.*;
import java.awt.Color;
import static robocode.util.Utils.normalRelativeAngle;

public class DeepseekFlash extends TelemetryRobot {
    private double enemyBearing, enemyDistance, enemyHeading, enemyVelocity;
    private double enemyX, enemyY;
    private double lastEnemyEnergy = 100;
    private double moveDirection = 1;
    private double firePower = 2.0;
    private boolean enemyDetected = false;
    private double lastEnemyHeading = 0;
    private double enemyTurnRate = 0;
    private double strafeDir = 1;
    private int wallStuck = 0;
    private double lastX, lastY;
    private long lastScanTime = 0;
    private long lastFireTime = 0;
    private double lastEnemyX = 0, lastEnemyY = 0;
    private long lastEnemyTime = 0;
    private double lastEnemyHeadingRad = 0;
    private double enemyAngularVel = 0;
    private double[] scanHistoryX = new double[10];
    private double[] scanHistoryY = new double[10];
    private long[] scanHistoryT = new long[10];
    private int scanIdx = 0;
    private int scanCount = 0;
    private double lastEnemyEnergy2 = 100;
    private long lastDodgeTime = 0;
    private double dodgePhase = 0;
    private double lastGunTurn = 0;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setColors(Color.BLACK, Color.RED, Color.YELLOW);

        lastX = getX();
        lastY = getY();

        while (true) {
            if (enemyDetected) {
                double radarTurn = normalRelativeAngle(enemyBearing + getHeadingRadians() - getRadarHeadingRadians());
                setTurnRadarRight(Math.toDegrees(radarTurn) * 2.0);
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

        double margin = 100;
        double x = getX(), y = getY();
        boolean nearWall = x < margin || x > getBattleFieldWidth() - margin
                        || y < margin || y > getBattleFieldHeight() - margin;

        if (Math.abs(getX() - lastX) < 1 && Math.abs(getY() - lastY) < 1) {
            wallStuck++;
        } else {
            wallStuck = 0;
        }
        lastX = getX();
        lastY = getY();

        if (nearWall || wallStuck > 3) {
            double centerAngle = Math.atan2(getBattleFieldWidth() / 2 - x, getBattleFieldHeight() / 2 - y);
            double turn = normalRelativeAngle(centerAngle - getHeadingRadians());
            setTurnRight(Math.toDegrees(turn));
            setAhead(180);
            if (wallStuck > 3) {
                strafeDir *= -1;
                wallStuck = 0;
            }
            return;
        }

        // Random pause dodging: occasionally freeze to break predictive aim
        if (getTime() - lastDodgeTime > 20 && Math.random() < 0.08) {
            lastDodgeTime = getTime();
            dodgePhase = 1;
        }
        if (dodgePhase > 0) {
            dodgePhase--;
            setAhead(0);
            setTurnRight(0);
            return;
        }

        double desiredDistance = 220;
        if (enemyDistance < desiredDistance - 60) {
            moveDirection = -1;
        } else if (enemyDistance > desiredDistance + 60) {
            moveDirection = 1;
        } else {
            moveDirection = 1;
        }

        double distError = enemyDistance - desiredDistance;
        double radialComponent = Math.max(-0.6, Math.min(0.6, distError / 180.0));
        double moveAngle = bearing + (Math.PI / 2) * strafeDir + radialComponent * Math.PI;

        setTurnRight(Math.toDegrees(normalRelativeAngle(moveAngle - getHeadingRadians())));
        setAhead(150 * moveDirection);

        if (Math.random() < 0.025) {
            strafeDir *= -1;
        }
    }

    private void doGun() {
        if (enemyDistance < 150) firePower = 3.0;
        else if (enemyDistance < 350) firePower = 2.0;
        else firePower = 1.5;

        double bulletSpeed = 20 - 3 * firePower;

        // Estimate enemy velocity from scan history
        double vx = 0, vy = 0;
        if (scanCount >= 2) {
            int i1 = (scanIdx - 1 + 10) % 10;
            int i2 = (scanIdx - 2 + 10) % 10;
            long dt = scanHistoryT[i1] - scanHistoryT[i2];
            if (dt > 0) {
                vx = (scanHistoryX[i1] - scanHistoryX[i2]) / dt;
                vy = (scanHistoryY[i1] - scanHistoryY[i2]) / dt;
            }
        } else {
            vx = Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity;
            vy = Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity;
        }

        // Iterative prediction with turn-rate extrapolation
        double predictedX = enemyX, predictedY = enemyY;
        double predHeading = enemyHeading;
        double t = 0;
        for (int i = 0; i < 25; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            t = dist / bulletSpeed;
            predHeading = enemyHeading + enemyTurnRate * t;
            double speed = Math.sqrt(vx * vx + vy * vy);
            predictedX = enemyX + Math.sin(Math.toRadians(predHeading)) * speed * t;
            predictedY = enemyY + Math.cos(Math.toRadians(predHeading)) * speed * t;
        }

        predictedX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predictedX));
        predictedY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predictedY));

        double angleToPredicted = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(angleToPredicted - getGunHeadingRadians());
        setTurnGunRight(Math.toDegrees(gunTurn));
        lastGunTurn = gunTurn;

        // Fire when aligned; tighter tolerance at close range
        double tolerance = enemyDistance < 200 ? Math.toRadians(2) : Math.toRadians(4);
        if (Math.abs(gunTurn) < tolerance && getEnergy() > firePower + 0.5
            && getTime() - lastFireTime > 1) {
            fire(firePower);
            lastFireTime = getTime();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyDetected = true;
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeading();
        enemyVelocity = e.getVelocity();

        double headingDelta = normalRelativeAngle(Math.toRadians(e.getHeading() - lastEnemyHeading));
        enemyTurnRate = headingDelta;
        lastEnemyHeading = e.getHeading();

        double angle = getHeadingRadians() + e.getBearingRadians();
        enemyX = getX() + Math.sin(angle) * e.getDistance();
        enemyY = getY() + Math.cos(angle) * e.getDistance();

        // Record scan history
        scanHistoryX[scanIdx] = enemyX;
        scanHistoryY[scanIdx] = enemyY;
        scanHistoryT[scanIdx] = getTime();
        scanIdx = (scanIdx + 1) % 10;
        if (scanCount < 10) scanCount++;

        // Detect enemy firing and dodge
        double energyDrop = lastEnemyEnergy - e.getEnergy();
        if (energyDrop > 0 && energyDrop <= 3) {
            strafeDir *= -1;
            moveDirection *= -1;
            if (Math.random() < 0.5) {
                dodgePhase = 2;
            }
        }
        lastEnemyEnergy = e.getEnergy();
        lastScanTime = getTime();
    }

    public void onHitByBullet(HitByBulletEvent e) {
        strafeDir *= -1;
        moveDirection *= -1;
        dodgePhase = 2;
    }

    public void onHitWall(HitWallEvent e) {
        strafeDir *= -1;
        moveDirection *= -1;
        wallStuck = 0;
    }
}