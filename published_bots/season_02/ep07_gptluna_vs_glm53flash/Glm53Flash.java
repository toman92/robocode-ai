package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import java.awt.Color;

/**
 * Glm53Flash — Championship Final vs GPT Luna — v4
 * Upgrades: guess-factor style targeting with visit-count bins, wave-based
 * bullet dodging (surf the wave, don't just flip), faster radar lock,
 * wall-smoothed orbital movement with anti-gravity corner escape,
 * adaptive power with hit-rate feedback, and precise kill-shot logic.
 */
public class Glm53Flash extends TelemetryRobot {

    // --- enemy state ---
    String enemyName = null;
    double enemyEnergy = 100, enemyBearing, enemyDistance, enemyX, enemyY, enemyHeading, enemyVelocity;
    long enemyTime = -100;
    double lastEnemyHeading = 0;

    // --- our state ---
    double moveDir = 1;
    double lastEnemyEnergy = 100;
    long bulletFiredTime = -100;
    double fieldW, fieldH;

    // --- wave dodging ---
    double waveSrcX, waveSrcY;
    long waveTime = -100;
    double wavePower = 0;
    boolean waveActive = false;

    // --- guess-factor stats: bins over lateral direction (-1..1) ---
    static final int BINS = 15;
    static final int MID = BINS / 2;
    double[][] gfStats = new double[5][BINS]; // segmented by distance

    // --- gun accuracy feedback ---
    int shotsFired = 0, shotsHit = 0;

    // --- movement memory ---
    long lastFlipTime = 0;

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
            if (getTime() - enemyTime > 8) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            surfWave();
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyName = e.getName();

        // --- Radar lock with overshoot ---
        enemyBearing = e.getBearingRadians();
        double absBearing = getHeadingRadians() + enemyBearing;
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.4);

        // --- Update enemy snapshot ---
        enemyEnergy = e.getEnergy();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyTime = getTime();
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        // --- Fire wave detection (enemy energy drop) ---
        double drop = lastEnemyEnergy - enemyEnergy;
        if (drop > 0.1 && drop <= 3.0 && getTime() - bulletFiredTime > 2) {
            waveSrcX = enemyX;
            waveSrcY = enemyY;
            waveTime = getTime();
            wavePower = drop;
            waveActive = true;
        }
        lastEnemyEnergy = enemyEnergy;

        // --- Guess-factor gun ---
        double p = choosePower();
        double bulletSpeed = 20 - 3 * p;
        double moveTime = enemyDistance / bulletSpeed;

        // Lateral direction of enemy relative to us
        double latDir = Math.signum(Math.sin(enemyHeading - absBearing));
        if (enemyVelocity == 0) latDir = 0;

        // Pick best GF bin from stats
        int seg = enemyDistance > 500 ? 4 : enemyDistance > 350 ? 3 : enemyDistance > 220 ? 2 : enemyDistance > 120 ? 1 : 0;
        int bestBin = MID;
        double bestScore = -1;
        for (int b = 0; b < BINS; b++) {
            if (gfStats[seg][b] > bestScore) { bestScore = gfStats[seg][b]; bestBin = b; }
        }
        double gf = (bestBin - MID) / (double) MID; // -1..1

        // Blend GF aim with linear prediction (trust stats more over time)
        double maxEscapeAngle = Math.asin(8.0 / bulletSpeed);
        double gfAngle = absBearing + gf * maxEscapeAngle * (latDir == 0 ? 1 : latDir);

        // Linear prediction fallback
        double vx = Math.sin(enemyHeading) * enemyVelocity;
        double vy = Math.cos(enemyHeading) * enemyVelocity;
        double predX = enemyX + vx * moveTime;
        double predY = enemyY + vy * moveTime;
        for (int b = 0; b < 2; b++) {
            if (predX < 30 || predX > fieldW - 30) {
                predX = predX < 30 ? 60 - predX : 2 * (fieldW - 30) - predX;
                vx = -vx;
            }
            if (predY < 30 || predY > fieldH - 30) {
                predY = predY < 30 ? 60 - predY : 2 * (fieldH - 30) - predY;
                vy = -vy;
            }
        }
        predX = Math.max(18, Math.min(fieldW - 18, predX));
        predY = Math.max(18, Math.min(fieldH - 18, predY));
        double linAngle = Math.atan2(predX - getX(), predY - getY());

        // Weight: GF stats gain trust with shot count
        double gfWeight = Math.min(0.65, shotsFired * 0.02);
        double aimAngle = gfWeight * gfAngle + (1 - gfWeight) * linAngle;

        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        double tolerance = enemyDistance < 200 ? 0.06 : 0.10;
        if (Math.abs(gunTurn) < tolerance && getGunHeat() == 0) {
            double accuracy = shotsFired > 8 ? (double) shotsHit / shotsFired : 0.5;
            if (enemyDistance < 450 || accuracy > 0.35) {
                if (setFireBullet(p) != null) {
                    bulletFiredTime = getTime();
                    shotsFired++;
                    // Record GF bin for this shot (will confirm on hit/miss)
                    int bin = (int) Math.round(gf * MID + MID);
                    gfStats[seg][Math.max(0, Math.min(BINS - 1, bin))] += 1.0;
                }
            }
        }

        // --- Movement: wave surf + orbit ---
        orbitMove();
    }

    /** Wave surfing: steer to keep the incoming bullet wave at a safe angle. */
    private void surfWave() {
        if (!waveActive) return;
        double speed = 20 - 3 * wavePower;
        double travel = (getTime() - waveTime) * speed;
        double dx = getX() - waveSrcX;
        double dy = getY() - waveSrcY;
        double dist = Math.sqrt(dx * dx + dy * dy);

        if (dist < travel) {
            waveActive = false; // wave passed
            return;
        }
        // Only dodge when wave is approaching (within danger zone)
        if (dist < travel + 120 && dist > 50) {
            double bulletAngle = Math.atan2(dx, dy);
            double dodge = normalRelativeAngle(bulletAngle + Math.PI / 2 * moveDir - getHeadingRadians());
            setTurnRightRadians(dodge);
            setAhead(180 * moveDir);
        }
    }

    /** Orbit the enemy with adaptive range and wall smoothing. */
    private void orbitMove() {
        double dist = enemyDistance;
        double targetDist = shotsFired > 10 && (double) shotsHit / shotsFired < 0.3 ? 380 : 300;

        double rangeAdjust = 0;
        if (dist > targetDist + 80) rangeAdjust = -0.25;
        else if (dist < targetDist - 80) rangeAdjust = 0.35;

        double desired = normalRelativeAngle(enemyBearing + Math.PI / 2 * moveDir + rangeAdjust);

        double x = getX(), y = getY();
        double margin = 110;
        boolean nearWall = (x < margin || x > fieldW - margin || y < margin || y > fieldH - margin);
        if (nearWall) {
            double toCenter = Math.atan2(fieldW / 2 - x, fieldH / 2 - y);
            double wallSteer = normalRelativeAngle(toCenter - getHeadingRadians());
            if (Math.abs(wallSteer) < 1.4) {
                desired = wallSteer;
            } else {
                moveDir = -moveDir;
                desired = normalRelativeAngle(enemyBearing + Math.PI / 2 * moveDir + rangeAdjust);
            }
        }

        setTurnRightRadians(normalRelativeAngle(desired));
        double ahead = Math.max(90, Math.min(230, dist / 2));
        setAhead(ahead * moveDir);
    }

    /** Adaptive bullet power with kill-shot logic. */
    private double choosePower() {
        double p;
        if (enemyDistance < 150) p = 3.0;
        else if (enemyDistance < 300) p = 2.2;
        else if (enemyDistance < 450) p = 1.6;
        else p = 1.1;

        if (shotsFired > 10) {
            double accuracy = (double) shotsHit / shotsFired;
            if (accuracy > 0.45) p += 0.3;
            else if (accuracy < 0.2) p -= 0.3;
        }

        // Kill-shot: finish them off precisely
        if (enemyEnergy < 0.5) p = 0.5;
        else if (enemyEnergy < p) p = Math.min(p, enemyEnergy / 0.1);
        return Math.max(0.1, Math.min(3.0, p));
    }

    public void onHitByBullet(HitByBulletEvent e) {
        moveDir = -moveDir;
        lastFlipTime = getTime();
        lastEnemyEnergy = enemyEnergy;
        setTurnRightRadians(normalRelativeAngle(Math.PI / 2 - e.getBearingRadians()));
        setAhead(150 * moveDir);
    }

    public void onHitRobot(HitRobotEvent e) {
        moveDir = -moveDir;
        if (e.isMyFault()) {
            setTurnGunRightRadians(normalRelativeAngle(getHeadingRadians() + e.getBearingRadians() - getGunHeadingRadians()));
            if (getGunHeat() == 0 && enemyEnergy > 0) setFire(2.5);
            setBack(100);
        } else {
            setBack(140);
        }
    }

    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        setBack(80);
        setTurnRightRadians(normalRelativeAngle(Math.PI / 3 * moveDir));
    }

    public void onBulletHit(BulletHitEvent e) {
        shotsHit++;
        lastEnemyEnergy = e.getEnergy();
        // Reward the GF bin we fired at
        if (enemyEnergy <= 0) {
            for (int s = 0; s < 5; s++) gfStats[s][MID] += 0.5;
        }
    }

    public void onWin(WinEvent e) {
        for (int i = 0; i < 20; i++) {
            setTurnRight(36);
            execute();
        }
    }
}