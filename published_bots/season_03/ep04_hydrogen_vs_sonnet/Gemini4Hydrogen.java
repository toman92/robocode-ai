package aibots;

import robocode.*;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static robocode.util.Utils.normalRelativeAngle;

public class Gemini4Hydrogen extends TelemetryRobot {

    private static final int GF_BINS = 25;
    private static final int GF_MID = (GF_BINS - 1) / 2;
    private static final double[][][] gfStats = new double[3][3][GF_BINS]; // [distSeg][velSeg][bin]

    private final List<Wave> waves = new ArrayList<>();
    private double enemyEnergy = 100.0;
    private double moveDir = 1.0;
    private long lastDirChange = 0;
    private long lastScanTime = -1;

    private static class Wave {
        double x, y, startTime, speed, absBearing, maxEscapeAngle;
        int dir, distSeg, velSeg;

        Wave(double x, double y, double startTime, double speed, double absBearing,
             int dir, double maxEscapeAngle, int distSeg, int velSeg) {
            this.x = x;
            this.y = y;
            this.startTime = startTime;
            this.speed = speed;
            this.absBearing = absBearing;
            this.dir = dir;
            this.maxEscapeAngle = maxEscapeAngle;
            this.distSeg = distSeg;
            this.velSeg = velSeg;
        }
    }

    @Override
    public void run() {
        setColors(new Color(0, 210, 255), new Color(15, 25, 45), new Color(255, 70, 110));
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        while (true) {
            if (getTime() - lastScanTime > 3) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double dist = e.getDistance();
        double ex = getX() + Math.sin(absBearing) * dist;
        double ey = getY() + Math.cos(absBearing) * dist;

        // 1. Radar Lock
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.9);

        // 2. Update GuessFactor Waves
        updateWaves(ex, ey);

        // 3. Movement: Energy-drop dodge + Wall-smoothed orbital
        double energyDrop = enemyEnergy - e.getEnergy();
        if (energyDrop > 0.09 && energyDrop <= 3.01 && getTime() - lastDirChange > 6) {
            moveDir = -moveDir;
            lastDirChange = getTime();
        } else if (getTime() - lastDirChange > 28 && Math.random() < 0.08) {
            moveDir = -moveDir;
            lastDirChange = getTime();
        }
        enemyEnergy = e.getEnergy();

        double desiredDist = 380.0;
        double distOffset = Math.max(-0.45, Math.min(0.45, (dist - desiredDist) / 500.0));
        double moveAngle = absBearing + moveDir * (Math.PI / 2.0 - distOffset);
        moveAngle = smoothWallAngle(getX(), getY(), moveAngle, moveDir);

        double turn = normalRelativeAngle(moveAngle - getHeadingRadians());
        double ahead = 120.0;
        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = normalRelativeAngle(turn + Math.PI);
            ahead = -120.0;
        }
        setTurnRightRadians(turn);
        setAhead(ahead);

        // 4. Targeting: GuessFactor + Firepower
        double firePower = chooseFirePower(dist, e.getEnergy());
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double latVel = e.getVelocity() * Math.sin(e.getHeadingRadians() - absBearing);
        int orbitDir = latVel >= 0 ? 1 : -1;

        int distSeg = dist < 220 ? 0 : (dist < 480 ? 1 : 2);
        double absLat = Math.abs(latVel);
        int velSeg = absLat < 2.5 ? 0 : (absLat < 5.5 ? 1 : 2);

        double maxEscape = Math.asin(8.0 / bulletSpeed);
        int bestBin = GF_MID;
        double bestScore = -1.0;
        for (int i = 0; i < GF_BINS; i++) {
            if (gfStats[distSeg][velSeg][i] > bestScore) {
                bestScore = gfStats[distSeg][velSeg][i];
                bestBin = i;
            }
        }

        double gf = (double) (bestBin - GF_MID) / GF_MID;
        double aimAngle = absBearing + orbitDir * gf * maxEscape;

        // Clamp aim inside battlefield
        double predX = getX() + Math.sin(aimAngle) * dist;
        double predY = getY() + Math.cos(aimAngle) * dist;
        if (predX < 18 || predX > getBattleFieldWidth() - 18 ||
            predY < 18 || predY > getBattleFieldHeight() - 18) {
            aimAngle = absBearing;
        }

        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (getEnergy() > 0.2 && getGunHeat() == 0 && Math.abs(gunTurn) < 0.15) {
            if (setFireBullet(firePower) != null) {
                waves.add(new Wave(getX(), getY(), getTime(), bulletSpeed,
                        absBearing, orbitDir, maxEscape, distSeg, velSeg));
            }
        }
    }

    private void updateWaves(double ex, double ey) {
        Iterator<Wave> it = waves.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            double traveled = (getTime() - w.startTime) * w.speed;
            double distToEnemy = Point2D.distance(w.x, w.y, ex, ey);
            if (traveled >= distToEnemy - 10) {
                double angleToEnemy = Math.atan2(ex - w.x, ey - w.y);
                double offset = normalRelativeAngle(angleToEnemy - w.absBearing);
                double gf = Math.max(-1.0, Math.min(1.0, (w.dir * offset) / w.maxEscapeAngle));
                int bin = (int) Math.round(gf * GF_MID + GF_MID);
                bin = Math.max(0, Math.min(GF_BINS - 1, bin));

                for (int i = 0; i < GF_BINS; i++) {
                    double d = i - bin;
                    gfStats[w.distSeg][w.velSeg][i] = gfStats[w.distSeg][w.velSeg][i] * 0.92 + Math.exp(-(d * d) / 4.5);
                }
                it.remove();
            }
        }
    }

    private double smoothWallAngle(double x, double y, double angle, double dir) {
        double margin = 45.0;
        double w = getBattleFieldWidth();
        double h = getBattleFieldHeight();
        for (int i = 0; i < 16; i++) {
            double nx = x + Math.sin(angle) * 130.0;
            double ny = y + Math.cos(angle) * 130.0;
            if (nx >= margin && nx <= w - margin && ny >= margin && ny <= h - margin) {
                break;
            }
            angle += dir * 0.14;
        }
        return angle;
    }

    private double chooseFirePower(double dist, double enemyHp) {
        double power = dist < 170 ? 3.0 : (dist < 380 ? 2.1 : 1.5);
        power = Math.min(power, enemyHp / 4.0 + 0.1);
        power = Math.min(power, Math.max(0.1, getEnergy() - 0.5));
        return Math.max(0.1, Math.min(3.0, power));
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        moveDir = -moveDir;
        lastDirChange = getTime();
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDir = -moveDir;
        lastDirChange = getTime();
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        enemyEnergy = Math.max(0, enemyEnergy - Rules.getBulletDamage(e.getBullet().getPower()));
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        waves.clear();
    }
}