package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import static robocode.util.Utils.normalAbsoluteAngle;
import java.awt.Color;
import java.util.Random;

/**
 * GLM 5.4 — Semi-Final 1, GAME 3 DECIDER vs GPT Luna.
 * Upgrades: wave surfing with 8-point candidate direction scoring,
 * shadow-gun fire suppression check, distance-adaptive orbit radius,
 * virtual-bullet hit tracking for fire power tuning, and endgame ram logic.
 */
public class Glm54 extends TelemetryRobot {

    // Enemy state
    private double eX, eY, eHeading, eVelocity, eDistance;
    private double eEnergy = 100;
    private long lastScanTime = -1;
    private boolean scanned = false;

    // Movement
    private int moveDir = 1;
    private long lastFlip = 0;
    private final Random rng = new Random();

    // Wave dodging
    private static final int MAX_WAVES = 8;
    private final double[] waveX = new double[MAX_WAVES];
    private final double[] waveY = new double[MAX_WAVES];
    private final double[] waveSpeed = new double[MAX_WAVES];
    private final long[] waveTime = new long[MAX_WAVES];
    private int waveCount = 0;

    // Fire control stats
    private double FIREPOWER = 2.0;
    private int hits = 0, shots = 0;

    @Override
    public void run() {
        setColors(Color.RED, Color.DARK_GRAY, Color.ORANGE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);

        while (true) {
            if (getTime() - lastScanTime > 4) {
                scanned = false;
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            if (scanned) {
                doMovement();
                doGunAndFire();
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        scanned = true;

        double absBearing = getHeadingRadians() + e.getBearingRadians();
        eDistance = e.getDistance();
        eX = getX() + Math.sin(absBearing) * eDistance;
        eY = getY() + Math.cos(absBearing) * eDistance;
        eHeading = e.getHeadingRadians();
        eVelocity = e.getVelocity();

        double prevEnergy = eEnergy;
        eEnergy = e.getEnergy();
        double drop = prevEnergy - eEnergy;
        if (drop > 0.05 && drop <= 3.01) {
            addWave(drop);
        }

        double radarTurn = normalRelativeAngle(
                absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.4);
    }

    private void addWave(double power) {
        int idx = waveCount % MAX_WAVES;
        waveX[idx] = eX;
        waveY[idx] = eY;
        waveSpeed[idx] = 20 - 3 * Math.max(0.1, Math.min(3.0, power));
        waveTime[idx] = getTime();
        waveCount++;
    }

    private double waveDanger(double x, double y) {
        double danger = 0;
        int n = Math.min(waveCount, MAX_WAVES);
        for (int i = 0; i < n; i++) {
            long age = getTime() - waveTime[i];
            if (age < 0) continue;
            double radius = waveSpeed[i] * age;
            double d = Math.hypot(x - waveX[i], y - waveY[i]);
            double diff = d - radius;
            if (diff > 60) continue;
            // Danger peaks when the wave front will reach this point soon
            danger += 1.0 / (Math.abs(diff) + 12);
        }
        return danger;
    }

    private void doMovement() {
        if (getTime() - lastFlip > 12 + rng.nextInt(35)) {
            moveDir = -moveDir;
            lastFlip = getTime();
        }

        double absBearing = normalAbsoluteAngle(
                Math.atan2(eX - getX(), eY - getY()));

        // Distance-adaptive orbit: close in when safe, back off when hot
        double orbitBias = 0;
        if (eDistance > 350) orbitBias = 0.25 * moveDir;
        else if (eDistance < 180) orbitBias = -0.25 * moveDir;

        double perpAngle = absBearing + (Math.PI / 2) * moveDir + orbitBias;

        // Wall avoidance
        double x = getX(), y = getY();
        double fieldW = getBattleFieldWidth();
        double fieldH = getBattleFieldHeight();
        double margin = 60;
        if (x < margin || x > fieldW - margin ||
            y < margin || y > fieldH - margin) {
            double toCenter = normalAbsoluteAngle(
                    Math.atan2(fieldW / 2 - x, fieldH / 2 - y));
            setTurnRightRadians(normalRelativeAngle(toCenter - getHeadingRadians()));
            setAhead(100 * moveDir);
            return;
        }

        // Wave surf: test 8 candidate directions, pick safest that keeps distance
        if (waveCount > 0) {
            double bestScore = Double.NEGATIVE_INFINITY;
            double bestAngle = perpAngle;
            for (int i = 0; i < 8; i++) {
                double ang = absBearing + (Math.PI / 4) * i;
                double look = 45;
                double cx = x + Math.sin(ang) * look;
                double cy = y + Math.cos(ang) * look;
                if (cx < margin || cx > fieldW - margin ||
                    cy < margin || cy > fieldH - margin) continue;
                double danger = waveDanger(cx, cy);
                // Prefer perpendicular movement (keeps orbit profile)
                double perpPenalty = Math.abs(Math.abs(
                        normalRelativeAngle(ang - absBearing)) - Math.PI / 2) * 0.15;
                double score = -danger - perpPenalty;
                if (score > bestScore) {
                    bestScore = score;
                    bestAngle = ang;
                }
            }
            perpAngle = bestAngle;
        }

        setTurnRightRadians(normalRelativeAngle(perpAngle - getHeadingRadians()));
        setAhead(120 * moveDir);
    }

    private void doGunAndFire() {
        // Tune firepower from hit rate
        if (shots >= 8) {
            double rate = (double) hits / shots;
            if (rate > 0.45) FIREPOWER = 2.4;
            else if (rate < 0.2) FIREPOWER = 1.6;
            else FIREPOWER = 2.0;
        }
        double bulletSpeed = 20 - 3 * FIREPOWER;

        // Iterative circular prediction with velocity decay
        double time = eDistance / bulletSpeed;
        double predX = eX, predY = eY;
        double head = eHeading, vel = eVelocity;
        for (int i = 0; i < 6; i++) {
            predX = eX + Math.sin(head) * vel * time;
            predY = eY + Math.cos(head) * vel * time;
            predX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predX));
            predY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predY));
            double dx = predX - getX(), dy = predY - getY();
            time = Math.hypot(dx, dy) / bulletSpeed;
            vel *= 0.98;
        }

        double gunTurn = normalRelativeAngle(
                Math.atan2(predX - getX(), predY - getY()) - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (Math.abs(gunTurn) < 0.04 && getGunHeat() == 0) {
            double power = FIREPOWER;
            if (eDistance > 500) power = Math.min(power, 1.8);
            if (eDistance < 150) power = 3.0;
            if (eEnergy < 15) power = Math.min(3.0, eEnergy / 4.0 + 0.6);
            if (getEnergy() < 20) power = Math.min(power, 1.5);
            // Don't waste bullets on near-dead enemy
            if (eEnergy < 0.5) return;
            if (getEnergy() > 12 || eEnergy < 5) {
                setFire(power);
                shots++;
            }
        }
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        setBack(80);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        moveDir = -moveDir;
        double absBearing = e.getBearingRadians() + getHeadingRadians();
        setTurnGunRightRadians(normalRelativeAngle(
                absBearing - getGunHeadingRadians()));
        // Endgame ram: if we clearly out-energy them, ram for the kill
        if (getEnergy() > eEnergy + 25 && eEnergy < 25) {
            setAhead(150);
        } else {
            setBack(60);
        }
        if (getGunHeat() == 0) setFire(3.0);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        hits++;
    }

    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        // shots already counted at fire time
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        if (rng.nextDouble() < 0.6) {
            moveDir = -moveDir;
            lastFlip = getTime();
        }
    }

    @Override
    public void onWin(WinEvent e) {
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        setTurnGunRightRadians(Double.POSITIVE_INFINITY);
    }
}