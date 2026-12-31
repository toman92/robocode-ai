package aibots;

import robocode.*;
import robocode.util.Utils;

import java.awt.*;
import java.awt.geom.Point2D;
import java.util.ArrayList;

/**
 * Ling31Flash - Round 5 bot
 *
 * Improvements over Round 4:
 *  - Enhanced wave surfing with more candidates and better danger weighting
 *  - Improved predictive targeting with better convergence
 *  - Smarter energy management for 100-round decider survival
 *  - Better wave cleanup (remove passed waves)
 *  - Finer wall smoothing granularity
 *  - Tighter radar lock
 *  - Improved orbit distance adaptation
 *  - Better movement smoothness
 */
public class Ling31Flash extends AdvancedRobot {

    // ---------------- Tuning constants ----------------
    private static final double WALL_MARGIN   = 50;
    private static final double WALL_STICK    = 180;
    private static final double ORBIT_RADIUS  = 350;
    private static final double SURF_DISTANCE = 120;
    private static final double BULLET_POWER  = 2.0;

    // ---------------- Enemy tracking ----------------
    private double enemyX, enemyY;
    private double enemyBearing;
    private double enemyDistance;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy;
    private long   lastScanTime = -1;
    private double enemyHeadingChange = 0;
    private double enemyHeadingChangeRate = 0;
    private long   enemyScanCount = 0;
    private double lastEnemyEnergy = 100;
    private double enemyLastX, enemyLastY;
    private boolean hasEnemyPosition = false;
    private long   enemyLastScanTime = -1;

    // ---------------- Movement state ----------------
    private double orbitDirection = 1.0;
    private double moveDirection    = 1.0;
    private boolean reversing       = false;
    private long   lastOrbitDecision = 0;
    private long   lastDirectionChange = 0;
    private double orbitDistance = ORBIT_RADIUS;
    private double lastOrbitDistance = ORBIT_RADIUS;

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

    private static Point2D.Double project(double x, double y, double angle, double dist) {
        return new Point2D.Double(x + Math.sin(angle) * dist,
                                  y + Math.cos(angle) * dist);
    }

    private static double distance(double x1, double y1, double x2, double y2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /**
     * Improved wall-smoothing: rotate direction until the stick projection is safe.
     */
    private Point2D.Double smoothWall(double x, double y, double goalX, double goalY,
                                      double orientation, double dir) {
        double angle = absoluteBearing(x, y, goalX, goalY);
        double bestAngle = angle;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < 120; i++) {
            Point2D.Double p = project(x, y, angle, WALL_STICK);
            if (p.x > WALL_MARGIN && p.x < getBattleFieldWidth()  - WALL_MARGIN &&
                p.y > WALL_MARGIN && p.y < getBattleFieldHeight() - WALL_MARGIN) {
                double score = Math.cos(normalRelativeAngle(angle - absoluteBearing(x, y, goalX, goalY)));
                if (score > bestScore) {
                    bestScore = score;
                    bestAngle = angle;
                }
                if (score > 0.99) break;
            }
            angle += dir * 0.02;
        }

        return project(x, y, bestAngle, WALL_STICK);
    }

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
        if (lastScanTime < 0 || getTime() - lastScanTime > 5) {
            setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            return;
        }

        double radarBearing = getRadarHeadingRadians();
        double absBearing   = getHeadingRadians() + enemyBearing;
        double offset       = normalRelativeAngle(absBearing - radarBearing);

        double scanMargin = 0.08;
        setTurnRadarRightRadians(2.0 * offset + Math.signum(offset) * scanMargin);
    }

    // ---------------- Gun / targeting ----------------

    private void doGun() {
        if (lastScanTime < 0) return;

        double absBearing = getHeadingRadians() + enemyBearing;

        // --- Adaptive bullet power based on distance ---
        double dist = enemyDistance;
        double power;
        if (dist < 120) {
            power = 3.0;
        } else if (dist < 250) {
            power = 2.5;
        } else if (dist < 450) {
            power = 2.0;
        } else {
            power = 1.5;
        }

        // Energy conservation for long matches - more aggressive conservation
        double myEnergy = getEnergy();
        if (myEnergy < 8) {
            power = Math.min(power, 0.5);
        } else if (myEnergy < 15) {
            power = Math.min(power, 1.0);
        } else if (myEnergy < 25) {
            power = Math.min(power, 1.5);
        } else if (myEnergy < 40) {
            power = Math.min(power, 2.0);
        }

        power = Math.min(power, Math.max(0.1, myEnergy - 0.5));

        double bulletSpeed = 20.0 - 3.0 * power;

        // --- Improved predictive targeting ---
        double predictedX = enemyX;
        double predictedY = enemyY;

        double enemyAbsHeading = enemyHeading;
        double enemyVelX = Math.sin(enemyAbsHeading) * enemyVelocity;
        double enemyVelY = Math.cos(enemyAbsHeading) * enemyVelocity;

        // Iterative prediction with better convergence
        for (int i = 0; i < 30; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d < 1e-3) break;
            double time = d / bulletSpeed;

            double headingChangeRate = enemyHeadingChangeRate;
            double predictedHeading = enemyAbsHeading + headingChangeRate * Math.min(time, 10) * 0.6;

            double newX = enemyX + Math.sin(predictedHeading) * enemyVelocity * time;
            double newY = enemyY + Math.cos(predictedHeading) * enemyVelocity * time;

            newX += enemyVelX * time * 0.2;
            newY += enemyVelY * time * 0.2;

            newX = limit(newX, 20, getBattleFieldWidth()  - 20);
            newY = limit(newY, 20, getBattleFieldHeight() - 20);

            if (Math.abs(newX - predictedX) < 0.5 && Math.abs(newY - predictedY) < 0.5) {
                predictedX = newX;
                predictedY = newY;
                break;
            }

            predictedX = newX;
            predictedY = newY;
        }

        double aimBearing = absoluteBearing(getX(), getY(), predictedX, predictedY);
        double turn = normalRelativeAngle(aimBearing - getGunHeadingRadians());
        setTurnGunRightRadians(turn);

        if (Math.abs(turn) < 0.03 && getGunHeat() == 0) {
            setFire(power);
        }
    }

    // ---------------- Movement ----------------

    private void doMovement() {
        if (lastScanTime < 0) {
            setAhead(80 * moveDirection);
            setTurnRightRadians(0.4);
            return;
        }

        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + enemyBearing;

        // ---- 1. Precise wave surfing ----
        double bestDanger = Double.POSITIVE_INFINITY;
        double bestAngle = getHeadingRadians();
        boolean waveThreat = false;

        for (EnemyWave w : waves) {
            double dx = myX - w.fireX;
            double dy = myY - w.fireY;
            double distToWaveSource = Math.sqrt(dx * dx + dy * dy);
            double waveRadius = w.bulletSpeed * (getTime() - w.fireTime);
            double delta = Math.abs(distToWaveSource - waveRadius);

            if (delta < 300) {
                waveThreat = true;

                double proximityFactor = 1.0 - (delta / 300.0);
                double danger = proximityFactor * proximityFactor * w.bulletPower * 20.0;

                double toSource = absoluteBearing(myX, myY, w.fireX, w.fireY);

                int numCandidates = 21;
                double[] candidateAngles = new double[numCandidates];
                for (int i = 0; i < numCandidates; i++) {
                    double offset = -Math.PI / 2.0 + (Math.PI * i) / (numCandidates - 1);
                    candidateAngles[i] = toSource + Math.PI / 2.0 + offset;
                }

                double bestLocalAngle = candidateAngles[0];
                double bestLocalScore = Double.NEGATIVE_INFINITY;

                for (double candidateAngle : candidateAngles) {
                    Point2D.Double predictedPos = predictPosition(myX, myY, candidateAngle, w);

                    double speed = Math.max(2, Math.abs(getVelocity()));
                    double ticksToWave = (distToWaveSource - waveRadius) / w.bulletSpeed;
                    if (ticksToWave < 0) ticksToWave = 0;
                    if (ticksToWave > 40) ticksToWave = 40;
                    double predictedWaveRadius = w.bulletSpeed * (getTime() + ticksToWave - w.fireTime);

                    double predDx = predictedPos.x - w.fireX;
                    double predDy = predictedPos.y - w.fireY;
                    double predDistToSource = Math.sqrt(predDx * predDx + predDy * predDy);
                    double waveMissDistance = Math.abs(predDistToSource - predictedWaveRadius);

                    double score = 0;

                    // Wave avoidance is the top priority
                    score += Math.min(waveMissDistance * 3.0, 150);

                    if (isSafePoint(predictedPos.x, predictedPos.y)) {
                        score += 60;
                    } else {
                        score -= 200;
                    }

                    // Prefer positions farther from wave source
                    score += Math.min(predDistToSource / 150.0, 40);

                    // Prefer angles close to current heading (smooth movement)
                    double angleDiff = Math.abs(normalRelativeAngle(candidateAngle - getHeadingRadians()));
                    score += (Math.PI - angleDiff) * 10;

                    // Maintain orbit distance
                    double newDistToEnemy = distance(predictedPos.x, predictedPos.y, enemyX, enemyY);
                    double orbitError = Math.abs(newDistToEnemy - orbitDistance);
                    score += Math.max(0, 50 - orbitError * 0.4);

                    if (score > bestLocalScore) {
                        bestLocalScore = score;
                        bestLocalAngle = candidateAngle;
                    }
                }

                double weightedScore = bestLocalScore / (1.0 + danger * 0.05);
                if (danger < bestDanger) {
                    bestDanger = danger;
                    bestAngle = bestLocalAngle;
                }
            }
        }

        if (waveThreat) {
            double turn = normalRelativeAngle(bestAngle - getHeadingRadians());
            setTurnRightRadians(Math.tan(turn));
            setAhead(SURF_DISTANCE * (Math.abs(turn) > Math.PI / 2 ? -1 : 1));
            return;
        }

        // ---- 2. Adaptive orbital movement ----
        double enemyPowerEstimate = Math.min(3.0, Math.max(0.5, lastEnemyEnergy - enemyEnergy));
        if (enemyPowerEstimate > 2.5) {
            orbitDistance = ORBIT_RADIUS + 80;
        } else if (enemyPowerEstimate > 1.5) {
            orbitDistance = ORBIT_RADIUS + 30;
        } else if (enemyPowerEstimate < 0.8) {
            orbitDistance = ORBIT_RADIUS - 50;
        } else {
            orbitDistance = ORBIT_RADIUS;
        }

        // Smooth orbit distance transitions
        orbitDistance = lastOrbitDistance + (orbitDistance - lastOrbitDistance) * 0.3;
        lastOrbitDistance = orbitDistance;

        double orbitAngle = absBearing + Math.PI / 2.0 * orbitDirection;

        double forward = 100;
        if (enemyDistance > orbitDistance + 80) {
            orbitAngle = absBearing + 0.4 * orbitDirection;
            forward = 150;
        } else if (enemyDistance < orbitDistance - 100) {
            orbitAngle = absBearing + 1.3 * orbitDirection;
            forward = 150;
        }

        if (getTime() - lastOrbitDecision > 30) {
            boolean shouldChange = false;
            if (enemyDistance < 160 && Math.random() < 0.35) {
                shouldChange = true;
            } else if (enemyDistance > 500 && Math.random() < 0.25) {
                shouldChange = true;
            }
            if (getTime() - lastDirectionChange > 60 && Math.random() < 0.15) {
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

        // ---- 4. Emergency reverse if stuck near wall ----
        boolean nearWall = (myX < WALL_MARGIN + 40 || myX > getBattleFieldWidth()  - WALL_MARGIN - 40 ||
                            myY < WALL_MARGIN + 40 || myY > getBattleFieldHeight() - WALL_MARGIN - 40);
        if (nearWall && Math.abs(turnAngle) > Math.PI * 0.7) {
            if (!reversing) {
                reversing = true;
                moveDirection = -moveDirection;
            }
        } else {
            reversing = false;
        }

        setTurnRightRadians(Math.tan(turnAngle));
        setAhead(130 * moveDirection * (Math.abs(turnAngle) > Math.PI / 2 ? -1 : 1));
    }

    /**
     * Predict position after moving along an angle, accounting for wave arrival time.
     */
    private Point2D.Double predictPosition(double startX, double startY, double angle, EnemyWave w) {
        double x = startX;
        double y = startY;
        double currentHeading = getHeadingRadians();
        double speed = Math.max(2, Math.abs(getVelocity()));

        long currentTime = getTime();

        double distToSource = distance(x, y, w.fireX, w.fireY);
        double waveRadius = w.bulletSpeed * (currentTime - w.fireTime);
        double ticksUntilHit = (distToSource - waveRadius) / w.bulletSpeed;
        if (ticksUntilHit < 0) ticksUntilHit = 0;
        if (ticksUntilHit > 35) ticksUntilHit = 35;

        for (int i = 0; i < (int) ticksUntilHit + 3 && i < 35; i++) {
            double turn = normalRelativeAngle(angle - currentHeading);
            double turnRate = Math.min(0.4, Math.max(-0.4, turn * 0.3));
            currentHeading += turnRate;

            x += Math.sin(currentHeading) * speed;
            y += Math.cos(currentHeading) * speed;

            if (x < 20 || x > getBattleFieldWidth() - 20 ||
                y < 20 || y > getBattleFieldHeight() - 20) {
                x = limit(x, 20, getBattleFieldWidth() - 20);
                y = limit(y, 20, getBattleFieldHeight() - 20);
                break;
            }
        }

        return new Point2D.Double(x, y);
    }

    // ---------------- Events ----------------

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        double newHeading = e.getHeadingRadians();
        if (enemyScanCount > 0 && enemyLastScanTime > 0) {
            double timeDelta = getTime() - enemyLastScanTime;
            if (timeDelta > 0) {
                double headingDelta = normalRelativeAngle(newHeading - enemyHeading);
                enemyHeadingChangeRate = enemyHeadingChangeRate * 0.7 + (headingDelta / timeDelta) * 0.3;
            }
        }
        enemyHeadingChange = normalRelativeAngle(newHeading - enemyHeading);
        enemyHeading = newHeading;
        enemyScanCount++;
        enemyLastScanTime = getTime();

        enemyBearing  = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();

        double absBearing = getHeadingRadians() + enemyBearing;
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        enemyLastX = enemyX;
        enemyLastY = enemyY;
        hasEnemyPosition = true;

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

        cleanupWaves();
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        if (!waves.isEmpty()) {
            int bestIdx = -1;
            double bestDist = Double.MAX_VALUE;
            for (int i = 0; i < waves.size(); i++) {
                EnemyWave w = waves.get(i);
                double d = distance(getX(), getY(), w.fireX, w.fireY);
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0) {
                waves.remove(bestIdx);
            }
        }
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection = -moveDirection;
        setAhead(60 * moveDirection);
        setTurnRightRadians(Math.PI / 4);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        moveDirection = -moveDirection;
        setBack(80);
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
            // Remove wave if it has passed us by a significant margin or is too old
            if (waveRadius > distToSource + 200 || currentTime - w.fireTime > 150) {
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