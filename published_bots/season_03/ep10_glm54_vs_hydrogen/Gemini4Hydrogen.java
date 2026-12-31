package aibots;

import robocode.*;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static robocode.util.Utils.normalRelativeAngle;

public class Gemini4Hydrogen extends TelemetryRobot {

    private static final int GF_BINS = 31;
    private static final int GF_MID = (GF_BINS - 1) / 2;

    private static final double[][][][] gfStats = new double[3][4][3][GF_BINS];
    private static final double[] gfGeneral = new double[GF_BINS];
    private static final double[][] surfStats = new double[3][GF_BINS];

    private final List<Wave> gunWaves = new ArrayList<>();
    private final List<EnemyWave> enemyWaves = new ArrayList<>();

    private double enemyEnergy = 100.0;
    private double prevEnemyLatVel = 0.0;
    private double prevEnemyX, prevEnemyY;
    private boolean hasEnemyPos = false;
    private long lastScanTime = -1;
    private int orbitPref = 1;

    private static class Wave {
        double x, y, startTime, speed, absBearing, maxEscape;
        int dir, distSeg, velSeg, accelSeg;

        Wave(double x, double y, double startTime, double speed, double absBearing,
             int dir, double maxEscape, int distSeg, int velSeg, int accelSeg) {
            this.x = x; this.y = y; this.startTime = startTime; this.speed = speed;
            this.absBearing = absBearing; this.dir = dir; this.maxEscape = maxEscape;
            this.distSeg = distSeg; this.velSeg = velSeg; this.accelSeg = accelSeg;
        }
    }

    private static class EnemyWave {
        double x, y, startTime, speed, absBearing, maxEscape;
        int dir, distSeg;

        EnemyWave(double x, double y, double startTime, double speed, double absBearing,
                  int dir, double maxEscape, int distSeg) {
            this.x = x; this.y = y; this.startTime = startTime; this.speed = speed;
            this.absBearing = absBearing; this.dir = dir; this.maxEscape = maxEscape;
            this.distSeg = distSeg;
        }

        double distanceTraveled(long time) {
            return (time - startTime) * speed;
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

        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.95);

        double energyDrop = enemyEnergy - e.getEnergy();
        if (hasEnemyPos && energyDrop > 0.09 && energyDrop <= 3.01) {
            double eSpeed = 20.0 - 3.0 * energyDrop;
            double eBearing = Math.atan2(getX() - prevEnemyX, getY() - prevEnemyY);
            double myLatVel = getVelocity() * Math.sin(getHeadingRadians() - eBearing);
            int surfDir = myLatVel >= 0 ? 1 : -1;
            int dSeg = dist < 240 ? 0 : (dist < 480 ? 1 : 2);
            enemyWaves.add(new EnemyWave(prevEnemyX, prevEnemyY, getTime() - 1,
                    eSpeed, eBearing, surfDir, Math.asin(8.0 / eSpeed), dSeg));
        }
        enemyEnergy = e.getEnergy();
        prevEnemyX = ex;
        prevEnemyY = ey;
        hasEnemyPos = true;

        updateGunWaves(ex, ey);
        updateEnemyWaves();
        doWaveSurfing(absBearing, dist);

        double firePower = chooseFirePower(dist, e.getEnergy());
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double latVel = e.getVelocity() * Math.sin(e.getHeadingRadians() - absBearing);
        int orbitDir = latVel >= 0 ? 1 : -1;

        int distSeg = dist < 220 ? 0 : (dist < 460 ? 1 : 2);
        double absLat = Math.abs(latVel);
        int velSeg = absLat < 1.5 ? 0 : (absLat < 4.0 ? 1 : (absLat < 6.5 ? 2 : 3));
        double accel = absLat - Math.abs(prevEnemyLatVel);
        int accelSeg = accel < -0.5 ? 0 : (accel > 0.5 ? 2 : 1);
        prevEnemyLatVel = latVel;

        double maxEscape = Math.asin(8.0 / bulletSpeed);
        double[] bins = gfStats[distSeg][velSeg][accelSeg];
        int bestBin = GF_MID;
        double bestScore = 0.0;
        for (int i = 0; i < GF_BINS; i++) {
            double score = bins[i] * 0.72 + gfGeneral[i] * 0.28;
            if (score > bestScore) {
                bestScore = score;
                bestBin = i;
            }
        }

        double aimAngle;
        if (bestScore > 0.20) {
            double gf = (double) (bestBin - GF_MID) / GF_MID;
            aimAngle = absBearing + orbitDir * gf * maxEscape;
        } else {
            aimAngle = absBearing + Math.asin(Math.max(-1.0, Math.min(1.0, latVel / bulletSpeed)));
        }

        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (getEnergy() > 0.2 && getGunHeat() == 0 && Math.abs(gunTurn) < 0.11) {
            if (setFireBullet(firePower) != null) {
                gunWaves.add(new Wave(getX(), getY(), getTime(), bulletSpeed,
                        absBearing, orbitDir, maxEscape, distSeg, velSeg, accelSeg));
            }
        }
    }

    private void doWaveSurfing(double absBearing, double dist) {
        EnemyWave surfWave = getClosestEnemyWave();
        int bestDir = orbitPref;
        if (surfWave != null) {
            double dangerFwd = checkDanger(surfWave, 1);
            double dangerRev = checkDanger(surfWave, -1);
            if (Math.abs(dangerFwd - dangerRev) > 0.015) {
                bestDir = dangerFwd <= dangerRev ? 1 : -1;
            } else if (getTime() % 23 == 0) {
                orbitPref = -orbitPref;
                bestDir = orbitPref;
            }
        } else if (getTime() % 29 == 0) {
            orbitPref = -orbitPref;
            bestDir = orbitPref;
        }

        double desiredDist = 410.0;
        double distOffset = Math.max(-0.42, Math.min(0.42, (dist - desiredDist) / 500.0));
        double moveAngle = absBearing + bestDir * (Math.PI / 2.0 - distOffset);
        moveAngle = smoothWallAngle(getX(), getY(), moveAngle, bestDir);

        double turn = normalRelativeAngle(moveAngle - getHeadingRadians());
        double ahead = 120.0;
        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = normalRelativeAngle(turn + Math.PI);
            ahead = -120.0;
        }
        setTurnRightRadians(turn);
        setAhead(ahead);
    }

    private EnemyWave getClosestEnemyWave() {
        EnemyWave closest = null;
        double minDist = Double.POSITIVE_INFINITY;
        for (EnemyWave w : enemyWaves) {
            double d = Point2D.distance(getX(), getY(), w.x, w.y) - w.distanceTraveled(getTime());
            if (d > w.speed && d < minDist) {
                minDist = d;
                closest = w;
            }
        }
        return closest;
    }

    private double checkDanger(EnemyWave w, int dir) {
        double px = getX(), py = getY(), pHeading = getHeadingRadians(), pVel = getVelocity();
        long t = getTime();
        double bfW = getBattleFieldWidth(), bfH = getBattleFieldHeight();
        for (int step = 0; step < 60; step++) {
            t++;
            double bearingFromWave = Math.atan2(px - w.x, py - w.y);
            double moveAngle = smoothWallAngle(px, py, bearingFromWave + dir * (Math.PI / 2.0), dir);
            double turn = normalRelativeAngle(moveAngle - pHeading);
            double targetVel = 8.0;
            if (Math.abs(turn) > Math.PI / 2.0) {
                turn = normalRelativeAngle(turn + Math.PI);
                targetVel = -8.0;
            }
            double maxTurn = Math.toRadians(10.0 - 0.75 * Math.abs(pVel));
            pHeading += Math.max(-maxTurn, Math.min(maxTurn, turn));
            pVel = targetVel > pVel ? Math.min(targetVel, pVel + 1.0) : Math.max(targetVel, pVel - 2.0);
            px += Math.sin(pHeading) * pVel;
            py += Math.cos(pHeading) * pVel;

            if (w.distanceTraveled(t) >= Point2D.distance(px, py, w.x, w.y) - 12) {
                double offset = normalRelativeAngle(Math.atan2(px - w.x, py - w.y) - w.absBearing);
                double gf = Math.max(-1.0, Math.min(1.0, (w.dir * offset) / w.maxEscape));
                int bin = Math.max(0, Math.min(GF_BINS - 1, (int) Math.round(gf * GF_MID + GF_MID)));
                double wallPen = (px < 36 || px > bfW - 36 || py < 36 || py > bfH - 36) ? 0.25 : 0.0;
                return surfStats[w.distSeg][bin] + (bin == GF_MID ? 0.15 : 0.0) + wallPen;
            }
        }
        return 0.0;
    }

    private void updateGunWaves(double ex, double ey) {
        Iterator<Wave> it = gunWaves.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            if ((getTime() - w.startTime) * w.speed >= Point2D.distance(w.x, w.y, ex, ey) - 10) {
                double offset = normalRelativeAngle(Math.atan2(ex - w.x, ey - w.y) - w.absBearing);
                double gf = Math.max(-1.0, Math.min(1.0, (w.dir * offset) / w.maxEscape));
                int bin = Math.max(0, Math.min(GF_BINS - 1, (int) Math.round(gf * GF_MID + GF_MID)));
                double[] bins = gfStats[w.distSeg][w.velSeg][w.accelSeg];
                for (int i = 0; i < GF_BINS; i++) {
                    double d = i - bin;
                    double weight = Math.exp(-(d * d) / 4.0);
                    bins[i] = bins[i] * 0.88 + weight;
                    gfGeneral[i] = gfGeneral[i] * 0.90 + weight;
                }
                it.remove();
            }
        }
    }

    private void updateEnemyWaves() {
        Iterator<EnemyWave> it = enemyWaves.iterator();
        while (it.hasNext()) {
            EnemyWave w = it.next();
            if (w.distanceTraveled(getTime()) > Point2D.distance(getX(), getY(), w.x, w.y) + 40) {
                it.remove();
            }
        }
    }

    private double smoothWallAngle(double x, double y, double angle, double dir) {
        double margin = 42.0, w = getBattleFieldWidth(), h = getBattleFieldHeight();
        for (int i = 0; i < 18; i++) {
            double nx = x + Math.sin(angle) * 125.0;
            double ny = y + Math.cos(angle) * 125.0;
            if (nx >= margin && nx <= w - margin && ny >= margin && ny <= h - margin) break;
            angle += dir * 0.15;
        }
        return angle;
    }

    private double chooseFirePower(double dist, double enemyHp) {
        double power = dist < 170 ? 3.0 : (dist < 400 ? 2.1 : 1.4);
        if (getEnergy() < 20.0) power = Math.min(power, 1.0);
        power = Math.min(power, enemyHp / 4.0 + 0.1);
        power = Math.min(power, Math.max(0.1, getEnergy() - 0.5));
        return Math.max(0.1, Math.min(3.0, power));
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        enemyEnergy += 3.0 * e.getPower();
        Bullet b = e.getBullet();
        EnemyWave hitWave = null;
        double minDiff = Double.POSITIVE_INFINITY;
        for (EnemyWave w : enemyWaves) {
            double diff = Math.abs(w.distanceTraveled(getTime()) - Point2D.distance(getX(), getY(), w.x, w.y));
            if (diff < 50 && Math.abs(w.speed - Rules.getBulletSpeed(b.getPower())) < 0.5 && diff < minDiff) {
                minDiff = diff;
                hitWave = w;
            }
        }
        if (hitWave != null) {
            double offset = normalRelativeAngle(Math.atan2(getX() - hitWave.x, getY() - hitWave.y) - hitWave.absBearing);
            double gf = Math.max(-1.0, Math.min(1.0, (hitWave.dir * offset) / hitWave.maxEscape));
            int bin = Math.max(0, Math.min(GF_BINS - 1, (int) Math.round(gf * GF_MID + GF_MID)));
            for (int i = 0; i < GF_BINS; i++) {
                double d = i - bin;
                surfStats[hitWave.distSeg][i] = surfStats[hitWave.distSeg][i] * 0.85 + Math.exp(-(d * d) / 5.0);
            }
            enemyWaves.remove(hitWave);
        }
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        enemyEnergy = Math.max(0, enemyEnergy - Rules.getBulletDamage(e.getBullet().getPower()));
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbitPref = -orbitPref;
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        gunWaves.clear();
        enemyWaves.clear();
    }
}