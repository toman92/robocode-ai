package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import static robocode.util.Utils.normalAbsoluteAngle;
import java.awt.Color;
import java.util.Random;

/**
 * GLM 5.4 — Semi-Final 1, Game 2 vs GPT Luna (Match Point!).
 * Upgrades: wave-based bullet dodging (surf-lite), tighter radar lock,
 * iterative circular targeting with velocity decay, smarter fire control,
 * and energy-aware closeout aggression.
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
    private double wallStick = 140;
    private final Random rng = new Random();

    // Wave dodging
    private static final int MAX_WAVES = 6;
    private final double[] waveX = new double[MAX_WAVES];
    private final double[] waveY = new double[MAX_WAVES];
    private final double[] waveSpeed = new double[MAX_WAVES];
    private final long[] waveTime = new long[MAX_WAVES];
    private int waveCount = 0;

    // Targeting
    private static final double FIREPOWER = 2.2;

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

        // Detect enemy firing (energy drop) -> register a wave to dodge
        double prevEnergy = eEnergy;
        eEnergy = e.getEnergy();
        if (prevEnergy - eEnergy > 0.05 && prevEnergy - eEnergy <= 3.01) {
            addWave();
        }

        // Radar lock
        double radarTurn = normalRelativeAngle(
                absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.4);
    }

    private void addWave() {
        int idx = waveCount % MAX_WAVES;
        waveX[idx] = eX;
        waveY[idx] = eY;
        waveSpeed[idx] = 20 - 3 * 2.0; // assume ~power 2
        waveTime[idx] = getTime();
        waveCount++;
    }

    private double waveDanger(double x, double y) {
        double danger = 0;
        for (int i = 0; i < Math.min(waveCount, MAX_WAVES); i++) {
            long age = getTime() - waveTime[i];
            if (age < 0) continue;
            double radius = waveSpeed[i] * age;
            double d = Math.hypot(x - waveX[i], y - waveY[i]);
            double diff = d - radius;
            if (diff > 60) continue; // wave already passed far
            danger += 1.0 / (Math.abs(diff) + 12);
        }
        return danger;
    }

    private void doMovement() {
        // Random orbital flips (harder to hit)
        if (getTime() - lastFlip > 10 + rng.nextInt(30)) {
            moveDir = -moveDir;
            lastFlip = getTime();
        }

        double absBearing = normalAbsoluteAngle(
                Math.atan2(eX - getX(), eY - getY()));
        double perpAngle = absBearing + (Math.PI / 2) * moveDir;

        // Wall avoidance: steer toward field center if near wall
        double x = getX(), y = getY();
        double fieldW = getBattleFieldWidth();
        double fieldH = getBattleFieldHeight();
        if (x < wallStick || x > fieldW - wallStick ||
            y < wallStick || y > fieldH - wallStick) {
            double toCenter = normalAbsoluteAngle(
                    Math.atan2(fieldW / 2 - x, fieldH / 2 - y));
            setTurnRightRadians(normalRelativeAngle(toCenter - getHeadingRadians()));
            setAhead(100 * moveDir);
            return;
        }

        // Wave dodge: compare danger of current orbit vs flipped orbit
        if (waveCount > 0) {
            double look = 40;
            double cx = x + Math.sin(perpAngle) * look;
            double cy = y + Math.cos(perpAngle) * look;
            double fx = x + Math.sin(absBearing - (Math.PI / 2) * moveDir) * look;
            double fy = y + Math.cos(absBearing - (Math.PI / 2) * moveDir) * look;
            if (waveDanger(fx, fy) < waveDanger(cx, cy) * 0.7) {
                moveDir = -moveDir;
                perpAngle = absBearing + (Math.PI / 2) * moveDir;
            }
        }

        setTurnRightRadians(normalRelativeAngle(perpAngle - getHeadingRadians()));
        setAhead(120 * moveDir);
    }

    private void doGunAndFire() {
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
            vel *= 0.98; // slight decay assumption
        }

        double gunTurn = normalRelativeAngle(
                Math.atan2(predX - getX(), predY - getY()) - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire control
        if (Math.abs(gunTurn) < 0.05 && getGunHeat() == 0) {
            double power = FIREPOWER;
            if (eDistance > 500) power = 1.8;
            if (eDistance < 150) power = 3.0;
            // Closeout: finish weak enemies hard
            if (eEnergy < 15) power = Math.min(3.0, eEnergy / 4.0 + 0.6);
            // Conserve when losing energy race
            if (getEnergy() < 20) power = Math.min(power, 1.5);
            if (getEnergy() > 12 || eEnergy < 5) {
                setFire(power);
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
        if (getGunHeat() == 0) setFire(3.0);
        setBack(60);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        // Keep pressure when hitting
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Dodge: flip direction on damage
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