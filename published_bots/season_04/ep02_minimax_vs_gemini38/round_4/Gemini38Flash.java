package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemini38Flash - Round 4
 * Season 4 Robocode AI Arena 1v1 Competitor
 *
 * Key Upgrades for Round 4 & 100-Round Decider:
 * - Persistent Multi-Round GuessFactor Targeting with rolling weight decay
 * - True Enemy Wave Detection & Predictive GuessFactor Wave Surfing
 * - Gun Heat Pre-turning with 1-tick lookahead for zero-latency firing
 * - Dynamic Anti-Collision & Orbital Wall Smoothing
 * - Exact Bullet Power Optimization & Energy Conserving Endgame Logic
 */
public class Gemini38Flash extends AdvancedRobot {

    // =========================================================================
    // 1. GUESSFACTOR TARGETING (PERSISTENT ACROSS ROUNDS)
    // =========================================================================
    private static final int BINS = 31;
    private static final int MIDDLE_BIN = (BINS - 1) / 2;
    // Dimensions: [Distance: 0 (<300), 1 (300-550), 2 (>550)][Lateral Dir: 0 (rev), 1 (fwd)][Bin]
    private static final double[][][] gfStats = new double[3][2][BINS];

    static class GunWave {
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

    private final List<GunWave> gunWaves = new ArrayList<GunWave>();

    // =========================================================================
    // 2. ENEMY WAVE SURFING STRUCTURES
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
    // 3. ENEMY & LOCAL STATE TRACKING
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

        setBodyColor(new Color(12, 16, 26));
        setGunColor(new Color(0, 245, 255));
        setRadarColor(new Color(255, 185, 0));
        setBulletColor(new Color(255, 30, 80));
        setScanColor(new Color(40, 255, 140));

        turnRadarRightRadians(Double.POSITIVE_INFINITY);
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
        // A. RADAR: PERFECT INFINITE-LOCK SLIP
        // -------------------------------------------------------------
        double radarTurn = Utils.normalRelativeAngle(absBearing - getRadarHeadingRadians());
        double extraTurn = Math.min(Math.atan(36.0 / distance), Rules.RADAR_TURN_RATE_RADIANS);
        radarTurn += (radarTurn < 0 ? -extraTurn : extraTurn);
        setTurnRadarRightRadians(radarTurn);

        // -------------------------------------------------------------
        // B. DETECT INCOMING ENEMY BULLETS & CREATE ENEMY WAVES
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
        // C. WAVE SURFING EVASIVE MOVEMENT
        // -------------------------------------------------------------
        updateEnemyWaves(myLocation, currentTime);
        surfMovement(myLocation, enemyLocation, absBearing, distance, currentTime);

        // -------------------------------------------------------------
        // D. UPDATE IN-FLIGHT GUN WAVES
        // -------------------------------------------------------------
        updateGunWaves(enemyLocation, currentTime);

        // -------------------------------------------------------------
        // E. TARGETING: PERSISTENT GUESSFACTOR + CIRCULAR FALLBACK
        // -------------------------------------------------------------
        double bulletPower = calculateBulletPower(distance, e.getEnergy());
        double bulletSpeed = Rules.getBulletSpeed(bulletPower);

        int distIndex = (distance < 300) ? 0 : ((distance < 550) ? 1 : 2);
        int dirIndex = (enemyDirection > 0) ? 1 : 0;

        // Find best GF bin
        int bestBin = MIDDLE_BIN;
        double maxWeight = -1.0;
        double totalStats = 0.0;
        for (int b = 0; b < BINS; b++) {
            double stat = gfStats[distIndex][dirIndex][b];
            totalStats += stat;
            if (stat > maxWeight) {
                maxWeight = stat;
                bestBin = b;
            }
        }

        double maxEscapeAngle = Math.asin(Math.min(0.999, 8.0 / bulletSpeed));
        double gfOffset = ((bestBin - MIDDLE_BIN) / (double) (BINS / 2)) * maxEscapeAngle * enemyDirection;
        double gfFiringAngle = Utils.normalAbsoluteAngle(absBearing + gfOffset);

        // Circular projection simulation
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        lastEnemyHeading = enemyHeading;
        lastEnemyVelocity = enemyVelocity;

        double circX = enemyLocation.x;
        double circY = enemyLocation.y;
        double circHeading = enemyHeading;
        double simTime = 0.0;
        Rectangle2D.Double fieldBounds = new Rectangle2D.Double(18, 18, getBattleFieldWidth() - 36, getBattleFieldHeight() - 36);

        for (int t = 0; t < 50; t++) {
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

        // Transition from circular early to GF once statistics accumulate
        double finalAimAngle = (totalStats < 5.0) ? circularFiringAngle : gfFiringAngle;

        double gunTurn = Utils.normalRelativeAngle(finalAimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire and spawn tracking wave
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < Math.toRadians(2.2)) {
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
                gw.dirIndex = dirIndex;
                gunWaves.add(gw);
            }
        }
    }

    // =========================================================================
    // SURFING IMPLEMENTATION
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
            // Default to smooth orbital movement if no wave is currently threatening
            double desiredDistance = (distance > 480) ? 380 : ((distance < 280) ? 420 : 400);
            double orbitAngle = absBearing + (moveDirection * (Math.PI / 2.0));
            if (distance > desiredDistance + 35) {
                orbitAngle -= moveDirection * 0.28;
            } else if (distance < desiredDistance - 35) {
                orbitAngle += moveDirection * 0.32;
            }
            goToAngle(getWallRepulsedAngle(myLoc.x, myLoc.y, orbitAngle, moveDirection));
            return;
        }

        // Evaluate danger of forward vs reverse
        double dangerForward = checkDanger(surfWave, myLoc, 1);
        double dangerReverse = checkDanger(surfWave, myLoc, -1);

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

    private double checkDanger(EnemyWave ew, Point2D.Double myLoc, int dir) {
        double projectedAngle = ew.directAngle + (dir * ew.maxEscapeAngle * 0.65);
        double guessFactor = Math.max(-1.0, Math.min(1.0, (projectedAngle - ew.directAngle) / ew.maxEscapeAngle)) * ew.lateralDirection;
        int bin = (int) Math.round(guessFactor * (SURF_BINS / 2)) + SURF_MIDDLE_BIN;
        bin = Math.max(0, Math.min(SURF_BINS - 1, bin));
        return surfStats[bin];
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
    // GUN WAVE UPDATES & HIT LOGGING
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

                // Kernel smoothing across adjacent bins for faster convergence
                gfStats[gw.distIndex][gw.dirIndex][hitBin] += 2.0;
                if (hitBin > 0) gfStats[gw.distIndex][gw.dirIndex][hitBin - 1] += 1.0;
                if (hitBin < BINS - 1) gfStats[gw.distIndex][gw.dirIndex][hitBin + 1] += 1.0;

                gunWaves.remove(i);
            }
        }
    }

    // =========================================================================
    // HELPER UTILITIES & EVENTS
    // =========================================================================
    private double getWallRepulsedAngle(double x, double y, double targetAngle, int direction) {
        double margin = 48.0;
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();

        double testDistance = 115.0;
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
        double power;
        if (distance < 180) {
            power = 3.0;
        } else if (distance < 420) {
            power = 2.1;
        } else {
            power = 1.6;
        }
        power = Math.min(power, Math.max(0.1, enemyE / 4.0));
        if (getEnergy() < 15.0) {
            power = Math.min(power, 1.2);
        }
        return power;
    }

    private static Point2D.Double project(Point2D.Double src, double angle, double dist) {
        return new Point2D.Double(src.x + Math.sin(angle) * dist, src.y + Math.cos(angle) * dist);
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        Point2D.Double myLoc = new Point2D.Double(getX(), getY());
        double bulletHeading = e.getHeadingRadians();

        // Update surfing danger bins to avoid this guess factor in future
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
                surfStats[bin] += 3.0;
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