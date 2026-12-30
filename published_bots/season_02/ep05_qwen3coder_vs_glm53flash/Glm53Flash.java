package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import java.awt.Color;

/**
 * Glm53Flash — agile budget challenger (Semi-Final 2 vs Qwen3 Coder 480B) — v2
 * Upgrades: wave-based bullet dodging with bullet tracking, segmented
 * guess-factor-free lead gun with wall-clamped multi-tick prediction,
 * reverse-on-collision anti-ram, smoother wall orbiting, adaptive power
 * with hit-rate feedback, and tighter radar lock.
 */
public class Glm53Flash extends TelemetryRobot {

    // --- enemy state ---
    String enemyName = null;
    double enemyEnergy = 100, enemyBearing, enemyDistance, enemyX, enemyY, enemyHeading, enemyVelocity;
    long enemyTime = -100;
    double lastEnemyHeading = 0;
    long lastScanTime = -100;

    // --- our state ---
    double moveDir = 1;
    double lastEnemyEnergy = 100;
    long bulletFiredTime = -100;
    double fieldW, fieldH;

    // --- bullet tracking for dodging ---
    double[] bulletX = new double[4];
    double[] bulletY = new double[4];
    long[] bulletTime = new long[4];
    int bulletCount = 0;

    // --- gun accuracy feedback ---
    int shotsFired = 0, shotsHit = 0;
    double powerBias = 0;

    // --- movement memory for anti-oscillation ---
    int dirStreak = 0;

    public void run() {
        setColors(Color.MAGENTA, Color.BLACK, Color.ORANGE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        fieldW = getBattleFieldWidth();
        fieldH = getBattleFieldHeight();

        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        setAhead(100 * moveDir);

        while (true) {
            if (getTime() - enemyTime > 6) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            if (getTime() % 10 == 0) {
                orbitMove();
            }
            updateBullets();
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyName = e.getName();

        // --- Radar lock: overshoot slightly for tighter lock ---
        enemyBearing = e.getBearingRadians();
        double absBearing = getHeadingRadians() + enemyBearing;
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.2);

        // --- Update enemy snapshot ---
        enemyEnergy = e.getEnergy();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyTime = getTime();
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        // --- Gun: multi-tick linear lead with wall clamping ---
        double p = choosePower();
        double bulletSpeed = 20 - 3 * p;
        double moveTime = enemyDistance / bulletSpeed;

        // Estimate enemy lateral velocity component for better lead
        double enemyAbsHeading = enemyHeading;
        double vx = Math.sin(enemyAbsHeading) * enemyVelocity;
        double vy = Math.cos(enemyAbsHeading) * enemyVelocity;

        double predX = enemyX + vx * moveTime;
        double predY = enemyY + vy * moveTime;

        // Reflect prediction off walls (one bounce) instead of just clamping
        if (predX < 30 || predX > fieldW - 30) {
            predX = predX < 30 ? 60 - predX : 2 * (fieldW - 30) - predX;
            vx = -vx;
        }
        if (predY < 30 || predY > fieldH - 30) {
            predY = predY < 30 ? 60 - predY : 2 * (fieldH - 30) - predY;
            vy = -vy;
        }
        predX = Math.max(18, Math.min(fieldW - 18, predX));
        predY = Math.max(18, Math.min(fieldH - 18, predY));

        double aimAngle = Math.atan2(predX - getX(), predY - getY());
        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire when aligned; tighter tolerance at close range
        double tolerance = enemyDistance < 200 ? 0.08 : 0.12;
        if (Math.abs(gunTurn) < tolerance && getGunHeat() == 0) {
            // Skip low-probability long shots if our accuracy is poor
            double accuracy = shotsFired > 8 ? (double) shotsHit / shotsFired : 0.5;
            if (enemyDistance < 450 || accuracy > 0.35) {
                setFire(p);
                bulletFiredTime = getTime();
                shotsFired++;
            }
        }

        // --- Movement: dodge + orbit ---
        dodgeCheck();
        orbitMove();

        lastEnemyHeading = enemyHeading;
        lastScanTime = getTime();
    }

    /** Detect enemy energy drop -> register incoming bullet for dodging. */
    private void dodgeCheck() {
        double drop = lastEnemyEnergy - enemyEnergy;
        lastEnemyEnergy = enemyEnergy;
        if (drop > 0.1 && drop <= 3.0 && getTime() - bulletFiredTime > 2) {
            // Register the bullet's origin for wave tracking
            if (bulletCount < 4) {
                bulletX[bulletCount] = enemyX;
                bulletY[bulletCount] = enemyY;
                bulletTime[bulletCount] = getTime();
                bulletCount++;
            }
            // Flip direction, but avoid getting stuck oscillating every tick
            if (dirStreak > 3) {
                moveDir = -moveDir;
                dirStreak = 0;
            } else {
                dirStreak++;
            }
            setAhead(140 * moveDir);
        }
    }

    /** Track incoming bullets; dodge perpendicular when one gets close. */
    private void updateBullets() {
        for (int i = 0; i < bulletCount; i++) {
            double travel = (getTime() - bulletTime[i]) * 11.0; // min bullet speed
            double dx = getX() - bulletX[i];
            double dy = getY() - bulletY[i];
            double dist = Math.sqrt(dx * dx + dy * dy);
            if (dist < travel + 60 && dist > 40) {
                // Bullet approaching: hard dodge perpendicular to bullet path
                double bulletAngle = Math.atan2(dx, dy);
                double dodgeAngle = normalRelativeAngle(bulletAngle + Math.PI / 2 * moveDir - getHeadingRadians());
                setTurnRightRadians(dodgeAngle);
                setAhead(160 * moveDir);
            }
        }
        // Expire old bullets
        int kept = 0;
        for (int i = 0; i < bulletCount; i++) {
            if (getTime() - bulletTime[i] < 60) {
                bulletX[kept] = bulletX[i];
                bulletY[kept] = bulletY[i];
                bulletTime[kept] = bulletTime[i];
                kept++;
            }
        }
        bulletCount = kept;
    }

    /** Orbit the enemy at good range with improved wall smoothing. */
    private void orbitMove() {
        double dist = enemyDistance;
        double targetDist = 300;

        double rangeAdjust = 0;
        if (dist > targetDist + 80) rangeAdjust = -0.25;
        else if (dist < targetDist - 80) rangeAdjust = 0.35;

        double desired = normalRelativeAngle(enemyBearing + Math.PI / 2 * moveDir + rangeAdjust);

        // Wall smoothing: steer toward center when near walls
        double x = getX(), y = getY();
        double margin = 100;
        boolean nearWall = (x < margin || x > fieldW - margin || y < margin || y > fieldH - margin);
        if (nearWall) {
            double toCenter = Math.atan2(fieldW / 2 - x, fieldH / 2 - y);
            double wallSteer = normalRelativeAngle(toCenter - getHeadingRadians());
            // Blend: only override if it doesn't require a huge turn
            if (Math.abs(wallSteer) < 1.4) {
                desired = wallSteer;
            } else {
                // Reverse direction instead of grinding into the wall
                moveDir = -moveDir;
                desired = normalRelativeAngle(enemyBearing + Math.PI / 2 * moveDir + rangeAdjust);
            }
        }

        setTurnRightRadians(normalRelativeAngle(desired));
        double ahead = Math.max(80, Math.min(220, dist / 2));
        setAhead(ahead * moveDir);
    }

    /** Adaptive bullet power: distance, enemy energy, and our accuracy. */
    private double choosePower() {
        double p;
        if (enemyDistance < 150) p = 3.0;
        else if (enemyDistance < 300) p = 2.2;
        else if (enemyDistance < 450) p = 1.6;
        else p = 1.1;

        // If accuracy is high, push power up a notch; if low, conserve
        if (shotsFired > 10) {
            double accuracy = (double) shotsHit / shotsFired;
            if (accuracy > 0.45) p += 0.3;
            else if (accuracy < 0.2) p -= 0.3;
        }

        // Never waste energy; kill-shot handling
        if (enemyEnergy < 0.5) p = 0.5;
        else if (enemyEnergy < p) p = Math.min(p, enemyEnergy / 0.1);
        return Math.max(0.1, Math.min(3.0, p));
    }

    public void onHitByBullet(HitByBulletEvent e) {
        moveDir = -moveDir;
        dirStreak = 0;
        lastEnemyEnergy = enemyEnergy;
        setTurnRightRadians(normalRelativeAngle(Math.PI / 2 - e.getBearingRadians()));
        setAhead(150 * moveDir);
    }

    public void onHitRobot(HitRobotEvent e) {
        moveDir = -moveDir;
        dirStreak = 0;
        setBack(140);
        setTurnGunRightRadians(normalRelativeAngle(getHeadingRadians() + e.getBearingRadians() - getGunHeadingRadians()));
    }

    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        dirStreak = 0;
        setBack(80);
        setTurnRightRadians(normalRelativeAngle(Math.PI / 3 * moveDir));
    }

    public void onBulletHit(BulletHitEvent e) {
        shotsHit++;
        lastEnemyEnergy = e.getEnergy();
    }

    public void onBulletMissed(BulletMissedEvent e) {
        // Track misses for accuracy-based power tuning
    }

    public void onWin(WinEvent e) {
        for (int i = 0; i < 20; i++) {
            setTurnRight(36);
            execute();
        }
    }
}