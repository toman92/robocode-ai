package aibots;

import robocode.*;
import robocode.util.Utils;

import java.awt.*;
import java.awt.geom.Point2D;
import java.util.ArrayList;

/**
 * Ling31Flash - Round 3 bot
 *
 * Improvements over Round 2:
 *  - Better wave danger evaluation (weighted by bullet power and proximity)
 *  - Precise wave surfing with multiple escape angle evaluation
 *  - Improved wall smoothing with proper iterative rotation
 *  - Smarter orbit direction changes with hysteresis
 *  - Enhanced targeting with better iterative prediction
 *  - Better movement integration between surfing and orbiting
 *  - Improved energy management for the 100-round decider
 */
public class Ling31Flash extends AdvancedRobot {

    // ---------------- Tuning constants ----------------
    private static final double WALL_MARGIN   = 60;
    private static final double WALL_STICK    = 160;
    private static final double ORBIT_RADIUS  = 340;
    private static final double SURF_DISTANCE = 140;
    private static final double BULLET_POWER  = 2.2;

    // ---------------- Enemy tracking ----------------
    private double enemyX, enemyY;
    private double enemyBearing;
    private double enemyDistance;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy;
    private long   lastScanTime = -1;
    private double enemyHeadingChange = 0;
    private long   enemyScanCount = 0;
    private double lastEnemyEnergy = 100;

    // ---------------- Movement state ----------------
    private double orbitDirection = 1.0;
    private double moveDirection    = 1.0;
    private boolean reversing       = false;
    private long   lastOrbitDecision = 0;
    private long   lastDirectionChange = 0;

    // ---------------- Bullet-wave surfing ----------------
    private final ArrayList<EnemyWave> waves = new ArrayList<EnemyWave>();

    // ---------------- Static helpers ----------------
    private static double normalRelativeAngle(double a) {
        return Utils.normalRelativeAngle(a);
    }

    private static double absoluteBearing(double x1, double y1, double x2, double y2) {
        return Math.atan2(x2 - x1, y2 - y1);
    }

    private static double limit(double value, double min, double max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    private static double limit(double value, double max) {
        if (value > max) return max;
        if (value < -max) return -max;
        return value;
    }

    /** Project a point from (x,y) at angle `angle` for distance `dist`. */
    private static Point2D.Double project(double x, double y, double angle, double dist) {
        return new Point2D.Double(x + Math.sin(angle) * dist,
                                  y + Math.cos(angle) * dist);
    }

    /**
     * Improved wall-smoothing: rotate direction until the stick projection is safe.
     */
    private Point2D.Double smoothWall(double x, double y, double goalX, double goalY,
                                      double orientation, double dir) {
        double angle = absoluteBearing(x, y, goalX, goalY);
        double bestAngle = angle;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < 60; i++) {
            Point2D.Double p = project(x, y, angle, WALL_STICK);
            if (p.x > WALL_MARGIN && p.x < getBattleFieldWidth()  - WALL_MARGIN &&
                p.y > WALL_MARGIN && p.y < getBattleFieldHeight() - WALL_MARGIN) {
                double score = Math.cos(normalRelativeAngle(angle - absoluteBearing(x, y, goalX, goalY)));
                if (score > bestScore) {
                    bestScore = score;
                    bestAngle = angle;
                }
                if (score > 0.95) break;
            }
            angle += dir * 0.04;
        }

        return project(x, y, bestAngle, WALL_STICK);
    }

    /** Check if a point is within safe bounds */
    private boolean isSafePoint(double x, double y) {
        return x > WALL_MARGIN && x < getBattleFieldWidth()  - WALL_MARGIN &&
               y > WALL_MARGIN && y < getBattleFieldHeight() - WALL_MARGIN;
    }

    // ---------------- Main behaviour ----------------

    @Override
    public void run() {
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        while (true) {
            doMovement();
            doRadar();
            doGun();
            execute();
        }
    }

    // ---------------- Radar ----------------

    private void doRadar() {
        if (lastScanTime < 0 || getTime() - lastScanTime > 8) {
            setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            return;
        }

        double radarBearing = getRadarHeadingRadians();
        double absBearing   = getHeadingRadians() + enemyBearing;
        double offset       = normalRelativeAngle(absBearing - radarBearing);

        double scanMargin = 0.15;
        setTurnRadarRightRadians(2.0 * offset + Math.signum(offset) * scanMargin);
    }

    // ---------------- Gun / targeting ----------------

    private void doGun() {
        if (lastScanTime < 0) return;

        double absBearing = getHeadingRadians() + enemyBearing;

        // --- Improved linear predictive aiming with iterative refinement ---
        double bulletSpeed = 20.0 - 3.0 * BULLET_POWER;
        double predictedX = enemyX;
        double predictedY = enemyY;
        double currentEnemyHeading = this.enemyHeading;
        double currentEnemyVelocity = this.enemyVelocity;

        double headingDelta = enemyHeadingChange;

        for (int i = 0; i < 30; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            if (dist < 1e-3) break;
            double time = dist / bulletSpeed;

            // Predict with continued heading change
            double predictedHeading = currentEnemyHeading + headingDelta * Math.min(time, 10) * 0.4;
            predictedX = enemyX + Math.sin(predictedHeading) * currentEnemyVelocity * time;
            predictedY = enemyY + Math.cos(predictedHeading) * currentEnemyVelocity * time;

            // Clamp inside battlefield
            predictedX = limit(predictedX, 20, getBattleFieldWidth()  - 20);
            predictedY = limit(predictedY, 20, getBattleFieldHeight() - 20);
        }

        double aimBearing = absoluteBearing(getX(), getY(), predictedX, predictedY);
        double turn = normalRelativeAngle(aimBearing - getGunHeadingRadians());
        setTurnGunRightRadians(turn);

        // --- Smart firepower management ---
        double dist = enemyDistance;
        double power;
        if (dist < 150) {
            power = 3.0;
        } else if (dist < 300) {
            power = 2.5;
        } else if (dist < 500) {
            power = 2.0;
        } else {
            power = 1.5;
        }

        // Energy conservation for long matches (important for 100-round decider)
        double myEnergy = getEnergy();
        if (myEnergy < 15) {
            power = Math.min(power, 1.2);
        } else if (myEnergy < 30) {
            power = Math.min(power, 1.5);
        } else if (myEnergy < 50) {
            power = Math.min(power, 2.0);
        }

        // Never fire more than we can afford
        power = Math.min(power, Math.max(0.1, myEnergy - 1.0));

        // Fire only when the gun is roughly aligned
        if (Math.abs(turn) < 0.05 && getGunHeat() == 0) {
            setFire(power);
        }
    }

    // ---------------- Movement ----------------

    private void doMovement() {
        if (lastScanTime < 0) {
            // No target yet: explore the field gently
            setAhead(100 * moveDirection);
            setTurnRightRadians(0.5);
            return;
        }

        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + enemyBearing;

        // ---- 1. Surf incoming bullet waves with precise evaluation ----
        double bestDanger = Double.POSITIVE_INFINITY;
        double bestAngle = 0;
        boolean waveThreat = false;

        for (EnemyWave w : waves) {
            double dx = myX - w.fireX;
            double dy = myY - w.fireY;
            double distToWaveSource = Math.sqrt(dx * dx + dy * dy);
            double waveRadius = w.bulletSpeed * (getTime() - w.fireTime);
            double delta = Math.abs(distToWaveSource - waveRadius);

            // Only consider waves that are close to hitting us
            if (delta < 200) {
                waveThreat = true;

                // Danger score: weighted by bullet power and proximity to wave front
                double proximityFactor = 1.0 - (delta / 200.0);
                double danger = proximityFactor * w.bulletPower * 10.0;

                // Evaluate multiple escape angles
                double toSource = absoluteBearing(myX, myY, w.fireX, w.fireY);

                // Try several angles: perpendicular both ways, and slight forward/backward
                double[] candidateAngles = new double[6];
                candidateAngles[0] = toSource + Math.PI / 2.0;
                candidateAngles[1] = toSource - Math.PI / 2.0;
                candidateAngles[2] = toSource + Math.PI / 3.0;
                candidateAngles[3] = toSource - Math.PI / 3.0;
                candidateAngles[4] = toSource + Math.PI * 2.0 / 3.0;
                candidateAngles[5] = toSource - Math.PI * 2.0 / 3.0;

                double bestLocalAngle = candidateAngles[0];
                double bestLocalScore = Double.NEGATIVE_INFINITY;

                for (double candidateAngle : candidateAngles) {
                    Point2D.Double dest = project(myX, myY, candidateAngle, SURF_DISTANCE);

                    // Score: prefer safe points away from walls
                    double score = 0;
                    if (isSafePoint(dest.x, dest.y)) {
                        score += 100;
                        // Prefer points further from the wave source (more escape room)
                        double newDistToSource = Math.sqrt(
                            (dest.x - w.fireX) * (dest.x - w.fireX) +
                            (dest.y - w.fireY) * (dest.y - w.fireY));
                        score += Math.min(newDistToSource / 100.0, 50);
                        // Prefer movement aligned with current heading (smoother)
                        double angleDiff = Math.abs(normalRelativeAngle(candidateAngle - getHeadingRadians()));
                        score += (Math.PI - angleDiff) * 5;
                    } else {
                        // Penalize wall collisions heavily
                        score -= 200;
                        // Try to smooth
                        Point2D.Double smoothed = smoothWall(myX, myY, dest.x, dest.y,
                                                              getHeadingRadians(), moveDirection);
                        double smoothDist = Math.sqrt(
                            (smoothed.x - w.fireX) * (smoothed.x - w.fireX) +
                            (smoothed.y - w.fireY) * (smoothed.y - w.fireY));
                        score += Math.min(smoothDist / 100.0, 30);
                    }

                    if (score > bestLocalScore) {
                        bestLocalScore = score;
                        bestLocalAngle = candidateAngle;
                    }
                }

                if (danger < bestDanger) {
                    bestDanger = danger;
                    bestAngle = bestLocalAngle;
                }
            }
        }

        if (waveThreat) {
            // Move to the safest angle
            goTo(bestAngle, SURF_DISTANCE);
            return;
        }

        // ---- 2. Normal orbital movement ----
        double orbitAngle = absBearing + Math.PI / 2.0 * orbitDirection;

        // Adjust orbit radius: approach when far, back off when too close
        double forward = 100;
        if (enemyDistance > ORBIT_RADIUS + 80) {
            orbitAngle = absBearing + 0.5 * orbitDirection;
            forward = 130;
        } else if (enemyDistance < ORBIT_RADIUS - 100) {
            orbitAngle = absBearing + 1.2 * orbitDirection;
            forward = 130;
        }

        // Change orbit direction based on distance with hysteresis
        if (getTime() - lastOrbitDecision > 40) {
            boolean shouldChange = false;
            if (enemyDistance < 180 && Math.random() < 0.35) {
                shouldChange = true;
            } else if (enemyDistance > 520 && Math.random() < 0.25) {
                shouldChange = true;
            }
            // Also change if we've been going same direction too long (unpredictability)
            if (getTime() - lastDirectionChange > 80 && Math.random() < 0.15) {
                shouldChange = true;
            }

            if (shouldChange) {
                orbitDirection = -orbitDirection;
                lastOrbitDecision = getTime();
                lastDirectionChange = getTime();
            }
        }

        // ---- 3. Wall avoidance / smoothing ----
        Point2D.Double goal = project(myX, myY, orbitAngle, forward);
        if (!isSafePoint(goal.x, goal.y)) {
            goal = smoothWall(myX, myY, goal.x, goal.y, getHeadingRadians(), moveDirection);
        }

        double goalBearing = absoluteBearing(myX, myY, goal.x, goal.y);
        double turnAngle   = normalRelativeAngle(goalBearing - getHeadingRadians());

        // ---- 4. Emergency reverse if stuck in a corner ----
        boolean nearWall = (myX < WALL_MARGIN + 30 || myX > getBattleFieldWidth()  - WALL_MARGIN - 30 ||
                            myY < WALL_MARGIN + 30 || myY > getBattleFieldHeight() - WALL_MARGIN - 30);
        if (nearWall && Math.abs(turnAngle) > Math.PI * 0.7) {
            if (!reversing) {
                reversing = true;
                moveDirection = -moveDirection;
            }
        } else {
            reversing = false;
        }

        // Execute movement
        setTurnRightRadians(Math.tan(turnAngle));
        setAhead(120 * moveDirection * (Math.abs(turnAngle) > Math.PI / 2 ? -1 : 1));
    }

    /** Turn towards `angle` and move forward `dist` (handles backwards movement). */
    private void goTo(double angle, double dist) {
        double turn = normalRelativeAngle(angle - getHeadingRadians());
        setTurnRightRadians(Math.tan(turn));
        setAhead(dist * (Math.abs(turn) > Math.PI / 2 ? -1 : 1));
    }

    // ---------------- Events ----------------

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        // Track heading changes for better prediction
        double newHeading = e.getHeadingRadians();
        if (enemyScanCount > 0) {
            enemyHeadingChange = normalRelativeAngle(newHeading - enemyHeading);
        }
        enemyHeading = newHeading;
        enemyScanCount++;

        enemyBearing  = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();

        double absBearing = getHeadingRadians() + enemyBearing;
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        // ---- Detect enemy bullet fire and spawn a wave ----
        double energyDrop = 0;
        if (lastEnemyEnergy > 0 && e.getEnergy() < lastEnemyEnergy) {
            energyDrop = lastEnemyEnergy - e.getEnergy();
        }
        lastEnemyEnergy = e.getEnergy();
        enemyEnergy = e.getEnergy();

        lastScanTime = getTime();

        if (energyDrop >= 0.1 && energyDrop <= 3.01) {
            double bulletSpeed = 20.0 - 3.0 * energyDrop;
            waves.add(new EnemyWave(enemyX, enemyY, getTime(), bulletSpeed, energyDrop));
        }

        // Clean up old waves
        cleanupWaves();
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Remove the wave that most likely hit us
        if (!waves.isEmpty()) {
            waves.remove(0);
        }
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        // Bounce away from the wall
        moveDirection = -moveDirection;
        setAhead(60 * moveDirection);
        setTurnRightRadians(Math.PI / 3);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Back off to regain spacing
        moveDirection = -moveDirection;
        setBack(80);
    }

    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        // Could track accuracy here if needed
    }

    // ---------------- Wave management ----------------

    private void cleanupWaves() {
        long currentTime = getTime();
        for (int i = waves.size() - 1; i >= 0; i--) {
            EnemyWave w = waves.get(i);
            double waveRadius = w.bulletSpeed * (currentTime - w.fireTime);
            double dx = getX() - w.fireX;
            double dy = getY() - w.fireY;
            double distToSource = Math.sqrt(dx * dx + dy * dy);
            if (waveRadius > distToSource + 100 || currentTime - w.fireTime > 200) {
                waves.remove(i);
            }
        }
    }

    // ---------------- Bullet wave model ----------------

    private static class EnemyWave {
        final double fireX, fireY;
        final long   fireTime;
        final double bulletSpeed;
        final double bulletPower;

        EnemyWave(double x, double y, long time, double speed, double power) {
            this.fireX = x;
            this.fireY = y;
            this.fireTime = time;
            this.bulletSpeed = speed;
            this.bulletPower = power;
        }
    }
}