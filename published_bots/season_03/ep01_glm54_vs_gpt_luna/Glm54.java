package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import static robocode.util.Utils.normalAbsoluteAngle;
import java.awt.Color;

/**
 * GLM 5.4 — Semi-Final 1 vs GPT Luna.
 * Strategy: perfect radar lock, circular targeting with iterative prediction,
 * and perpendicular "surf-lite" movement with random orbital flips.
 */
public class Glm54 extends TelemetryRobot {

    // Enemy state
    private double eX, eY, eHeading, eVelocity, eDistance, eBearing;
    private double eEnergy = 100;
    private long lastScanTime = -1;
    private boolean scanned = false;

    // Movement
    private int moveDir = 1;
    private long lastFlip = 0;
    private double wallStick = 120;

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
        eBearing = e.getBearingRadians();
        eDistance = e.getDistance();
        eX = getX() + Math.sin(absBearing) * eDistance;
        eY = getY() + Math.cos(absBearing) * eDistance;
        eHeading = e.getHeadingRadians();
        eVelocity = e.getVelocity();
        eEnergy = e.getEnergy();

        // Radar lock: narrow sweep that keeps target
        double radarTurn = normalRelativeAngle(
                absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.6);
    }

    private void doMovement() {
        // Random orbital direction flips (harder to hit)
        if (getTime() - lastFlip > 12 + Math.random() * 30) {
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
            perpAngle = normalRelativeAngle(
                    toCenter - getHeadingRadians()) > 0
                    ? toCenter : toCenter;
            setTurnRightRadians(normalRelativeAngle(toCenter - getHeadingRadians()));
            setAhead(100 * moveDir);
            return;
        }

        setTurnRightRadians(normalRelativeAngle(perpAngle - getHeadingRadians()));
        setAhead(120 * moveDir);
    }

    private void doGunAndFire() {
        double bulletSpeed = 20 - 3 * FIREPOWER;

        // Iterative circular prediction
        double time = eDistance / bulletSpeed;
        double predX = eX, predY = eY;
        double head = eHeading, vel = eVelocity;
        for (int i = 0; i < 6; i++) {
            predX = eX + Math.sin(head) * vel * time;
            predY = eY + Math.cos(head) * vel * time;
            // clamp to field
            predX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predX));
            predY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predY));
            double dx = predX - getX(), dy = predY - getY();
            time = Math.hypot(dx, dy) / bulletSpeed;
        }

        double gunTurn = normalRelativeAngle(
                Math.atan2(predX - getX(), predY - getY()) - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire control
        if (Math.abs(gunTurn) < 0.06 && getGunHeat() == 0) {
            double power = FIREPOWER;
            if (eDistance > 500) power = 1.8;
            if (eDistance < 150) power = 3.0;
            if (eEnergy < 12) power = Math.min(3.0, eEnergy / 4.0 + 0.5);
            if (getEnergy() > 15 || eEnergy < 5) {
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
        // Small dodge: flip direction on damage
        if (Math.random() < 0.6) {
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