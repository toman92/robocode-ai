package aibots;

import robocode.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static robocode.util.Utils.normalRelativeAngle;

public class GPTLuna extends TelemetryRobot {
    private static final double WALL = 65.0;
    private String target;
    private long lastScan = -1000, nextReversal = 35;
    private double enemyX, enemyY, enemyHeading, enemyVelocity;
    private double enemyEnergy = 100.0, enemyDistance = Double.POSITIVE_INFINITY;
    private double enemyBearing, enemyTurnRate;
    private double oldEnemyX, oldEnemyY, oldEnemyHeading, oldEnemyEnergy = 100.0;
    private int orbit = 1;
    private final List<Wave> waves = new ArrayList<Wave>();

    private static class Wave {
        final double x, y, speed, fired;

        Wave(double x, double y, double speed, double fired) {
            this.x = x;
            this.y = y;
            this.speed = speed;
            this.fired = fired;
        }
    }

    @Override
    public void run() {
        setBodyColor(new Color(30, 20, 55));
        setGunColor(new Color(120, 80, 220));
        setRadarColor(new Color(180, 150, 255));
        setBulletColor(new Color(230, 210, 255));
        setScanColor(new Color(100, 220, 255));
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setMaxVelocity(8.0);

        while (true) {
            updateWaves();
            if (target == null || getTime() - lastScan > 4) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            if (target != null && getTime() - lastScan <= 12) {
                moveTactically();
            } else {
                setTurnRightRadians(0.45);
                setAhead(100.0 * orbit);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        long now = getTime();
        double bearing = getHeadingRadians() + e.getBearingRadians();
        double sx = getX() + Math.sin(bearing) * e.getDistance();
        double sy = getY() + Math.cos(bearing) * e.getDistance();

        boolean switching = target == null || (!target.equals(e.getName())
                && (now - lastScan > 12 || e.getDistance() < enemyDistance * 0.72));
        if (switching) {
            target = e.getName();
            oldEnemyX = sx;
            oldEnemyY = sy;
            oldEnemyHeading = e.getHeadingRadians();
            oldEnemyEnergy = e.getEnergy();
            enemyTurnRate = 0.0;
            waves.clear();
        }
        if (!target.equals(e.getName())) return;

        long elapsed = now - lastScan;
        double priorX = enemyX, priorY = enemyY;
        double priorHeading = oldEnemyHeading;
        double priorEnergy = oldEnemyEnergy;

        enemyX = sx;
        enemyY = sy;
        enemyBearing = bearing;
        enemyDistance = e.getDistance();
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();

        if (!switching && elapsed > 0) {
            enemyTurnRate = normalRelativeAngle(enemyHeading - priorHeading) / elapsed;
            enemyTurnRate = clamp(enemyTurnRate, -Math.toRadians(10), Math.toRadians(10));

            double drop = priorEnergy - e.getEnergy();
            if (drop > 0.09 && drop <= 3.01) {
                double power = clamp(drop, 0.1, 3.0);
                double fired = now - Math.max(0.0, elapsed * 0.5);
                waves.add(new Wave((priorX + sx) * 0.5, (priorY + sy) * 0.5,
                        20.0 - 3.0 * power, fired));
            }
        }

        oldEnemyX = enemyX;
        oldEnemyY = enemyY;
        oldEnemyHeading = enemyHeading;
        oldEnemyEnergy = e.getEnergy();
        enemyEnergy = e.getEnergy();
        lastScan = now;

        aimAndFire();
        double radarTurn = normalRelativeAngle(bearing - getRadarHeadingRadians());
        double extra = Math.copySign(0.04, radarTurn == 0.0 ? 1.0 : radarTurn);
        setTurnRadarRightRadians(2.0 * radarTurn + extra);
    }

    private void aimAndFire() {
        double power = enemyDistance < 150 ? 2.5
                : enemyDistance < 330 ? 2.0
                : enemyDistance < 550 ? 1.5 : 1.1;
        if (getEnergy() < 18) power = Math.min(power, 1.4);
        if (getEnergy() < 5) power = Math.min(power, 1.0);
        power = Math.min(power, Math.max(0.1, enemyEnergy));

        double speed = 20.0 - 3.0 * power;
        double time = enemyDistance / speed;
        double px = enemyX, py = enemyY;

        for (int pass = 0; pass < 7; pass++) {
            double t = Math.min(time, 40.0);
            px = enemyX;
            py = enemyY;
            double heading = enemyHeading;
            double velocity = enemyVelocity;
            int steps = (int) Math.ceil(t);

            for (int i = 0; i < steps; i++) {
                double fraction = Math.min(1.0, t - i);
                heading += enemyTurnRate * fraction;
                px += Math.sin(heading) * velocity * fraction;
                py += Math.cos(heading) * velocity * fraction;
                if (px < 20 || px > getBattleFieldWidth() - 20
                        || py < 20 || py > getBattleFieldHeight() - 20) {
                    px = clamp(px, 20, getBattleFieldWidth() - 20);
                    py = clamp(py, 20, getBattleFieldHeight() - 20);
                    velocity = 0;
                }
            }
            time = Math.hypot(px - getX(), py - getY()) / speed;
        }

        double aim = Math.atan2(px - getX(), py - getY());
        double turn = normalRelativeAngle(aim - getGunHeadingRadians());
        setTurnGunRightRadians(turn);
        double tolerance = Math.atan2(18.0, Math.max(40.0, enemyDistance));
        if (getGunHeat() == 0 && Math.abs(turn) < tolerance) setFire(power);
    }

    private void moveTactically() {
        long now = getTime();
        if (now >= nextReversal) {
            orbit = -orbit;
            nextReversal = now + 34 + (now % 29);
        }

        double left = pathDanger(-1);
        double right = pathDanger(1);
        if (left + 0.12 < right) orbit = -1;
        else if (right + 0.12 < left) orbit = 1;

        double desired = wallSmooth(enemyBearing + orbit * orbitOffset(), orbit);
        double turn = normalRelativeAngle(desired - getHeadingRadians());
        int direction = 1;
        if (Math.abs(turn) > Math.PI / 2) {
            turn = normalRelativeAngle(turn + Math.PI);
            direction = -1;
        }
        setMaxVelocity(8.0);
        setTurnRightRadians(turn);
        setAhead(140.0 * direction);
    }

    private double orbitOffset() {
        if (enemyDistance > 520) return 0.45;
        if (enemyDistance > 350) return 0.9;
        if (enemyDistance > 170) return 1.3;
        return 2.1;
    }

    private double pathDanger(int direction) {
        double x = getX(), y = getY(), heading = getHeadingRadians();
        double desired = wallSmooth(enemyBearing + direction * orbitOffset(), direction);
        double danger = 0.0;
        long now = getTime();

        for (int step = 1; step <= 22; step++) {
            double turn = clamp(normalRelativeAngle(desired - heading),
                    -Math.toRadians(4.0), Math.toRadians(4.0));
            heading += turn;
            x += Math.sin(heading) * 7.5;
            y += Math.cos(heading) * 7.5;

            if (x < WALL || x > getBattleFieldWidth() - WALL
                    || y < WALL || y > getBattleFieldHeight() - WALL) {
                danger += 0.65;
                x = clamp(x, WALL, getBattleFieldWidth() - WALL);
                y = clamp(y, WALL, getBattleFieldHeight() - WALL);
            }
            for (Wave wave : waves) {
                double gap = Math.hypot(x - wave.x, y - wave.y)
                        - (now + step - wave.fired) * wave.speed;
                double reach = wave.speed * 1.4;
                if (Math.abs(gap) < reach) {
                    double closeness = 1.0 - Math.abs(gap) / reach;
                    danger += closeness * closeness;
                }
            }

            double enemyGap = Math.hypot(x - enemyX, y - enemyY);
            if (enemyGap < 120) danger += (120 - enemyGap) / 120.0 * 0.12;
        }
        return danger;
    }

    private void updateWaves() {
        long now = getTime();
        Iterator<Wave> it = waves.iterator();
        while (it.hasNext()) {
            Wave wave = it.next();
            double gap = Math.hypot(getX() - wave.x, getY() - wave.y)
                    - (now - wave.fired) * wave.speed;
            if (gap < -wave.speed * 4) it.remove();
        }
    }

    private double wallSmooth(double angle, int direction) {
        double width = getBattleFieldWidth(), height = getBattleFieldHeight();
        for (int i = 0; i < 60; i++) {
            double x = getX() + Math.sin(angle) * 140;
            double y = getY() + Math.cos(angle) * 140;
            if (x >= WALL && x <= width - WALL && y >= WALL && y <= height - WALL) {
                return angle;
            }
            angle += direction * 0.06;
        }
        return angle;
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        setAhead(-80);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        if (target != null && target.equals(e.getName())) {
            target = null;
            waves.clear();
        }
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}