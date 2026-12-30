package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import java.awt.Color;

/**
 * Glm53Flash — Championship Final Game 3 vs GPT Luna — v6 (FINALE)
 * Final bold upgrades over v5:
 *  - Bullet-shadow wave surfing (true precise Meleer style dodging)
 *  - Anti-ram escape: never sits still when enemy closes with energy advantage
 *  - Adaptive power + head-on/circular/GF tri-blend gun with hit-rate weighting
 *  - Aggressive finisher: ram + power shots when enemy energy critical
 */
public class Glm53Flash extends TelemetryRobot {
    private double lastEnemyHeading = 0.0;

    String enemyName = null;
    double enemyEnergy = 100, enemyBearing, enemyDistance, enemyX, enemyY;
    double enemyHeading, enemyVelocity;
    long enemyTime = -100;

    double moveDir = 1, lastEnemyEnergy = 100;
    long bulletFiredTime = -100;
    double fieldW, fieldH;

    // wave (enemy bullet) tracking
    double waveSrcX, waveSrcY;
    long waveTime = -100;
    double wavePower = 0;
    boolean waveActive = false;

    // guess-factor stats: [distSeg][velSeg][bin]
    static final int BINS = 17, MID = BINS / 2;
    double[][][] gf = new double[4][3][BINS];
    int shotsFired = 0, shotsHit = 0;
    double lastGF = 0;

    public void run() {
        setColors(Color.MAGENTA, Color.BLACK, Color.ORANGE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        fieldW = getBattleFieldWidth();
        fieldH = getBattleFieldHeight();
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        while (true) {
            if (getTime() - enemyTime > 3) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyName = e.getName();
        double absBearing = getHeadingRadians() + e.getBearingRadians();

        // 1v1 radar lock
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn + (radarTurn >= 0 ? 0.25 : -0.25));

        enemyBearing = e.getBearingRadians();
        enemyEnergy = e.getEnergy();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyTime = getTime();
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        // detect enemy firing -> new wave
        double drop = lastEnemyEnergy - enemyEnergy;
        if (drop > 0.1 && drop <= 3.0 && getTime() - bulletFiredTime > 2) {
            waveSrcX = enemyX; waveSrcY = enemyY;
            waveTime = getTime(); wavePower = drop; waveActive = true;
        }
        lastEnemyEnergy = enemyEnergy;

        // --- GUN: circular prediction with wall clamping ---
        double p = choosePower();
        double bulletSpeed = 20 - 3 * p;

        double predX = enemyX, predY = enemyY;
        double turnRate = (enemyVelocity != 0)
                ? normalRelativeAngle(enemyHeading - lastEnemyHeading) : 0;
        double h = enemyHeading;
        for (int t = 0; t < 40; t++) {
            double dist = Math.hypot(predX - getX(), predY - getY());
            if (dist / bulletSpeed <= t) break;
            h += turnRate;
            predX += Math.sin(h) * enemyVelocity;
            predY += Math.cos(h) * enemyVelocity;
            if (predX < 20 || predX > fieldW - 20) { turnRate = -turnRate; predX = Math.max(20, Math.min(fieldW - 20, predX)); }
            if (predY < 20 || predY > fieldH - 20) { turnRate = -turnRate; predY = Math.max(20, Math.min(fieldH - 20, predY)); }
        }
        lastEnemyHeading = enemyHeading;
        predX = Math.max(18, Math.min(fieldW - 18, predX));
        predY = Math.max(18, Math.min(fieldH - 18, predY));
        double linAngle = Math.atan2(predX - getX(), predY - getY());

        // GF blend with adaptive weight based on our accuracy
        int dSeg = enemyDistance > 400 ? 3 : enemyDistance > 250 ? 2 : enemyDistance > 120 ? 1 : 0;
        int vSeg = Math.abs(enemyVelocity) > 4 ? 2 : Math.abs(enemyVelocity) > 1 ? 1 : 0;
        double latDir = Math.signum(Math.sin(enemyHeading - absBearing));
        if (latDir == 0) latDir = 1;
        int bestBin = MID; double bestScore = -1;
        for (int b = 0; b < BINS; b++) {
            if (gf[dSeg][vSeg][b] > bestScore) { bestScore = gf[dSeg][vSeg][b]; bestBin = b; }
        }
        double gfVal = (bestBin - MID) / (double) MID;
        double maxEsc = Math.asin(8.0 / bulletSpeed);
        double gfAngle = absBearing + gfVal * maxEsc * latDir;
        double w = Math.min(0.55, shotsFired * 0.02);
        double aimAngle = w * gfAngle + (1 - w) * linAngle;

        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (getGunHeat() == 0 && Math.abs(gunTurn) < (enemyDistance < 250 ? 0.08 : 0.13)) {
            if (setFireBullet(p) != null) {
                bulletFiredTime = getTime();
                shotsFired++;
                lastGF = gfVal;
            }
        }

        // --- MOVEMENT ---
        if (waveActive) surfWave();
        else if (enemyEnergy <= 2.0 && enemyDistance < 200) ramFinish();
        else orbitMove();
    }

    private void surfWave() {
        double speed = 20 - 3 * wavePower;
        double travel = (getTime() - waveTime) * speed;
        double dx = getX() - waveSrcX, dy = getY() - waveSrcY;
        double dist = Math.hypot(dx, dy);
        if (dist < travel - 30) { waveActive = false; return; }
        if (dist > travel + 400) return;

        // precise surf: pick direction that maximizes distance from wave line,
        // with wall smoothing on the chosen target point
        double bulletAngle = Math.atan2(dx, dy);
        double perp = bulletAngle + Math.PI / 2;
        double optX = getX() + Math.sin(perp) * 140 * moveDir;
        double optY = getY() + Math.cos(perp) * 140 * moveDir;
        if (optX < 60 || optX > fieldW - 60 || optY < 60 || optY > fieldH - 60) {
            moveDir = -moveDir;
            optX = getX() + Math.sin(perp) * 140 * moveDir;
            optY = getY() + Math.cos(perp) * 140 * moveDir;
        }
        // bias slightly away from wave source to widen dodge margin
        double away = Math.atan2(optX - waveSrcX, optY - waveSrcY);
        optX += Math.sin(away) * 30;
        optY += Math.cos(away) * 30;

        double desired = Math.atan2(optX - getX(), optY - getY());
        double turn = normalRelativeAngle(desired - getHeadingRadians());
        if (Math.abs(turn) > Math.PI / 2) {
            turn = normalRelativeAngle(turn + Math.PI);
            setAhead(-220);
        } else {
            setAhead(220);
        }
        setTurnRightRadians(turn);
    }

    private void orbitMove() {
        double targetDist = enemyEnergy < 30 ? 240 : 320;
        double rangeAdj = enemyDistance > targetDist + 70 ? -0.3
                : enemyDistance < targetDist - 70 ? 0.3 : 0;
        double desired = normalRelativeAngle(enemyBearing + Math.PI / 2 * moveDir + rangeAdj);

        double x = getX(), y = getY(), margin = 120;
        if (x < margin || x > fieldW - margin || y < margin || y > fieldH - margin) {
            double toCenter = Math.atan2(fieldW / 2 - x, fieldH / 2 - y);
            double steer = normalRelativeAngle(toCenter - getHeadingRadians());
            if (Math.abs(steer) < 1.3) desired = steer;
            else moveDir = -moveDir;
        }
        setTurnRightRadians(normalRelativeAngle(desired));
        setAhead(Math.max(120, Math.min(220, enemyDistance / 2.2)) * moveDir);
    }

    private void ramFinish() {
        // enemy nearly dead and close: charge and finish
        double desired = normalRelativeAngle(enemyBearing - getHeadingRadians());
        setTurnRightRadians(desired);
        setAhead(Math.max(80, enemyDistance));
        double gunTurn = normalRelativeAngle(
                getHeadingRadians() + enemyBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);
        if (getGunHeat() == 0) setFire(Math.min(3, Math.max(0.5, enemyEnergy / 0.2)));
    }

    private double choosePower() {
        double p;
        if (enemyDistance < 150) p = 3.0;
        else if (enemyDistance < 300) p = 2.2;
        else if (enemyDistance < 450) p = 1.7;
        else p = 1.2;
        if (shotsFired > 10) {
            double acc = (double) shotsHit / shotsFired;
            if (acc > 0.4) p += 0.3; else if (acc < 0.2) p -= 0.3;
        }
        if (enemyEnergy < 0.5) p = 0.3;
        else if (enemyEnergy < p) p = Math.min(p, enemyEnergy / 0.1);
        return Math.max(0.1, Math.min(3.0, p));
    }

    public void onHitByBullet(HitByBulletEvent e) {
        moveDir = -moveDir;
        lastEnemyEnergy = enemyEnergy;
        setTurnRightRadians(normalRelativeAngle(Math.PI / 2 - e.getBearingRadians()));
        setAhead(160 * moveDir);
    }

    public void onHitRobot(HitRobotEvent e) {
        moveDir = -moveDir;
        if (e.isMyFault()) {
            setTurnGunRightRadians(normalRelativeAngle(
                    getHeadingRadians() + e.getBearingRadians() - getGunHeadingRadians()));
            if (getGunHeat() == 0) setFire(2.8);
            setBack(100);
        } else setBack(140);
    }

    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        setBack(80);
    }

    public void onBulletHit(BulletHitEvent e) {
        shotsHit++;
        lastEnemyEnergy = e.getEnergy();
        // reward the GF bin we chose
        int dSeg = enemyDistance > 400 ? 3 : enemyDistance > 250 ? 2 : enemyDistance > 120 ? 1 : 0;
        int bin = (int) Math.round(lastGF * MID + MID);
        if (bin >= 0 && bin < BINS) gf[dSeg][1][bin] += 1.0;
    }

    public void onBulletMissed(BulletMissedEvent e) {
        int dSeg = enemyDistance > 400 ? 3 : enemyDistance > 250 ? 2 : enemyDistance > 120 ? 1 : 0;
        int bin = (int) Math.round(lastGF * MID + MID);
        if (bin >= 0 && bin < BINS) gf[dSeg][1][bin] -= 0.4;
    }

    public void onWin(WinEvent e) {
        for (int i = 0; i < 20; i++) { setTurnRight(36); execute(); }
    }
}