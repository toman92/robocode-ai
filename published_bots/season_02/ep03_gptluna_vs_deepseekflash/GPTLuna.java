package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;

public class GPTLuna extends TelemetryRobot {
    private String target;
    private double targetEnergy;
    private double targetDistance;
    private double targetHeading;
    private double targetVelocity;
    private double targetTurnRate;
    private double orbit = 1.0;
    private long lastScan = -100;
    private long dodgeUntil = -1;
    private long lastEnergyDrop = -100;
    private int scans;

    private static final double WALL_MARGIN = 50.0;

    @Override
    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setMaxVelocity(8.0);
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);

        while (true) {
            if (getTime() - lastScan > 2) {
                setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        long now = getTime();
        boolean sameTarget = e.getName().equals(target);
        double elapsed = Math.max(1.0, now - lastScan);
        double previousEnergy = targetEnergy;
        double previousHeading = targetHeading;
        double previousVelocity = targetVelocity;

        if (!sameTarget) {
            targetTurnRate = 0.0;
            scans = 0;
        }

        target = e.getName();
        targetEnergy = e.getEnergy();
        targetDistance = e.getDistance();
        targetHeading = e.getHeadingRadians();
        targetVelocity = e.getVelocity();

        if (sameTarget && scans > 0) {
            targetTurnRate = clamp(
                    normalRelativeAngle(targetHeading - previousHeading) / elapsed,
                    -Math.toRadians(10.0), Math.toRadians(10.0));

            double energyDrop = previousEnergy - targetEnergy;
            if (energyDrop >= 0.1 && energyDrop <= 3.0
                    && now - lastEnergyDrop > 8) {
                orbit = -orbit;
                dodgeUntil = now + 14;
                lastEnergyDrop = now;
            }
        }

        lastScan = now;
        scans++;

        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        double radarError = normalRelativeAngle(
                absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(2.0 * radarError
                + Math.copySign(0.06, radarError == 0.0 ? 1.0 : radarError));

        moveAroundTarget(absoluteBearing);
        aimAndFire(absoluteBearing);
    }

    private void moveAroundTarget(double absoluteBearing) {
        boolean dodging = getTime() <= dodgeUntil;
        double rangeOffset = clamp((targetDistance - 300.0) / 650.0, -0.48, 0.48);
        double angle = Math.PI / 2.0 + rangeOffset;
        if (dodging) {
            angle += 0.35;
        }

        double desiredHeading = absoluteBearing + orbit * angle;
        double lookAhead = dodging ? 160.0 : 125.0;
        double x = getX() + Math.sin(desiredHeading) * lookAhead;
        double y = getY() + Math.cos(desiredHeading) * lookAhead;
        x = clamp(x, WALL_MARGIN, getBattleFieldWidth() - WALL_MARGIN);
        y = clamp(y, WALL_MARGIN, getBattleFieldHeight() - WALL_MARGIN);

        desiredHeading = Math.atan2(x - getX(), y - getY());
        double turn = normalRelativeAngle(desiredHeading - getHeadingRadians());
        double distance = dodging ? 190.0 : 160.0;

        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = normalRelativeAngle(turn + Math.PI);
            setTurnRightRadians(turn);
            setBack(distance);
        } else {
            setTurnRightRadians(turn);
            setAhead(distance);
        }
    }

    private void aimAndFire(double absoluteBearing) {
        double power = clamp(2.9 - targetDistance / 300.0, 0.8, 2.8);
        if (getEnergy() < 18.0) {
            power = Math.min(power, 1.5);
        }
        if (targetEnergy < 4.0) {
            power = Math.min(power, 1.2);
        }

        double bulletSpeed = 20.0 - 3.0 * power;
        double enemyX = getX() + Math.sin(absoluteBearing) * targetDistance;
        double enemyY = getY() + Math.cos(absoluteBearing) * targetDistance;
        double[] predicted = { enemyX, enemyY };

        for (int i = 0; i < 7; i++) {
            double flightTime = Math.hypot(predicted[0] - getX(),
                    predicted[1] - getY()) / bulletSpeed;
            predicted = predictTarget(enemyX, enemyY, flightTime);
        }

        double aim = Math.atan2(predicted[0] - getX(), predicted[1] - getY());
        double gunTurn = normalRelativeAngle(aim - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        double allowedError = Math.atan2(18.0, Math.max(1.0, targetDistance));
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < allowedError) {
            setFire(power);
        }
    }

    private double[] predictTarget(double x, double y, double flightTime) {
        int ticks = (int) Math.min(100.0, Math.ceil(flightTime));
        double heading = targetHeading;
        double velocity = targetVelocity;
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();

        for (int i = 0; i < ticks; i++) {
            heading += targetTurnRate;
            velocity = clamp(velocity, -8.0, 8.0);
            x += Math.sin(heading) * velocity;
            y += Math.cos(heading) * velocity;

            if (x < 18.0 || x > width - 18.0) {
                x = clamp(x, 18.0, width - 18.0);
                velocity = 0.0;
                break;
            }
            if (y < 18.0 || y > height - 18.0) {
                y = clamp(y, 18.0, height - 18.0);
                velocity = 0.0;
                break;
            }
        }
        return new double[] { x, y };
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        orbit = -orbit;
        dodgeUntil = getTime() + 18;
        setTurnRightRadians(normalRelativeAngle(
                e.getBearingRadians() + Math.PI / 2.0));
        setAhead(180.0);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        dodgeUntil = getTime() + 12;
        setBack(130.0);
        setTurnRight(45.0 * orbit);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        if (e.getName().equals(target)) {
            target = null;
            lastScan = -100;
            scans = 0;
        }
    }

    @Override
    public void onWin(WinEvent e) {
        setAhead(0.0);
        setTurnRight(360.0);
    }

    private double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }
}