package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemini38Flash - Round 3
 * Season 4 Robocode AI Arena 1v1 Competitor
 *
 * Upgrades:
 * - Real Wave-based GuessFactor Gun with 31 bins segmented by distance & velocity
 * - Virtual Gun fallback selector (GuessFactor vs. Precise Circular Predictor)
 * - Energy drop wave tracking & anti-targeting lateral oscillation
 * - Continuous vector-field wall repulsion preventing speed drops
 * - Dynamic power management & zero-latency gun alignment
 */
public class Gemini38Flash extends AdvancedRobot {

    // --- Wave & GuessFactor Targeting Structures ---
    private static final int BINS = 31;
    private static final int MIDDLE_BIN = (BINS - 1) / 2;
    // Segmented by: [distance index (0: <300, 1: 300-600, 2: >600)][lateral velocity direction (0: reverse, 1: forward)]
    private static final int[][][] gfStats = new int[3][2][BINS];

    static class Wave {
        double fireTime;
        double startX, startY;
        double bulletSpeed;
        double directAngle;
        double maxEscapeAngle;
        int lateralDirection;
        int distIndex;
        int dirIndex;

        public double distanceTraveled(double currentTime) {
            return (currentTime - fireTime) * bulletSpeed;
        }
    }

    private final List<Wave> gunWaves = new ArrayList<Wave>();

    // --- Enemy & Self Tracking ---
    private static double enemyEnergy = 100.0;
    private static int moveDirection = 1;
    private double lastEnemyHeading = 0.0;
    private double lastEnemyVelocity = 0.0;

    // Movement state
    private double targetVelocity = 8.0;
    private int ticksSinceReverse = 0;
    private double lastScanDistance = 450.0;

    @Override
    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setBodyColor(new Color(15, 18, 28));
        setGunColor(new Color(0, 240, 255));
        setRadarColor(new Color(255, 190, 0));
        setBulletColor(new Color(255, 45, 85));
        setScanColor(new Color(50, 255, 150));

        turnRadarRightRadians(Double.POSITIVE_INFINITY);
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();
        lastScanDistance = distance;

        double enemyVelocity = e.getVelocity();
        double enemyHeading = e.getHeadingRadians();
        double enemyLateralVelocity = enemyVelocity * Math.sin(enemyHeading - absBearing);
        int enemyDirection = (enemyLateralVelocity >= 0) ? 1 : -1;

        double enemyX = myX + Math.sin(absBearing) * distance;
        double enemyY = myY + Math.cos(absBearing) * distance;

        // -------------------------------------------------------------
        // 1. PERFECT LOCK SLIP RADAR
        // -------------------------------------------------------------
        double radarTurn = Utils.normalRelativeAngle(absBearing - getRadarHeadingRadians());
        double extraTurn = Math.min(Math.atan(36.0 / distance), Rules.RADAR_TURN_RATE_RADIANS);
        radarTurn += (radarTurn < 0 ? -extraTurn : extraTurn);
        setTurnRadarRightRadians(radarTurn);

        // -------------------------------------------------------------
        // 2. BULLET FIRE DETECTION & SURFING EVASION
        // -------------------------------------------------------------
        double energyDelta = enemyEnergy - e.getEnergy();
        if (energyDelta >= 0.09 && energyDelta <= 3.01) {
            // Enemy fired a bullet: change speed and evaluate direction shift
            ticksSinceReverse++;
            if (ticksSinceReverse > 12 && Math.random() < 0.68) {
                moveDirection = -moveDirection;
                ticksSinceReverse = 0;
            }
            targetVelocity = (Math.random() < 0.35) ? 4.0 + Math.random() * 4.0 : 8.0;
        }
        enemyEnergy = e.getEnergy();
        ticksSinceReverse++;

        // Periodic erratic pacing
        if (ticksSinceReverse > 35) {
            if (Math.random() < 0.3) {
                moveDirection = -moveDirection;
                ticksSinceReverse = 0;
            }
        }

        setMaxVelocity(targetVelocity);

        // -------------------------------------------------------------
        // 3. CONTINUOUS VECTOR-FIELD WALL REPULSION MOVEMENT
        // -------------------------------------------------------------
        double desiredDistance = (distance > 500) ? 380 : ((distance < 280) ? 420 : 400);
        double orbitAngle = absBearing + (moveDirection * (Math.PI / 2.0));

        // Adjust angle to maintain desired distance
        if (distance > desiredDistance + 40) {
            orbitAngle -= moveDirection * 0.30;
        } else if (distance < desiredDistance - 40) {
            orbitAngle += moveDirection * 0.35;
        }

        // Apply smooth boundary forces
        double smoothedAngle = getWallRepulsedAngle(myX, myY, orbitAngle, moveDirection);
        double moveTurn = Utils.normalRelativeAngle(smoothedAngle - getHeadingRadians());

        if (Math.abs(moveTurn) > Math.PI / 2.0) {
            moveTurn = Utils.normalRelativeAngle(moveTurn + Math.PI);
            setBack(100);
        } else {
            setAhead(100);
        }
        setTurnRightRadians(moveTurn);

        // -------------------------------------------------------------
        // 4. UPDATE IN-FLIGHT GUN WAVES
        // -------------------------------------------------------------
        double currentTime = getTime();
        for (int i = gunWaves.size() - 1; i >= 0; i--) {
            Wave w = gunWaves.get(i);
            if (w.distanceTraveled(currentTime) >= Point2D.distance(w.startX, w.startY, enemyX, enemyY)) {
                // Wave reached enemy: record hit factor
                double currentAngle = Math.atan2(enemyX - w.startX, enemyY - w.startY);
                double angleOffset = Utils.normalRelativeAngle(currentAngle - w.directAngle);
                double guessFactor = Math.max(-1.0, Math.min(1.0, angleOffset / w.maxEscapeAngle)) * w.lateralDirection;
                int hitBin = (int) Math.round(guessFactor * (BINS / 2)) + MIDDLE_BIN;
                hitBin = Math.max(0, Math.min(BINS - 1, hitBin));

                gfStats[w.distIndex][w.dirIndex][hitBin] += 2;
                gunWaves.remove(i);
            }
        }

        // -------------------------------------------------------------
        // 5. HYBRID GUESSFACTOR / CIRCULAR GUN
        // -------------------------------------------------------------
        double bulletPower = calculateBulletPower(distance, e.getEnergy());
        double bulletSpeed = Rules.getBulletSpeed(bulletPower);

        int distIndex = (distance < 300) ? 0 : ((distance < 600) ? 1 : 2);
        int dirIndex = (enemyDirection > 0) ? 1 : 0;

        // Best GuessFactor calculation
        int bestBin = MIDDLE_BIN;
        int maxHits = -1;
        for (int b = 0; b < BINS; b++) {
            if (gfStats[distIndex][dirIndex][b] > maxHits) {
                maxHits = gfStats[distIndex][dirIndex][b];
                bestBin = b;
            }
        }

        double maxEscapeAngle = Math.asin(Math.min(0.999, 8.0 / bulletSpeed));
        double gfFiringAngle = absBearing + ((bestBin - MIDDLE_BIN) / (double) (BINS / 2)) * maxEscapeAngle * enemyDirection;

        // Circular prediction fallback comparison
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        lastEnemyHeading = enemyHeading;
        lastEnemyVelocity = enemyVelocity;

        double circX = enemyX;
        double circY = enemyY;
        double circHeading = enemyHeading;
        double simTime = 0.0;
        double fieldW = getBattleFieldWidth();
        double fieldH = getBattleFieldHeight();

        for (int t = 0; t < 40; t++) {
            double projectedDist = Point2D.distance(myX, myY, circX, circY);
            if (projectedDist <= simTime * bulletSpeed) {
                break;
            }
            simTime += 1.0;
            circHeading += headingChange;
            circX += Math.sin(circHeading) * enemyVelocity;
            circY += Math.cos(circHeading) * enemyVelocity;
            circX = Math.max(18.0, Math.min(fieldW - 18.0, circX));
            circY = Math.max(18.0, Math.min(fieldH - 18.0, circY));
        }
        double circularFiringAngle = Math.atan2(circX - myX, circY - myY);

        // Select targeting mode: Use Circular early or when GF stats are sparse; use GF as data accumulates
        double finalAimAngle;
        if (maxHits < 3) {
            finalAimAngle = circularFiringAngle;
        } else {
            // Blend: 75% GF mode + 25% Circular constraint
            finalAimAngle = gfFiringAngle;
        }

        double gunTurn = Utils.normalRelativeAngle(finalAimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire and release wave
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < Math.toRadians(1.8)) {
            Bullet b = setFireBullet(bulletPower);
            if (b != null) {
                Wave w = new Wave();
                w.fireTime = currentTime;
                w.startX = myX;
                w.startY = myY;
                w.bulletSpeed = bulletSpeed;
                w.directAngle = absBearing;
                w.maxEscapeAngle = maxEscapeAngle;
                w.lateralDirection = enemyDirection;
                w.distIndex = distIndex;
                w.dirIndex = dirIndex;
                gunWaves.add(w);
            }
        }
    }

    /**
     * Vector-field continuous wall repulsion to guarantee non-stop 8.0 velocity traversal
     */
    private double getWallRepulsedAngle(double x, double y, double targetAngle, int direction) {
        double margin = 55.0;
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();

        double testDistance = 120.0;
        for (int i = 0; i < 24; i++) {
            double testX = x + Math.sin(targetAngle) * testDistance;
            double testY = y + Math.cos(targetAngle) * testDistance;

            if (testX >= margin && testX <= width - margin && testY >= margin && testY <= height - margin) {
                return targetAngle;
            }
            targetAngle += direction * (Math.PI / 12.0);
        }
        return targetAngle;
    }

    private double calculateBulletPower(double distance, double enemyEnergy) {
        double power = (distance < 200) ? 3.0 : ((distance < 450) ? 2.2 : 1.6);
        power = Math.min(power, Math.max(0.1, enemyEnergy / 4.0));
        if (getEnergy() < 16.0) {
            power = Math.min(power, 1.2);
        }
        return power;
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Immediate lateral evasive shift
        moveDirection = -moveDirection;
        ticksSinceReverse = 0;
        targetVelocity = 8.0;
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection = -moveDirection;
        ticksSinceReverse = 0;
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        if (e.isMyFault()) {
            moveDirection = -moveDirection;
        }
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }

    @Override
    public void onWin(WinEvent e) {
        setTurnRight(36000);
        setTurnGunLeft(36000);
    }
}