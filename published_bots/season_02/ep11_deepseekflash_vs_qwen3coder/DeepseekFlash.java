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
    private long lastFireTime = 0;
    private double[] scanHistoryX = new double[12];
    private double[] scanHistoryY = new double[12];
    private long[] scanHistoryT = new long[12];
    private int scanIdx = 0;
    private int scanCount = 0;
    private long lastDodgeTime = 0;
    private double dodgePhase = 0;
    private double lastGunTurn = 0;
    private double lastEnemyHeadingRad = 0;
    private long lastEnemyTime = 0;
    private double enemyAngularVel = 0;
    private double lastEnemyX = 0, lastEnemyY = 0;
    private long lastEnemyTime2 = 0;
    private double enemySpeed = 0;
    private double enemyHeadingRad = 0;
    private int radarLockTurns = 0;
    private double lastRadarTurn = 0;
    private double avgEnemySpeed = 0;
    private int speedSamples = 0;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setColors(Color.BLACK, Color.RED, Color.YELLOW);

        lastX = getX();
        lastY = getY();

        while (true) {
            if (enemyDetected) {
                // Tight radar lock: overshoot slightly to keep lock
                double radarTurn = normalRelativeAngle(enemyBearing + getHeadingRadians() - getRadarHeadingRadians());
                double overshoot = Math.signum(radarTurn) * Math.toRadians(12);
                setTurnRadarRight(Math.toDegrees(radarTurn + overshoot));
                doMovement();
                doGun();
            } else {
                setTurnRadarRight(60);
            }
            execute();
        }
    }

    private void doMovement() {
        double angleToEnemy = Math.atan2(enemyX - getX(), enemyY - getY());
        double bearing = normalRelativeAngle(angleToEnemy - getHeadingRadians());

        double margin = 110;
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
            setAhead(200);
            if (wallStuck > 3) {
                strafeDir *= -1;
                wallStuck = 0;
            }
            return;
        }

        // Random pause dodging
        if (getTime() - lastDodgeTime > 18 && Math.random() < 0.10) {
            lastDodgeTime = getTime();
            dodgePhase = 1;
        }
        if (dodgePhase > 0) {
            dodgePhase--;
            setAhead(0);
            setTurnRight(0);
            return;
        }

        // Distance control: keep 200-280 range
        double desiredDistance = 240;
        if (enemyDistance < desiredDistance - 70) {
            moveDirection = -1;
        } else if (enemyDistance > desiredDistance + 70) {
            moveDirection = 1;
        }

        double distError = enemyDistance - desiredDistance;
        double radialComponent = Math.max(-0.7, Math.min(0.7, distError / 160.0));
        double moveAngle = bearing + (Math.PI / 2) * strafeDir + radialComponent * Math.PI;

        setTurnRight(Math.toDegrees(normalRelativeAngle(moveAngle - getHeadingRadians())));
        setAhead(170 * moveDirection);

        // More frequent strafe flips to break pattern
        if (Math.random() < 0.035) {
            strafeDir *= -1;
        }
    }

    private void doGun() {
        if (enemyDistance < 140) firePower = 3.0;
        else if (enemyDistance < 320) firePower = 2.0;
        else firePower = 1.5;

        double bulletSpeed = 20 - 3 * firePower;

        // Compute enemy velocity from scan history (more reliable)
        double vx = 0, vy = 0;
        if (scanCount >= 3) {
            int i1 = (scanIdx - 1 + 12) % 12;
            int i2 = (scanIdx - 3 + 12) % 12;
            long dt = scanHistoryT[i1] - scanHistoryT[i2];
            if (dt > 0) {
                vx = (scanHistoryX[i1] - scanHistoryX[i2]) / dt;
                vy = (scanHistoryY[i1] - scanHistoryY[i2]) / dt;
            }
        } else {
            vx = Math.sin(enemyHeadingRad) * enemyVelocity;
            vy = Math.cos(enemyHeadingRad) * enemyVelocity;
        }

        double speed = Math.sqrt(vx * vx + vy * vy);
        if (speed > 0.1) {
            avgEnemySpeed = (avgEnemySpeed * speedSamples + speed) / (speedSamples + 1);
            speedSamples = Math.min(speedSamples + 1, 20);
        }

        // Iterative prediction with turn-rate extrapolation
        double predictedX = enemyX, predictedY = enemyY;
        double predHeading = enemyHeadingRad;
        double t = 0;
        for (int i = 0; i < 30; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            t = dist / bulletSpeed;
            predHeading = enemyHeadingRad + enemyAngularVel * t;
            predictedX = enemyX + Math.sin(predHeading) * speed * t;
            predictedY = enemyY + Math.cos(predHeading) * speed * t;
        }

        predictedX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predictedX));
        predictedY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predictedY));

        double angleToPredicted = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(angleToPredicted - getGunHeadingRadians());
        setTurnGunRight(Math.toDegrees(gunTurn));
        lastGunTurn = gunTurn;

        // Tighter tolerance for better hit rate
        double tolerance = enemyDistance < 200 ? Math.toRadians(1.5) : Math.toRadians(3);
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
        enemyHeadingRad = Math.toRadians(e.getHeading());
        enemyVelocity = e.getVelocity();

        // Compute angular velocity (turn rate) properly
        long now = getTime();
        if (lastEnemyTime2 > 0) {
            long dt = now - lastEnemyTime2;
            if (dt > 0) {
                double headingDelta = normalRelativeAngle(enemyHeadingRad - lastEnemyHeadingRad);
                enemyAngularVel = headingDelta / dt;
            }
        }
        lastEnemyHeadingRad = enemyHeadingRad;
        lastEnemyTime2 = now;

        double angle = getHeadingRadians() + e.getBearingRadians();
        enemyX = getX() + Math.sin(angle) * e.getDistance();
        enemyY = getY() + Math.cos(angle) * e.getDistance();

        // Record scan history
        scanHistoryX[scanIdx] = enemyX;
        scanHistoryY[scanIdx] = enemyY;
        scanHistoryT[scanIdx] = getTime();
        scanIdx = (scanIdx + 1) % 12;
        if (scanCount < 12) scanCount++;

        // Detect enemy firing and dodge
        double energyDrop = lastEnemyEnergy - e.getEnergy();
        if (energyDrop > 0 && energyDrop <= 3) {
            strafeDir *= -1;
            moveDirection *= -1;
            if (Math.random() < 0.6) {
                dodgePhase = 2;
            }
        }
        lastEnemyEnergy = e.getEnergy();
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