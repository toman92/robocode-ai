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
    private long lastHitTime = -100;
    private long lastDirectionChange;
    private int orbit = 1;
    private int moveDirection = 1;
    private double strafeAngle;
    private double lastEnemyEnergy = -1;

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
        double bearing = getHeadingRadians() + e.getBearingRadians();
        Track t = tracks.computeIfAbsent(e.getName(), k -> new Track());

        double oldEnergy = t.energy;
        long elapsed = Math.max(1, getTime() - t.time);
        t.x = getX() + e.getDistance() * Math.sin(bearing);
        t.y = getY() + e.getDistance() * Math.cos(bearing);
        t.heading = e.getHeadingRadians();
        t.velocity = e.getVelocity();
        t.energy = e.getEnergy();
        t.time = getTime();
        t.seen = true;

        if (target == null) target = e.getName();

        double drop = oldEnergy - e.getEnergy();
        if (oldEnergy > 0 && drop >= 0.1 && drop <= 3.0 && elapsed <= 4) {
            orbit = -orbit;
            strafeAngle = (Math.random() - 0.5) * 0.65;
            lastEnemyEnergy = e.getEnergy();
        }

        double radarTurn = normalRelativeAngle(bearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.0);
    }

    private void selectTarget() {
        String best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Map.Entry<String, Track> entry : tracks.entrySet()) {
            Track t = entry.getValue();
            if (!t.seen || getTime() - t.time > 25) continue;
            double distance = Math.hypot(t.x - getX(), t.y - getY());
            double score = distance + Math.max(0, getEnergy() - t.energy) * 0.18;
            if (score < bestScore) {
                bestScore = score;
                best = entry.getKey();
            }
        }
        if (best != null) target = best;
    }

    private void aimAndFire() {
        Track t = target == null ? null : tracks.get(target);
        if (t == null || !t.seen || getTime() - t.time > 12) {
            setTurnGunRight(25);
            return;
        }

        double age = Math.min(8, getTime() - t.time);
        double ex = t.x + t.velocity * Math.sin(t.heading) * age;
        double ey = t.y + t.velocity * Math.cos(t.heading) * age;
        double distance = Math.hypot(ex - getX(), ey - getY());
        double power = Math.min(2.6, Math.min(getEnergy() / 7.0,
                520.0 / Math.max(150, distance)));
        power = Math.max(0.1, power);

        double bulletSpeed = 20 - 3 * power;
        double flight = distance / bulletSpeed;
        for (int i = 0; i < 5; i++) {
            ex = t.x + t.velocity * Math.sin(t.heading) * (age + flight);
            ey = t.y + t.velocity * Math.cos(t.heading) * (age + flight);
            ex = clamp(ex, 20, getBattleFieldWidth() - 20);
            ey = clamp(ey, 20, getBattleFieldHeight() - 20);
            distance = Math.hypot(ex - getX(), ey - getY());
            flight = distance / bulletSpeed;
        }

        double aim = Math.atan2(ex - getX(), ey - getY());
        setTurnGunRightRadians(normalRelativeAngle(aim - getGunHeadingRadians()));
        if (Math.abs(getGunTurnRemaining()) < 7 && getGunHeat() == 0
                && distance > 75 && getEnergy() > power + 0.2) {
            setFire(power);
        }
    }

    private void moveSafely() {
        Track t = target == null ? null : tracks.get(target);
        if (t == null || !t.seen || getTime() - t.time > 20) {
            setTurnRight(35 * orbit);
            setAhead(120 * moveDirection);
            return;
        }

        double dx = t.x - getX();
        double dy = t.y - getY();
        double distance = Math.hypot(dx, dy);
        double enemyBearing = Math.atan2(dx, dy);
        double desired = enemyBearing + orbit * (distance < 250 ? 2.2 : 1.65)
                + strafeAngle;

        if (distance > 650) desired = enemyBearing + orbit * 0.95;
        if (distance < 150) desired = enemyBearing + orbit * 2.55;

        double margin = 100;
        if (getX() < margin || getBattleFieldWidth() - getX() < margin
                || getY() < margin || getBattleFieldHeight() - getY() < margin) {
            desired = Math.atan2(getBattleFieldWidth() / 2 - getX(),
                    getBattleFieldHeight() / 2 - getY());
        }

        desired = normalRelativeAngle(desired - getHeadingRadians());
        if (getTime() - lastHitTime > 15
                && getTime() - lastDirectionChange > 18
                && Math.random() < 0.035) {
            orbit = -orbit;
            strafeAngle = (Math.random() - 0.5) * 0.8;
            lastDirectionChange = getTime();
        }

        if (Math.abs(desired) > Math.PI / 2) {
            desired = normalRelativeAngle(desired + Math.PI);
            moveDirection = -1;
        } else {
            moveDirection = 1;
        }

        setTurnRightRadians(desired);
        setAhead(160 * moveDirection);
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        lastHitTime = getTime();
        orbit = -orbit;
        moveDirection = -moveDirection;
        strafeAngle = (Math.random() - 0.5) * 0.9;
        lastDirectionChange = getTime();
        setTurnRight(45 * orbit);
        setAhead(140 * moveDirection);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        moveDirection = -moveDirection;
        strafeAngle = 0;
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