package aibots;

import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;

public class ClaudeSonnet56 extends TelemetryRobot {
    private static final int SB = 47, GB = 31;
    private static final double[][][] surfStats = new double[4][3][SB];
    private static final double[] surfAll = new double[SB];
    private static final double[][][][][] gunStats = new double[4][5][3][2][GB];
    private static final double[][][] gunTimer = new double[4][5][GB];
    private static final double[][] gunAll = new double[5][GB];
    private static int fired = 0, hits = 0;

    private final ArrayList<Wave> enemyWaves = new ArrayList<Wave>();
    private final ArrayList<Wave> gunWaves = new ArrayList<Wave>();
    private final ArrayList<double[]> history = new ArrayList<double[]>();
    private final ArrayList<Bullet> myBullets = new ArrayList<Bullet>();
    private Point2D.Double me = new Point2D.Double();
    private Point2D.Double enemy;
    private Rectangle2D.Double field;
    private double enemyEnergy = 100, lastEnemyVel = 0;
    private int enemyDir = 1, orbit = 1, sinceChange = 0;

    private static class Wave {
        Point2D.Double origin;
        long time;
        double speed, angle, weight;
        int dir, d, v, a, w, c;
    }

    public void run() {
        setColors(new Color(217, 119, 87), new Color(40, 30, 30), Color.WHITE);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        field = new Rectangle2D.Double(18, 18, getBattleFieldWidth() - 36, getBattleFieldHeight() - 36);
        while (true) {
            if (getRadarTurnRemainingRadians() == 0) setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        me = new Point2D.Double(getX(), getY());
        double abs = getHeadingRadians() + e.getBearingRadians();
        setTurnRadarRightRadians(normalRelativeAngle(abs - getRadarHeadingRadians()) * 2);

        double myLat = getVelocity() * Math.sin(e.getBearingRadians());
        int latSeg = Math.min(2, (int) (Math.abs(myLat) / 3));
        history.add(0, new double[]{myLat >= 0 ? 1 : -1, abs + Math.PI, latSeg});
        if (history.size() > 5) history.remove(history.size() - 1);

        double drop = enemyEnergy - e.getEnergy();
        if (Math.abs(lastEnemyVel) > 2 && e.getVelocity() == 0
                && drop <= Math.abs(lastEnemyVel) / 2 - 1 + 0.01) drop = 0; // wall hit, not a shot
        if (drop > 0.09 && drop <= 3.01 && enemy != null && history.size() > 2) {
            double[] h = history.get(2);
            Wave w = new Wave();
            w.origin = enemy;
            w.time = getTime() - 1;
            w.speed = Rules.getBulletSpeed(drop);
            w.dir = (int) h[0];
            w.angle = h[1];
            w.v = (int) h[2];
            w.d = Math.min(3, (int) (me.distance(enemy) / 200));
            enemyWaves.add(w);
        }
        enemyEnergy = e.getEnergy();
        enemy = project(me, abs, e.getDistance());

        aim(e, abs);
        lastEnemyVel = e.getVelocity();
        move();
    }

    private void aim(ScannedRobotEvent e, double abs) {
        for (int i = gunWaves.size() - 1; i >= 0; i--) {
            Wave w = gunWaves.get(i);
            if ((getTime() - w.time) * w.speed >= w.origin.distance(enemy) - 10) {
                int bin = bin(w, enemy, GB);
                double[] s = gunStats[w.d][w.v][w.a][w.w];
                double[] t = gunTimer[w.c][w.v];
                for (int j = 0; j < GB; j++) {
                    double add = w.weight / (1 + (j - bin) * (j - bin));
                    s[j] = s[j] * (1 - 0.06 * w.weight) + add;
                    t[j] = t[j] * (1 - 0.05 * w.weight) + add;
                    gunAll[w.v][j] = gunAll[w.v][j] * (1 - 0.02 * w.weight) + add;
                }
                gunWaves.remove(i);
            }
        }

        double dist = e.getDistance();
        double power = dist < 160 ? 3 : (dist < 500 ? 1.95 : 1.5);
        if (dist < 500 && fired > 20 && hits > 0.3 * fired && getEnergy() > 30) power = Math.max(power, 2.4);
        if (getEnergy() < 25) power = Math.min(power, getEnergy() / 15);
        // just enough power to finish the enemy off
        double killPower = enemyEnergy <= 4 ? enemyEnergy / 4 : (enemyEnergy + 2) / 6;
        power = Math.min(power, killPower + 0.02);
        power = Math.max(0.1, Math.min(3, power));

        double lat = e.getVelocity() * Math.sin(e.getHeadingRadians() - abs);
        int oldDir = enemyDir;
        if (Math.abs(lat) > 0.3) enemyDir = lat > 0 ? 1 : -1;
        double change = Math.abs(e.getVelocity()) - Math.abs(lastEnemyVel);
        sinceChange = (Math.abs(change) > 0.1 || oldDir != enemyDir) ? 0 : sinceChange + 1;

        Wave w = new Wave();
        w.origin = me;
        w.time = getTime();
        w.speed = Rules.getBulletSpeed(power);
        w.angle = abs;
        w.dir = enemyDir;
        w.d = Math.min(3, (int) (dist / 200));
        w.v = Math.min(4, (int) Math.round(Math.abs(lat) / 2));
        w.a = change > 0.1 ? 2 : (change < -0.1 ? 0 : 1);
        w.c = sinceChange == 0 ? 0 : (sinceChange < 7 ? 1 : (sinceChange < 18 ? 2 : 3));
        double reach = Math.asin(8 / w.speed);
        w.w = field.contains(project(me, abs + enemyDir * reach * 0.8, dist)) ? 1 : 0;
        w.weight = 0.4;

        int best = GB / 2;
        double bestScore = 0;
        for (int j = 0; j < GB; j++) {
            double score = gunStats[w.d][w.v][w.a][w.w][j] + 0.6 * gunTimer[w.c][w.v][j] + 0.3 * gunAll[w.v][j];
            if (score > bestScore) {
                bestScore = score;
                best = j;
            }
        }
        double gf = (best - GB / 2) / (double) (GB / 2);
        double angle = enemyEnergy == 0 ? abs : abs + enemyDir * gf * reach;

        if (getGunHeat() == 0 && getEnergy() > 0.3 && Math.abs(getGunTurnRemainingRadians()) < 18 / dist) {
            Bullet b = setFireBullet(power);
            if (b != null) {
                myBullets.add(b);
                w.weight = 1.5;
                fired++;
            }
        }
        setTurnGunRightRadians(normalRelativeAngle(angle - getGunHeadingRadians()));
        gunWaves.add(w);
    }

    private void move() {
        Wave next = null, second = null;
        double soonest = Double.MAX_VALUE, later = Double.MAX_VALUE;
        for (int i = enemyWaves.size() - 1; i >= 0; i--) {
            Wave w = enemyWaves.get(i);
            double gap = w.origin.distance(me) - (getTime() - w.time) * w.speed;
            if (gap < -30) {
                enemyWaves.remove(i);
            } else if (gap > 0) {
                double eta = gap / w.speed;
                if (eta < soonest) {
                    second = next;
                    later = soonest;
                    next = w;
                    soonest = eta;
                } else if (eta < later) {
                    second = w;
                    later = eta;
                }
            }
        }

        setMaxVelocity(8);
        if (enemyEnergy == 0 && enemyWaves.isEmpty()) {
            go(angleTo(me, enemy));
            return;
        }
        if (next == null) {
            go(smooth(me, orbitAngle(enemy, me, orbit), orbit));
            return;
        }

        boolean[] shadow = shadows(next);
        boolean[] shadow2 = second == null ? null : shadows(second);
        int choice = orbit;
        double bestDanger = Double.MAX_VALUE;
        for (int dir = -1; dir <= 1; dir++) {
            Point2D.Double p = predict(next, dir);
            double danger = danger(next, p, shadow);
            if (second != null) danger += 0.4 * danger(second, p, shadow2);
            danger *= Math.max(0.6, 400 / Math.max(50, p.distance(enemy)));
            if (dir == orbit) danger *= 0.97;
            if (danger < bestDanger) {
                bestDanger = danger;
                choice = dir;
            }
        }
        if (choice != 0) orbit = choice;
        else setMaxVelocity(0);
        go(smooth(me, orbitAngle(next.origin, me, orbit), orbit));
    }

    private double danger(Wave w, Point2D.Double p, boolean[] shadow) {
        int center = bin(w, p, SB);
        double width = Math.atan(18 / Math.max(36, w.origin.distance(p))) / Math.asin(8 / w.speed);
        int half = Math.max(1, (int) Math.round(width * (SB / 2)));
        double sum = 0;
        for (int j = center - half; j <= center + half; j++) {
            int k = Math.max(0, Math.min(SB - 1, j));
            if (shadow[k]) continue;
            double gf = (k - SB / 2) / (double) (SB / 2);
            sum += surfStats[w.d][w.v][k] + 0.3 * surfAll[k] + 0.08 / (1 + 30 * gf * gf);
        }
        return sum / (2 * half + 1);
    }

    // bins of an enemy wave that our own flying bullets will block
    private boolean[] shadows(Wave w) {
        boolean[] s = new boolean[SB];
        for (int i = myBullets.size() - 1; i >= 0; i--) {
            Bullet b = myBullets.get(i);
            if (!b.isActive()) {
                myBullets.remove(i);
                continue;
            }
            Point2D.Double q = new Point2D.Double(b.getX(), b.getY());
            if (q.distance(w.origin) <= (getTime() - w.time) * w.speed) continue;
            for (int t = 1; t < 60; t++) {
                q = project(q, b.getHeadingRadians(), b.getVelocity());
                if (!field.contains(q)) break;
                if (q.distance(w.origin) <= (getTime() + t - w.time) * w.speed) {
                    s[bin(w, q, SB)] = true;
                    break;
                }
            }
        }
        return s;
    }

    private Point2D.Double predict(Wave w, int dir) {
        Point2D.Double p = new Point2D.Double(me.x, me.y);
        double heading = getHeadingRadians(), vel = getVelocity();
        int side = dir == 0 ? orbit : dir;
        for (int t = 1; t < 90; t++) {
            double turn = normalRelativeAngle(smooth(p, orbitAngle(w.origin, p, side), side) - heading);
            int sign = 1;
            if (Math.abs(turn) > Math.PI / 2) {
                turn = normalRelativeAngle(turn + Math.PI);
                sign = -1;
            }
            double maxTurn = Math.toRadians(10 - 0.75 * Math.abs(vel));
            heading += Math.max(-maxTurn, Math.min(maxTurn, turn));
            if (dir == 0) vel = Math.signum(vel) * Math.max(0, Math.abs(vel) - 2);
            else vel += vel * sign < 0 ? 2 * sign : sign;
            vel = Math.max(-8, Math.min(8, vel));
            p = project(p, heading, vel);
            if (p.distance(w.origin) < (getTime() + t - w.time) * w.speed) break;
        }
        return p;
    }

    private double orbitAngle(Point2D.Double center, Point2D.Double p, int dir) {
        double dist = center.distance(p);
        double offset = Math.PI / 2 + (dist > 500 ? 0.3 : (dist < 350 ? -0.4 : 0.05));
        return angleTo(center, p) + dir * offset;
    }

    private double smooth(Point2D.Double p, double angle, int dir) {
        for (int i = 0; i < 125 && !field.contains(project(p, angle, 150)); i++) angle += dir * 0.05;
        return angle;
    }

    private void go(double angle) {
        double turn = normalRelativeAngle(angle - getHeadingRadians());
        if (Math.abs(turn) > Math.PI / 2) {
            turn = normalRelativeAngle(turn + Math.PI);
            setBack(100);
        } else {
            setAhead(100);
        }
        setTurnRightRadians(turn);
    }

    private void learnBullet(Bullet b) {
        Point2D.Double p = new Point2D.Double(b.getX(), b.getY());
        for (int i = 0; i < enemyWaves.size(); i++) {
            Wave w = enemyWaves.get(i);
            double traveled = (getTime() - w.time) * w.speed;
            if (Math.abs(traveled - w.origin.distance(p)) < 50 && Math.abs(w.speed - b.getVelocity()) < 0.3) {
                int bin = bin(w, p, SB);
                for (int j = 0; j < SB; j++) {
                    double add = 1.0 / (1 + (j - bin) * (j - bin) / 2.0);
                    surfStats[w.d][w.v][j] = surfStats[w.d][w.v][j] * 0.8 + add;
                    surfAll[j] = surfAll[j] * 0.85 + add;
                }
                enemyWaves.remove(i);
                return;
            }
        }
    }

    public void onHitByBullet(HitByBulletEvent e) {
        enemyEnergy += Rules.getBulletHitBonus(e.getPower());
        learnBullet(e.getBullet());
    }

    public void onBulletHitBullet(BulletHitBulletEvent e) {
        learnBullet(e.getHitBullet());
    }

    public void onBulletHit(BulletHitEvent e) {
        enemyEnergy = e.getEnergy();
        hits++;
    }

    public void onHitRobot(HitRobotEvent e) {
        enemyEnergy = e.getEnergy();
        orbit = -orbit;
    }

    private static int bin(Wave w, Point2D.Double p, int bins) {
        double offset = normalRelativeAngle(angleTo(w.origin, p) - w.angle);
        double gf = Math.max(-1, Math.min(1, offset / Math.asin(8 / w.speed))) * w.dir;
        return (int) Math.round((gf + 1) * (bins / 2));
    }

    private static double angleTo(Point2D.Double a, Point2D.Double b) {
        return Math.atan2(b.x - a.x, b.y - a.y);
    }

    private static Point2D.Double project(Point2D.Double p, double angle, double len) {
        return new Point2D.Double(p.x + Math.sin(angle) * len, p.y + Math.cos(angle) * len);
    }
}