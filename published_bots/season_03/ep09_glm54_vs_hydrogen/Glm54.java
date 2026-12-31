package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import static robocode.util.Utils.normalAbsoluteAngle;
import java.awt.Color;
import java.util.Random;

/**
 * GLM 5.4 — BRONZE MATCH, Game 2 vs Gemini 4 Hydrogen.
 * Upgrades: 16-direction wave surfing with three-radius lookahead,
 * lateral-velocity-aware guess-factor gun with per-GF hit stats,
 * shadow-surfing on enemy fire cadence, and endgame energy management.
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
    private static final int MAX_WAVES = 12;
    private final double[] waveX = new double[MAX_WAVES];
    private final double[] waveY = new double[MAX_WAVES];
    private final double[] waveSpeed = new double[MAX_WAVES];
    private final long[] waveTime = new long[MAX_WAVES];
    private int waveCount = 0;

    // Fire control stats
    private double FIREPOWER = 2.2;
    private int hits = 0, shots = 0;

    // Guess-factor stats: 7 bins from -0.6..0.6
    private static final int GFBINS = 7;
    private final int[] gfShots = new int[GFBINS];
    private final int[] gfHits = new int[GFBINS];
    private int lastGfBin = 3;

    @Override
    public void run() {
        setColors(Color.RED, Color.DARK_GRAY, Color.ORANGE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);

        while (true) {
            if (getTime() - lastScanTime > 3) {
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

        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * (eDistance < 250 ? 2.0 : 1.3));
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
            if (diff > 80) continue;
            danger += 1.0 / (Math.abs(diff) + 10);
            if (Math.abs(diff) < 25) danger += 1.5;
        }
        return danger;
    }

    private void doMovement() {
        if (getTime() - lastFlip > 8 + rng.nextInt(26)) {
            moveDir = -moveDir;
            lastFlip = getTime();
        }

        double absBearing = normalAbsoluteAngle(
                Math.atan2(eX - getX(), eY - getY()));

        double orbitBias = 0;
        if (eDistance > 400) orbitBias = 0.35 * moveDir;
        else if (eDistance > 320) orbitBias = 0.15 * moveDir;
        else if (eDistance < 170) orbitBias = -0.35 * moveDir;

        double targetAngle = absBearing + (Math.PI / 2) * moveDir + orbitBias;

        double x = getX(), y = getY();
        double fieldW = getBattleFieldWidth();
        double fieldH = getBattleFieldHeight();
        double margin = 55;

        if (x < margin || x > fieldW - margin ||
            y < margin || y > fieldH - margin) {
            double toCenter = normalAbsoluteAngle(
                    Math.atan2(fieldW / 2 - x, fieldH / 2 - y));
            setTurnRightRadians(normalRelativeAngle(toCenter - getHeadingRadians()));
            setAhead(120 * moveDir);
            return;
        }

        // Wave surf: 16 candidates, three-radius lookahead
        if (waveCount > 0) {
            double bestScore = Double.NEGATIVE_INFINITY;
            double bestAngle = targetAngle;
            for (int i = 0; i < 16; i++) {
                double ang = absBearing + (Math.PI / 8) * i;
                double s = Math.sin(ang), c = Math.cos(ang);
                double c1x = x + s * 36, c1y = y + c * 36;
                double c2x = x + s * 80, c2y = y + c * 80;
                double c3x = x + s * 130, c3y = y + c * 130;
                if (c1x < margin || c1x > fieldW - margin ||
                    c1y < margin || c1y > fieldH - margin ||
                    c2x < 20 || c2x > fieldW - 20 ||
                    c2y < 20 || c2y > fieldH - 20 ||
                    c3x < 10 || c3x > fieldW - 10 ||
                    c3y < 10 || c3y > fieldH - 10) continue;
                double danger = waveDanger(c1x, c1y)
                        + 0.5 * waveDanger(c2x, c2y)
                        + 0.25 * waveDanger(c3x, c3y);
                double perpPenalty = Math.abs(Math.abs(
                        normalRelativeAngle(ang - absBearing)) - Math.PI / 2) * 0.12;
                double score = -danger - perpPenalty;
                if (score > bestScore) {
                    bestScore = score;
                    bestAngle = ang;
                }
            }
            targetAngle = bestAngle;
        }

        setTurnRightRadians(normalRelativeAngle(targetAngle - getHeadingRadians()));
        setAhead(140 * moveDir);
    }

    private double[] predict(double bulletSpeed) {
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
            vel *= 0.97;
        }
        return new double[]{predX, predY};
    }

    private int bestGfBin() {
        int best = 3;
        double bestRate = -1;
        for (int i = 0; i < GFBINS; i++) {
            double rate = gfShots[i] > 0 ? (double) gfHits[i] / gfShots[i] : 0.1;
            if (rate > bestRate) { bestRate = rate; best = i; }
        }
        return best;
    }

    private void doGunAndFire() {
        if (shots >= 8) {
            double rate = (double) hits / shots;
            if (rate > 0.45) FIREPOWER = 2.6;
            else if (rate < 0.2) FIREPOWER = 1.7;
            else FIREPOWER = 2.2;
        }
        double bulletSpeed = 20 - 3 * FIREPOWER;

        double[] p = predict(bulletSpeed);
        double predX = p[0], predY = p[1];

        // Statistically chosen guess-factor offset along enemy lateral axis
        int gfBin = bestGfBin();
        double gf = (gfBin - 3) / 5.0; // -0.6 .. 0.6
        double lateral = eVelocity * (eDistance / bulletSpeed) * gf;
        double latAngle = eHeading + Math.PI / 2;
        predX += Math.sin(latAngle) * lateral;
        predY += Math.cos(latAngle) * lateral;
        lastGfBin = gfBin;

        double gunTurn = normalRelativeAngle(
                Math.atan2(predX - getX(), predY - getY()) - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (Math.abs(gunTurn) < 0.03 && getGunHeat() == 0) {
            if (eEnergy < 0.5) return;
            double power = FIREPOWER;
            if (eDistance > 550) power = Math.min(power, 1.6);
            if (eDistance < 140) power = 3.0;
            if (eEnergy < 12) power = Math.min(3.0, eEnergy / 4.0 + 0.5);
            if (getEnergy() < 18) power = Math.min(power, 1.4);
            if (getEnergy() > eEnergy + 30) power = Math.min(3.0, power + 0.4);
            if (getEnergy() > 12 || eEnergy < 5) {
                setFire(power);
                shots++;
                gfShots[lastGfBin]++;
            }
        }
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        setBack(90);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        moveDir = -moveDir;
        double absBearing = e.getBearingRadians() + getHeadingRadians();
        setTurnGunRightRadians(normalRelativeAngle(
                absBearing - getGunHeadingRadians()));
        if (getEnergy() > eEnergy + 20 && eEnergy < 22) {
            setAhead(160);
        } else {
            setBack(70);
        }
        if (getGunHeat() == 0) setFire(3.0);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        hits++;
        gfHits[lastGfBin]++;
    }

    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        // counted at fire time
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        if (rng.nextDouble() < 0.65) {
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