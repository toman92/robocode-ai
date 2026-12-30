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
    private int moveDirection = 1;
    private double lastEnemyEnergy = 100;
    private long lastHitTime = -100;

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
            if (!t.seen || getTime() - t.time > 25) continue;

            double distance = Math.hypot(t.x - getX(), t.y - getY());
            double score = distance + Math.max(0, getEnergy() - t.energy) * 0.25;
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

        double age = Math.min(6, getTime() - t.time);
        double ex = t.x + t.velocity * Math.sin(t.heading) * age;
        double ey = t.y + t.velocity * Math.cos(t.heading) * age;
        double distance = Math.hypot(ex - getX(), ey - getY());

        double power = Math.min(2.4, Math.min(getEnergy() / 6.0,
                480.0 / Math.max(150, distance)));
        power = Math.max(0.1, power);

        double bulletSpeed = 20 - 3 * power;
        double flight = distance / bulletSpeed;

        for (int i = 0; i < 4; i++) {
            ex = t.x + t.velocity * Math.sin(t.heading) * (age + flight);
            ey = t.y + t.velocity * Math.cos(t.heading) * (age + flight);
            ex = clamp(ex, 24, getBattleFieldWidth() - 24);
            ey = clamp(ey, 24, getBattleFieldHeight() - 24);
            distance = Math.hypot(ex - getX(), ey - getY());
            flight = distance / bulletSpeed;
        }

        double aim = Math.atan2(ex - getX(), ey - getY());
        setTurnGunRightRadians(normalRelativeAngle(aim - getGunHeadingRadians()));

        if (Math.abs(getGunTurnRemaining()) < 8 && getGunHeat() == 0
                && distance > 90 && getEnergy() > power + 0.25) {
            setFire(power);
        }
    }

    private void moveSafely() {
        Track t = target == null ? null : tracks.get(target);
        if (t == null || !t.seen || getTime() - t.time > 20) {
            setTurnRight(35 * orbit);
            setAhead(100 * moveDirection);
            return;
        }

        double dx = t.x - getX();
        double dy = t.y - getY();
        double distance = Math.hypot(dx, dy);
        double enemyBearing = Math.atan2(dx, dy);

        // Prefer a wide, changing orbit instead of closing into short range.
        double desired = enemyBearing + orbit * (distance < 300 ? 1.9 : 1.35);
        if (distance > 700) desired = enemyBearing + orbit * 0.75;

        double margin = 105;
        double left = getX();
        double right = getBattleFieldWidth() - getX();
        double bottom = getY();
        double top = getBattleFieldHeight() - getY();

        if (left < margin || right < margin || bottom < margin || top < margin) {
            double centerBearing = Math.atan2(
                    getBattleFieldWidth() / 2 - getX(),
                    getBattleFieldHeight() / 2 - getY());
            desired = centerBearing;
        }

        desired = normalRelativeAngle(desired - getHeadingRadians());

        if (getTime() - lastHitTime > 12 && Math.random() < 0.035) {
            orbit = -orbit;
        }

        if (Math.abs(desired) > Math.PI / 2) {
            desired = normalRelativeAngle(desired + Math.PI);
            moveDirection = -1;
        } else {
            moveDirection = 1;
        }

        setTurnRightRadians(desired);
        setAhead(180 * moveDirection);
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        lastHitTime = getTime();
        orbit = -orbit;
        moveDirection = -moveDirection;
        setTurnRight(45 * orbit);
        setAhead(140 * moveDirection);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        moveDirection = -moveDirection;
        setBack(130);
        setTurnRight(65 * orbit);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        orbit = -orbit;
        moveDirection = -moveDirection;
        setBack(100);
        setTurnRight(55 * orbit);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        Track t = tracks.get(e.getName());
        if (t != null) {
            t.energy = Math.max(0, t.energy - e.getBullet().getPower() * 4);
        }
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