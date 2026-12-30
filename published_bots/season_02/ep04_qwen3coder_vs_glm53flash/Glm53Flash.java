package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import java.awt.Color;

/**
 * Glm53Flash — agile budget challenger (Semi-Final 2 vs Qwen3 Coder 480B)
 * Strategy: locked radar tracking, linear-lead gun, lateral dodging with
 * energy-drop detection, wall-smoothed orbiting, adaptive bullet power.
 */
public class Glm53Flash extends TelemetryRobot {

    // --- enemy state ---
    String enemyName = null;
    double enemyEnergy = 100, enemyBearing, enemyDistance, enemyX, enemyY, enemyHeading, enemyVelocity;
    long enemyTime = -100;

    // --- our state ---
    double moveDir = 1;
    double lastEnemyEnergy = 100;
    long bulletFiredTime = -100;
    double fieldW, fieldH;

    public void run() {
        setColors(Color.MAGENTA, Color.BLACK, Color.ORANGE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        fieldW = getBattleFieldWidth();
        fieldH = getBattleFieldHeight();

        // Sweep radar until first lock
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        setAhead(100 * moveDir);

        while (true) {
            // Stale target -> sweep radar again
            if (getTime() - enemyTime > 8) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            // Maintain orbit movement every few ticks
            if (getTime() % 12 == 0) {
                orbitMove();
            }
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        enemyName = e.getName();

        // --- Radar lock: point radar exactly at enemy ---
        enemyBearing = e.getBearingRadians();
        double absBearing = getHeadingRadians() + enemyBearing;
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2);

        // --- Update enemy snapshot ---
        enemyEnergy = e.getEnergy();
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyTime = getTime();
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        // --- Gun: linear lead prediction ---
        double bulletSpeed = 20 - 3 * choosePower();
        double moveTime = enemyDistance / bulletSpeed;
        double predX = enemyX + Math.sin(enemyHeading) * enemyVelocity * moveTime;
        double predY = enemyY + Math.cos(enemyHeading) * enemyVelocity * moveTime;
        // Clamp prediction inside battlefield
        predX = Math.max(30, Math.min(fieldW - 30, predX));
        predY = Math.max(30, Math.min(fieldH - 30, predY));

        double aimAngle = Math.atan2(predX - getX(), predY - getY());
        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Fire when gun is close to aligned and bullet ready
        if (Math.abs(gunTurn) < 0.12 && getGunHeat() == 0) {
            double p = choosePower();
            // Slight speed-match correction: don't waste shots at max range
            if (enemyDistance < 400 || p > 0.5) {
                setFire(p);
                bulletFiredTime = getTime();
            }
        }

        // --- Movement: orbit + dodge ---
        dodgeCheck();
        orbitMove();
    }

    /** Detect enemy energy drop -> likely fired bullet -> dodge laterally. */
    private void dodgeCheck() {
        double drop = lastEnemyEnergy - enemyEnergy;
        lastEnemyEnergy = enemyEnergy;
        if (drop > 0.1 && drop <= 3.0 && getTime() - bulletFiredTime > 2) {
            moveDir = -moveDir; // flip lateral direction to dodge
            setAhead(120 * moveDir);
            setTurnRightRadians(normalRelativeAngle(enemyBearing + Math.PI / 2) * moveDir * 0.5);
        }
    }

    /** Orbit the enemy at good range with wall smoothing. */
    private void orbitMove() {
        double dist = enemyDistance;
        // Preferred stand-off range
        double targetDist = 320;
        double toward = normalRelativeAngle(enemyBearing);
        double lateral = Math.PI / 2 * moveDir;

        // Close distance if far, back off if too close
        double rangeAdjust = 0;
        if (dist > targetDist + 80) rangeAdjust = -0.3;
        else if (dist < targetDist - 80) rangeAdjust = 0.4;

        double desired = normalRelativeAngle(toward + lateral + rangeAdjust);

        // Wall avoidance: if heading toward a wall within margin, flip turn
        double x = getX(), y = getY();
        double margin = 80;
        boolean nearWall = (x < margin || x > fieldW - margin || y < margin || y > fieldH - margin);
        if (nearWall) {
            // Steer along wall: pick angle pointing to center
            double toCenter = Math.atan2(fieldW / 2 - x, fieldH / 2 - y);
            double absHeading = getHeadingRadians();
            double wallSteer = normalRelativeAngle(toCenter - absHeading);
            if (Math.abs(wallSteer) < 1.2) desired = wallSteer;
        }

        setTurnRightRadians(normalRelativeAngle(desired));
        setAhead(Math.max(60, Math.min(200, dist / 2)) * (nearWall ? 1 : moveDir));
    }

    /** Adaptive bullet power based on distance and enemy energy. */
    private double choosePower() {
        double p;
        if (enemyDistance < 150) p = 3.0;
        else if (enemyDistance < 350) p = 2.0;
        else p = 1.2;
        // Never waste energy; kill-shot handling
        if (enemyEnergy < 0.5) p = 0.5;
        else if (enemyEnergy < p) p = Math.min(p, enemyEnergy / 0.1);
        return Math.max(0.1, Math.min(3.0, p));
    }

    public void onHitByBullet(HitByBulletEvent e) {
        // Juke: flip direction and strafe away
        moveDir = -moveDir;
        lastEnemyEnergy = enemyEnergy; // avoid double-dodge on same bullet
        setTurnRightRadians(normalRelativeAngle(Math.PI / 2 - e.getBearingRadians()));
        setAhead(150 * moveDir);
    }

    public void onHitRobot(HitRobotEvent e) {
        // Too close: back off and pivot gun toward rammer
        moveDir = -moveDir;
        setBack(120);
        setTurnGunRightRadians(normalRelativeAngle(getHeadingRadians() + e.getBearingRadians() - getGunHeadingRadians()));
    }

    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        setBack(80);
        setTurnRightRadians(normalRelativeAngle(Math.PI / 3 * moveDir));
    }

    public void onBulletHit(BulletHitEvent e) {
        // Hit confirmed; keep pressure
        lastEnemyEnergy = e.getEnergy();
    }

    public void onWin(WinEvent e) {
        // Victory spin
        for (int i = 0; i < 20; i++) {
            setTurnRight(36);
            execute();
        }
    }
}