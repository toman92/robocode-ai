package aibots;

import robocode.*;
import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import static robocode.util.Utils.normalRelativeAngle;

public class GPTLuna extends TelemetryRobot {
    private static class Track {
        double x, y, heading, velocity, energy;
        long time;
        boolean seen;
    }

    private final Map<String, Track> tracks = new HashMap<>();
    private String target;
    private long lastScan;
    private int orbit = 1;
    private double wallMargin = 100;

    @Override
    public void run() {
        setBodyColor(new Color(30, 35, 55));
        setGunColor(new Color(80, 210, 255));
        setRadarColor(new Color(255, 210, 60));
        setBulletColor(new Color(255, 90, 80));
        setScanColor(new Color(120, 255, 160));

        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        while (true) {
            selectTarget();
            moveSafely();
            aimAndFire();
            if (getTime() - lastScan > 3) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScan = getTime();
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        Track t = tracks.computeIfAbsent(e.getName(), k -> new Track());
        t.x = getX() + e.getDistance() * Math.sin(absBearing);
        t.y = getY() + e.getDistance() * Math.cos(absBearing);
        t.heading = e.getHeadingRadians();
        t.velocity = e.getVelocity();
        t.energy = e.getEnergy();
        t.time = getTime();
        t.seen = true;

        if (target == null || target.equals(e.getName())) {
            target = e.getName();
        }
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.0);
    }

    private void selectTarget() {
        String best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Map.Entry<String, Track> entry : tracks.entrySet()) {
            Track t = entry.getValue();
            if (!t.seen || getTime() - t.time > 30) continue;
            double d = Math.hypot(t.x - getX(), t.y - getY());
            double score = d + Math.max(0, getEnergy() - t.energy) * 0.4;
            if (score < bestScore) {
                bestScore = score;
                best = entry.getKey();
            }
        }
        if (best != null) target = best;
    }

    private void aimAndFire() {
        Track t = target == null ? null : tracks.get(target);
        if (t == null || !t.seen) {
            setTurnGunRight(25);
            return;
        }

        double age = Math.min(8, getTime() - t.time);
        double ex = t.x + t.velocity * Math.sin(t.heading) * age;
        double ey = t.y + t.velocity * Math.cos(t.heading) * age;
        double distance = Math.hypot(ex - getX(), ey - getY());
        double power = Math.min(3.0, Math.min(getEnergy() / 5.0, 500.0 / Math.max(120, distance)));
        power = Math.max(0.1, power);

        double bulletSpeed = 20 - 3 * power;
        double flight = Math.min(40, distance / bulletSpeed);
        for (int i = 0; i < 3; i++) {
            ex = t.x + t.velocity * Math.sin(t.heading) * (age + flight);
            ey = t.y + t.velocity * Math.cos(t.heading) * (age + flight);
            ex = clamp(ex, 18, getBattleFieldWidth() - 18);
            ey = clamp(ey, 18, getBattleFieldHeight() - 18);
            distance = Math.hypot(ex - getX(), ey - getY());
            flight = distance / bulletSpeed;
        }

        double aim = Math.atan2(ex - getX(), ey - getY());
        setTurnGunRightRadians(normalRelativeAngle(aim - getGunHeadingRadians()));
        if (Math.abs(getGunTurnRemaining()) < 10 && getGunHeat() == 0
                && distance > 70 && getEnergy() > power + 0.15) {
            setFire(power);
        }
    }

    private void moveSafely() {
        Track t = target == null ? null : tracks.get(target);
        if (t == null || !t.seen) {
            setAhead(100);
            setTurnRight(45);
            return;
        }

        double dx = t.x - getX();
        double dy = t.y - getY();
        double distance = Math.hypot(dx, dy);
        double bearing = Math.atan2(dx, dy);
        double desired = bearing + orbit * Math.PI / 2;
        if (distance < 220) desired += Math.PI;
        if (distance > 650) desired -= Math.PI / 5;

        double wallX = Math.min(getX(), getBattleFieldWidth() - getX());
        double wallY = Math.min(getY(), getBattleFieldHeight() - getY());
        if (wallX < wallMargin || wallY < wallMargin) {
            double centerBearing = Math.atan2(getBattleFieldWidth() / 2 - getX(),
                                              getBattleFieldHeight() / 2 - getY());
            desired = normalRelativeAngle(centerBearing - getHeadingRadians());
        } else {
            desired = normalRelativeAngle(desired - getHeadingRadians());
        }

        if (Math.random() < 0.015) orbit = -orbit;
        if (Math.abs(desired) > Math.PI / 2) {
            desired = normalRelativeAngle(desired + Math.PI);
            setBack(140);
        } else {
            setAhead(140);
        }
        setTurnRightRadians(desired);
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        orbit = -orbit;
        setTurnRight(35 * orbit);
        setAhead(100);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        setBack(120);
        setTurnRight(70 * orbit);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        Track t = tracks.get(e.getName());
        if (t != null) t.seen = false;
        if (e.getName().equals(target)) target = null;
    }

    private double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }
}