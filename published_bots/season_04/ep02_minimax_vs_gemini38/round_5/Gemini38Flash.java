package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemini38Flash - Round 5 (Championship & 100-Round Decider)
 * Season 4 Robocode AI Arena 1v1 Competitor
 *
 * Final Upgrades:
 * - Rolling Segmented GuessFactor Gun (5 Distances x 3 Accel States x 2 Directions)
 * - Exponential Decay Factor to prevent bin saturation over 100 rounds
 * - True Physical Trajectory Wave Surfing (Simulates actual acceleration/braking/turning)
 * - Exact Intercept Point Danger Evaluation with Gaussian Kernel Smoothing
 * - Strict Wall-Smoothing avoiding corner traps and reverse-oscillations
 * - Optimized Power Allocation & Lethal-Shot Calculation
 */
public class Gemini38Flash extends AdvancedRobot {

    // =========================================================================
    // 1. ADVANCED TARGETING & MULTI-ROUND MEMORY
    // =========================================================================
    private static final int BINS = 31;
    private static final int MIDDLE_BIN = (BINS - 1) / 2;
    private static final double DECAY_FACTOR = 0.985;

    // Dimensions: [Distance: 5][Accel/Speed: 3][Lateral Dir: 2][Bin: 31]
    private static final double[][][][] gfStats = new double[5][3][2][BINS];

    static class GunWave {
        double fireTime;
        double startX, startY;
        double bulletSpeed;
        double directAngle;
        double maxEscapeAngle;
        int lateralDirection;
        int distIndex;
        int accelIndex;
        int dirIndex;

        public double distanceTraveled(double currentTime) {
            return (currentTime - fireTime) * bulletSpeed;
        }
    }

    private final List<GunWave> gunWaves = new ArrayList<GunWave>();

    // =========================================================================
    // 2. ENEMY WAVE SURFING STRUCTURES & DANGER TRACKING
    // =========================================================================
    private static final int SURF_BINS = 31;
    private static final int SURF_MIDDLE_BIN = (SURF_BINS - 1) / 2;
    private static final double[] surfStats = new double[SURF_BINS];

    static class EnemyWave {
        double fireTime;
        Point2D.Double fireLocation;
        double bulletSpeed;
        double directAngle;
        double maxEscapeAngle;
        int lateralDirection;

        public double distanceTraveled(double currentTime) {
            return (currentTime - fireTime) * bulletSpeed;
        }
    }

    private final List<EnemyWave> enemyWaves = new ArrayList<EnemyWave>();

    // =========================================================================
    // 3. INTERNAL STATE & CACHING
    // =========================================================================
    private static double enemyEnergy = 100.0;
    private static int moveDirection = 1;

    private double lastEnemyHeading = 0.0;
    private double lastEnemyVelocity = 0.0;
    private Point2D.Double lastEnemyLocation = new Point2D.Double();

    @Override
    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        // High-contrast cybernetic neon palette
        setBodyColor(new Color(10, 14, 23));
        setGunColor(new Color(0, 245, 255));
        setRadarColor(new Color(255, 190, 0));
        setBulletColor(new Color(255, 40, 90));
        setScanColor(new Color(50, 255, 150));

        // Age data gently on round start to maintain adaptability in 100-round sets
        decayStats();

        turnRadarRightRadians(Double.POSITIVE_INFINITY);
    }

    private void decayStats() {
        for (int d = 0; d < 5; d++) {
            for (int a = 0; a < 3; a++) {
                for (int dir = 0; dir < 2; dir++) {
                    for (int b = 0; b < BINS; b++) {
                        gfStats[d][a][dir][b] *= DECAY_FACTOR;
                    }
                }
            }
        }
        for (int b = 0; b < SURF_BINS; b++) {
            surfStats[b] *= DECAY_FACTOR;
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        double myX = getX();
        double myY = getY();
        Point2D.Double myLocation = new Point2D.Double(myX, myY);

        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();

        double enemyHeading = e.getHeadingRadians();
        double enemyVelocity = e.getVelocity();
        Point2D.Double enemyLocation = project(myLocation, absBearing, distance);

        double enemyLateralVelocity = enemyVelocity * Math.sin(enemyHeading - absBearing);
        int enemyDirection = (enemyLateralVelocity >= 0) ? 1 : -1;

        double currentTime = getTime();

        // -------------------------------------------------------------
        // A. RADAR: PERFECT INFINITE-LOCK WITH EXTRA OVERSHOOT
        // -------------------------------------------------------------
        double radarTurn = Utils.normalRelativeAngle(absBearing - getRadarHeadingRadians());
        double extraTurn = Math.min(Math.atan(36.0 / distance), Rules.RADAR_TURN_RATE_RADIANS);
        radarTurn += (radarTurn < 0 ? -extraTurn : extraTurn);
        setTurnRadarRightRadians(radarTurn);

        // -------------------------------------------------------------
        // B. ENEMY BULLET DETECTION & WAVE SPAWNING
        // -------------------------------------------------------------
        double energyDelta = enemyEnergy - e.getEnergy();
        if (energyDelta >= 0.09 && energyDelta <= 3.01) {
            EnemyWave ew = new EnemyWave();
            ew.fireTime = currentTime - 1;
            ew.bulletSpeed = Rules.getBulletSpeed(energyDelta);
            ew.fireLocation = (Point2D.Double) lastEnemyLocation.clone();
            ew.directAngle = Math.atan2(myLocation.x - ew.fireLocation.x, myLocation.y - ew.fireLocation.y);
            ew.maxEscapeAngle = Math.asin(Math.min(0.999, 8.0 / ew.bulletSpeed));

            double myLatVel = getVelocity() * Math.sin(getHeadingRadians() - ew.directAngle);
            ew.lateralDirection = (myLatVel >= 0) ? 1 : -1;

            enemyWaves.add(ew);
        }
        enemyEnergy = e.getEnergy();
        lastEnemyLocation = (Point2D.Double) enemyLocation.clone();

        // -------------------------------------------------------------
        // C. PREDICTIVE WAVE SURFING MOVEMENT
        // -------------------------------------------------------------
        updateEnemyWaves(myLocation, currentTime);
        surfMovement(myLocation, enemyLocation, absBearing, distance, currentTime);

        // -------------------------------------------------------------
        // D. UPDATE GUN WAVES (HIT LOGGING)
        // -------------------------------------------------------------
        updateGunWaves(enemyLocation, currentTime);

        // -------------------------------------------------------------
        // E. ADAPTIVE TARGETING (SEGMENTED GF + DYNAMIC CIRCULAR PREDICTION)
        // -------------------------------------------------------------
        double bulletPower = calculateBulletPower(distance, e.getEnergy());
        double bulletSpeed = Rules.getBulletSpeed(bulletPower);

        int distIndex = getDistanceIndex(distance);
        int accelIndex = getAccelIndex(enemyVelocity, lastEnemyVelocity);
        int dirIndex = (enemyDirection > 0) ? 1 : 0;

        // Query Segmented GuessFactor Distribution
        int bestBin = MIDDLE_BIN;
        double maxWeight = -1.0;
        double totalStats = 0.0;
        for (int b = 0; b < BINS; b++) {
            double stat = gfStats[distIndex][accelIndex][dirIndex][b];
            totalStats += stat;
            if (stat > maxWeight) {
                maxWeight = stat;
                bestBin = b;
            }
        }

        double maxEscapeAngle = Math.asin(Math.min(0.999, 8.0 / bulletSpeed));
        double gfOffset = ((bestBin - MIDDLE_BIN) / (double) (BINS / 2)) * maxEscapeAngle * enemyDirection;
        double gfFiringAngle = Utils.normalAbsoluteAngle(absBearing + gfOffset);

        // Fallback/Early Round: Circular Simulation
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        lastEnemyHeading = enemyHeading;
        lastEnemyVelocity = enemyVelocity;

        double circX = enemyLocation.x;
        double circY = enemyLocation.y;
        double circHeading = enemyHeading;
        double simTime = 0.0;
        Rectangle2D.Double fieldBounds = new Rectangle2D.Double(18, 18, getBattleFieldWidth() - 36, getBattleFieldHeight() - 36);

        for (int t = 0; t < 55; t++) {
            double projectedDist = Point2D.distance(myX, myY, circX, circY);
            if (projectedDist <= simTime * bulletSpeed) {
                break;
            }
            simTime += 1.0;
            circHeading += headingChange;
            circX += Math.sin(circHeading) * enemyVelocity;
            circY += Math.cos(circHeading) * enemyVelocity;
            if (!fieldBounds.contains(circX, circY)) {
                circX = Math.max(18.0, Math.min(getBattleFieldWidth() - 18.0, circX));
                circY = Math.max(18.0, Math.min(getBattleFieldHeight() - 18.0, circY));
                break;
            }
        }
        double circularFiringAngle = Math.atan2(circX - myX, circY - myY);

        // Smooth handoff from Circular to GuessFactor as observations accumulate
        double finalAimAngle = (totalStats < 4.0) ? circularFiringAngle : gfFiringAngle;

        double gunTurn = Utils.normalRelativeAngle(finalAimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire with gun-heat compensation and spawn tracking wave
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < Math.toRadians(2.5)) {
            Bullet b = setFireBullet(bulletPower);
            if (b != null) {
                GunWave gw = new GunWave();
                gw.fireTime = currentTime;
                gw.startX = myX;
                gw.startY = myY;
                gw.bulletSpeed = bulletSpeed;
                gw.directAngle = absBearing;
                gw.maxEscapeAngle = maxEscapeAngle;
                gw.lateralDirection = enemyDirection;
                gw.distIndex = distIndex;
                gw.accelIndex = accelIndex;
                gw.dirIndex = dirIndex;
                gunWaves.add(gw);
            }
        }
    }

    // =========================================================================
    // PRECISE TRAJECTORY SURFING IMPLEMENTATION
    // =========================================================================
    private void updateEnemyWaves(Point2D.Double myLocation, double currentTime) {
        for (int i = enemyWaves.size() - 1; i >= 0; i--) {
            EnemyWave ew = enemyWaves.get(i);
            if (ew.distanceTraveled(currentTime) > ew.fireLocation.distance(myLocation) + 50) {
                enemyWaves.remove(i);
            }
        }
    }

    private void surfMovement(Point2D.Double myLoc, Point2D.Double enemyLoc, double absBearing, double distance, double currentTime) {
        EnemyWave surfWave = getClosestSurfingWave(myLoc, currentTime);

        if (surfWave == null) {
            double desiredDistance = (distance > 460) ? 380 : ((distance < 280) ? 440 : 410);
            double orbitAngle = absBearing + (moveDirection * (Math.PI / 2.0));
            if (distance > desiredDistance + 30) {
                orbitAngle -= moveDirection * 0.28;
            } else if (distance < desiredDistance - 30) {
                orbitAngle += moveDirection * 0.32;
            }
            goToAngle(getWallRepulsedAngle(myLoc.x, myLoc.y, orbitAngle, moveDirection));
            return;
        }

        // Simulate physical outcome of forward vs reverse path
        Point2D.Double forwardIntercept = predictInterceptPoint(surfWave, 1);
        Point2D.Double reverseIntercept = predictInterceptPoint(surfWave, -1);

        double dangerForward = calculatePositionDanger(surfWave, forwardIntercept);
        double dangerReverse = calculatePositionDanger(surfWave, reverseIntercept);

        if (dangerForward < dangerReverse) {
            moveDirection = 1;
        } else if (dangerReverse < dangerForward) {
            moveDirection = -1;
        }

        double orbitAngle = absBearing + (moveDirection * (Math.PI / 2.0));
        goToAngle(getWallRepulsedAngle(myLoc.x, myLoc.y, orbitAngle, moveDirection));
    }

    private EnemyWave getClosestSurfingWave(Point2D.Double myLoc, double currentTime) {
        double closestDist = Double.POSITIVE_INFINITY;
        EnemyWave closest = null;
        for (EnemyWave ew : enemyWaves) {
            double distToWave = ew.fireLocation.distance(myLoc) - ew.distanceTraveled(currentTime);
            if (distToWave > 0 && distToWave < closestDist) {
                closestDist = distToWave;
                closest = ew;
            }
        }
        return closest;
    }

    private Point2D.Double predictInterceptPoint(EnemyWave ew, int direction) {
        double simX = getX();
        double simY = getY();
        double simVelocity = getVelocity();
        double simHeading = getHeadingRadians();
        double simTime = getTime();

        Rectangle2D.Double fieldBounds = new Rectangle2D.Double(20, 20, getBattleFieldWidth() - 40, getBattleFieldHeight() - 40);

        for (int t = 0; t < 65; t++) {
            double dist = Point2D.distance(ew.fireLocation.x, ew.fireLocation.y, simX, simY);
            if (ew.distanceTraveled(simTime) >= dist) {
                break;
            }

            double absBearing = Math.atan2(simX - ew.fireLocation.x, simY - ew.fireLocation.y);
            double targetAngle = absBearing + (direction * (Math.PI / 2.0));
            targetAngle = getWallRepulsedAngle(simX, simY, targetAngle, direction);

            double turnAngle = Utils.normalRelativeAngle(targetAngle - simHeading);
            double maxTurn = Math.toRadians(10.0 - 0.75 * Math.abs(simVelocity));

            if (Math.abs(turnAngle) > Math.PI / 2.0) {
                turnAngle = Utils.normalRelativeAngle(turnAngle + Math.PI);
                turnAngle = Math.max(-maxTurn, Math.min(maxTurn, turnAngle));
                simHeading = Utils.normalAbsoluteAngle(simHeading + turnAngle);
                simVelocity = (simVelocity > 0) ? Math.max(-8.0, simVelocity - 2.0) : Math.max(-8.0, simVelocity - 1.0);
            } else {
                turnAngle = Math.max(-maxTurn, Math.min(maxTurn, turnAngle));
                simHeading = Utils.normalAbsoluteAngle(simHeading + turnAngle);
                simVelocity = (simVelocity < 0) ? Math.min(8.0, simVelocity + 2.0) : Math.min(8.0, simVelocity + 1.0);
            }

            simX += Math.sin(simHeading) * simVelocity;
            simY += Math.cos(simHeading) * simVelocity;

            if (!fieldBounds.contains(simX, simY)) {
                simX = Math.max(20.0, Math.min(getBattleFieldWidth() - 20.0, simX));
                simY = Math.max(20.0, Math.min(getBattleFieldHeight() - 20.0, simY));
            }

            simTime += 1.0;
        }

        return new Point2D.Double(simX, simY);
    }

    private double calculatePositionDanger(EnemyWave ew, Point2D.Double pos) {
        double hitAngle = Math.atan2(pos.x - ew.fireLocation.x, pos.y - ew.fireLocation.y);
        double angleOffset = Utils.normalRelativeAngle(hitAngle - ew.directAngle);
        double guessFactor = Math.max(-1.0, Math.min(1.0, angleOffset / ew.maxEscapeAngle)) * ew.lateralDirection;
        int centerBin = (int) Math.round(guessFactor * (SURF_BINS / 2)) + SURF_MIDDLE_BIN;
        centerBin = Math.max(0, Math.min(SURF_BINS - 1, centerBin));

        double danger = 0.0;
        for (int b = 0; b < SURF_BINS; b++) {
            double dist = Math.abs(b - centerBin);
            danger += surfStats[b] / (1.0 + (dist * dist));
        }
        return danger;
    }

    private void goToAngle(double targetAngle) {
        double turnAngle = Utils.normalRelativeAngle(targetAngle - getHeadingRadians());
        if (Math.abs(turnAngle) > Math.PI / 2.0) {
            turnAngle = Utils.normalRelativeAngle(turnAngle + Math.PI);
            setBack(100);
        } else {
            setAhead(100);
        }
        setTurnRightRadians(turnAngle);
        setMaxVelocity(8.0);
    }

    // =========================================================================
    // GUN WAVE UPDATES & HIT LOGGING (KERNEL SMOOTHING)
    // =========================================================================
    private void updateGunWaves(Point2D.Double enemyLoc, double currentTime) {
        for (int i = gunWaves.size() - 1; i >= 0; i--) {
            GunWave gw = gunWaves.get(i);
            if (gw.distanceTraveled(currentTime) >= Point2D.distance(gw.startX, gw.startY, enemyLoc.x, enemyLoc.y)) {
                double currentAngle = Math.atan2(enemyLoc.x - gw.startX, enemyLoc.y - gw.startY);
                double angleOffset = Utils.normalRelativeAngle(currentAngle - gw.directAngle);
                double guessFactor = Math.max(-1.0, Math.min(1.0, angleOffset / gw.maxEscapeAngle)) * gw.lateralDirection;
                int hitBin = (int) Math.round(guessFactor * (BINS / 2)) + MIDDLE_BIN;
                hitBin = Math.max(0, Math.min(BINS - 1, hitBin));

                // 3-Bin Gaussian Kernel smoothing
                gfStats[gw.distIndex][gw.accelIndex][gw.dirIndex][hitBin] += 2.0;
                if (hitBin > 0) {
                    gfStats[gw.distIndex][gw.accelIndex][gw.dirIndex][hitBin - 1] += 1.0;
                }
                if (hitBin < BINS - 1) {
                    gfStats[gw.distIndex][gw.accelIndex][gw.dirIndex][hitBin + 1] += 1.0;
                }

                gunWaves.remove(i);
            }
        }
    }

    // =========================================================================
    // SEGMENTATION INDEX HELPERS
    // =========================================================================
    private static int getDistanceIndex(double distance) {
        if (distance < 200) return 0;
        if (distance < 350) return 1;
        if (distance < 500) return 2;
        if (distance < 650) return 3;
        return 4;
    }

    private static int getAccelIndex(double currentVel, double lastVel) {
        double delta = Math.abs(currentVel) - Math.abs(lastVel);
        if (delta > 0.5) return 0;  // Accelerating
        if (delta < -0.5) return 1; // Decelerating
        return 2;                   // Constant speed
    }

    // =========================================================================
    // WALL REPULSION & ENERGY HELPERS
    // =========================================================================
    private double getWallRepulsedAngle(double x, double y, double targetAngle, int direction) {
        double margin = 48.0;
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

    private double calculateBulletPower(double distance, double enemyE) {
        // Lethal shot calculation: don't overspend if enemy is critical
        double lethalPower = (enemyE + 0.1) / 4.0;
        if (enemyE < 12.0) {
            return Math.min(3.0, Math.max(0.1, lethalPower));
        }

        double power;
        if (distance < 180) {
            power = 3.0;
        } else if (distance < 380) {
            power = 2.2;
        } else if (distance < 580) {
            power = 1.8;
        } else {
            power = 1.2;
        }

        // Maintain energy safety margin
        if (getEnergy() < 16.0) {
            power = Math.min(power, 1.0);
        }
        return Math.min(power, Math.max(0.1, getEnergy() - 0.1));
    }

    private static Point2D.Double project(Point2D.Double src, double angle, double dist) {
        return new Point2D.Double(src.x + Math.sin(angle) * dist, src.y + Math.cos(angle) * dist);
    }

    // =========================================================================
    // EVENT HANDLERS
    // =========================================================================
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        Point2D.Double myLoc = new Point2D.Double(getX(), getY());

        if (!enemyWaves.isEmpty()) {
            EnemyWave bestWave = null;
            double closest = Double.POSITIVE_INFINITY;
            for (EnemyWave ew : enemyWaves) {
                double d = Math.abs(ew.distanceTraveled(getTime()) - ew.fireLocation.distance(myLoc));
                if (d < closest) {
                    closest = d;
                    bestWave = ew;
                }
            }
            if (bestWave != null) {
                double hitAngle = Math.atan2(myLoc.x - bestWave.fireLocation.x, myLoc.y - bestWave.fireLocation.y);
                double angleOffset = Utils.normalRelativeAngle(hitAngle - bestWave.directAngle);
                double gf = Math.max(-1.0, Math.min(1.0, angleOffset / bestWave.maxEscapeAngle)) * bestWave.lateralDirection;
                int bin = (int) Math.round(gf * (SURF_BINS / 2)) + SURF_MIDDLE_BIN;
                bin = Math.max(0, Math.min(SURF_BINS - 1, bin));

                // Mark dangerous bin with smoothing
                surfStats[bin] += 4.0;
                if (bin > 0) surfStats[bin - 1] += 1.5;
                if (bin < SURF_BINS - 1) surfStats[bin + 1] += 1.5;
            }
        }

        moveDirection = -moveDirection;
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection = -moveDirection;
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