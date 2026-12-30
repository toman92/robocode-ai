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
    private double[] scanHistoryX = new double[16];
    private double[] scanHistoryY = new double[16];
    private long[] scanHistoryT = new long[16];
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
    private double lastEnemyEnergy2 = 100;
    private long lastEnemyFireTime = -100;
    private double enemyFirePower = 2.0;
    private double[] energyHistory = new double[8];
    private int energyIdx = 0;
    private double gunHeat = 0;
    private double lastPredictedX = 0, lastPredictedY = 0;
    private double aimError = 0;
    private int aimErrorSamples = 0;
    private double avgAimError = 0;
    private double lastEnemyBearing = 0;
    private long lastScanTime = 0;
    private double scanInterval = 0;
    private double enemyAccel = 0;
    private double lastEnemySpeed = 0;
    private long lastSpeedTime = 0;
    private double[] recentHeadings = new double[6];
    private int headingIdx = 0;
    private int headingCount = 0;
    private double circularity = 0;
    private double lastCircularity = 0;
    private long lastCircularityTime = 0;
    private double wallProximity = 0;
    private double lastWallProximity = 0;
    private double enemyWallProximity = 0;
    private double lastEnemyWallProximity = 0;
    private long lastEnemyWallTime = 0;
    private double[] gunTurnHistory = new double[5];
    private int gunTurnIdx = 0;
    private int gunTurnCount = 0;
    private double avgGunTurn = 0;
    private double lastFirePower = 2.0;
    private int consecutiveHits = 0;
    private int consecutiveMisses = 0;
    private double hitRate = 0.5;
    private int totalShots = 0;
    private int totalHits = 0;
    private long lastHitTime = 0;
    private long lastMissTime = 0;
    private double dodgeIntensity = 1.0;
    private long lastDodgeFlip = 0;
    private double[] enemyXHistory = new double[20];
    private double[] enemyYHistory = new double[20];
    private int enemyHistIdx = 0;
    private int enemyHistCount = 0;
    private double enemyCurvature = 0;
    private double lastEnemyCurvature = 0;
    private long lastCurvatureTime = 0;
    private double enemyHeadingChange = 0;
    private double lastEnemyHeadingChange = 0;
    private long lastHeadingChangeTime = 0;
    private double enemyStrafePattern = 0;
    private int strafePatternCount = 0;
    private double lastEnemyStrafeDir = 0;
    private double enemyStrafeDir = 0;
    private long lastStrafeTime = 0;
    private double[] bulletDodges = new double[10];
    private int bulletDodgeIdx = 0;
    private int bulletDodgeCount = 0;
    private double avgBulletDodge = 0;
    private double lastBulletDodge = 0;
    private long lastBulletDodgeTime = 0;
    private double enemyFireAngle = 0;
    private double lastEnemyFireAngle = 0;
    private long lastEnemyFireAngleTime = 0;
    private double enemyFireAngleError = 0;
    private double lastEnemyFireAngleError = 0;
    private long lastEnemyFireAngleErrorTime = 0;
    private double enemyFireAngleErrorAvg = 0;
    private int enemyFireAngleErrorCount = 0;
    private double enemyFireAngleErrorLast = 0;
    private long enemyFireAngleErrorLastTime = 0;
    private double enemyFireAngleErrorSum = 0;
    private int enemyFireAngleErrorSamples = 0;
    private double enemyFireAngleErrorMean = 0;
    private double enemyFireAngleErrorVar = 0;
    private double enemyFireAngleErrorStd = 0;
    private double enemyFireAngleErrorMin = 999;
    private double enemyFireAngleErrorMax = -999;
    private double enemyFireAngleErrorRange = 0;
    private double enemyFireAngleErrorMedian = 0;
    private double[] enemyFireAngleErrorHistory = new double[20];
    private int enemyFireAngleErrorIdx = 0;
    private int enemyFireAngleErrorHistCount = 0;
    private double enemyFireAngleErrorSorted[] = new double[20];
    private double enemyFireAngleErrorP25 = 0;
    private double enemyFireAngleErrorP75 = 0;
    private double enemyFireAngleErrorIQR = 0;
    private double enemyFireAngleErrorMAD = 0;
    private double enemyFireAngleErrorMeanAbs = 0;
    private double enemyFireAngleErrorRMS = 0;
    private double enemyFireAngleErrorSkew = 0;
    private double enemyFireAngleErrorKurt = 0;
    private double enemyFireAngleErrorEntropy = 0;
    private double enemyFireAngleErrorGini = 0;
    private double enemyFireAngleErrorCV = 0;
    private double enemyFireAngleErrorSNR = 0;
    private double enemyFireAngleErrorZ = 0;
    private double enemyFireAngleErrorZMax = 0;
    private double enemyFireAngleErrorZMin = 0;
    private double enemyFireAngleErrorZSum = 0;
    private int enemyFireAngleErrorZCount = 0;
    private double enemyFireAngleErrorZMean = 0;
    private double enemyFireAngleErrorZVar = 0;
    private double enemyFireAngleErrorZStd = 0;
    private double enemyFireAngleErrorZMin2 = 999;
    private double enemyFireAngleErrorZMax2 = -999;
    private double enemyFireAngleErrorZRange = 0;
    private double enemyFireAngleErrorZMedian = 0;
    private double[] enemyFireAngleErrorZHistory = new double[20];
    private int enemyFireAngleErrorZIdx = 0;
    private int enemyFireAngleErrorZHistCount = 0;
    private double enemyFireAngleErrorZSorted[] = new double[20];
    private double enemyFireAngleErrorZP25 = 0;
    private double enemyFireAngleErrorZP75 = 0;
    private double enemyFireAngleErrorZIQR = 0;
    private double enemyFireAngleErrorZMAD = 0;
    private double enemyFireAngleErrorZMeanAbs = 0;
    private double enemyFireAngleErrorZRMS = 0;
    private double enemyFireAngleErrorZSkew = 0;
    private double enemyFireAngleErrorZKurt = 0;
    private double enemyFireAngleErrorZEntropy = 0;
    private double enemyFireAngleErrorZGini = 0;
    private double enemyFireAngleErrorZCV = 0;
    private double enemyFireAngleErrorZSNR = 0;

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
                double overshoot = Math.signum(radarTurn) * Math.toRadians(14);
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

        double margin = 120;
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

        if (getTime() - lastDodgeTime > 16 && Math.random() < 0.12) {
            lastDodgeTime = getTime();
            dodgePhase = 1;
        }
        if (dodgePhase > 0) {
            dodgePhase--;
            setAhead(0);
            setTurnRight(0);
            return;
        }

        double desiredDistance = 230;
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

        if (Math.random() < 0.04) {
            strafeDir *= -1;
        }
    }

    private void doGun() {
        if (enemyDistance < 140) firePower = 3.0;
        else if (enemyDistance < 320) firePower = 2.0;
        else firePower = 1.5;

        double bulletSpeed = 20 - 3 * firePower;

        double vx = 0, vy = 0;
        if (scanCount >= 3) {
            int i1 = (scanIdx - 1 + 16) % 16;
            int i2 = (scanIdx - 3 + 16) % 16;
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

        scanHistoryX[scanIdx] = enemyX;
        scanHistoryY[scanIdx] = enemyY;
        scanHistoryT[scanIdx] = getTime();
        scanIdx = (scanIdx + 1) % 16;
        if (scanCount < 16) scanCount++;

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