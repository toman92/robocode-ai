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
    private double targetAcceleration;
    private double orbit = 1.0;
    private long lastScan = -100;
    private long dodgeUntil = -1;
    private int scans;

    private static final double WALL_MARGIN = 45.0;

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
        double elapsed = Math.max(1.0, now - lastScan);
        double previousEnergy = targetEnergy;
        double previousHeading = targetHeading;
        double previousVelocity = targetVelocity;

        target = e.getName();
        targetEnergy = e.getEnergy();
        targetDistance = e.getDistance();
        targetHeading = e.getHeadingRadians();
        targetVelocity = e.getVelocity();

        if (scans > 0 && e.getName().equals(target)) {
            targetTurnRate = normalRelativeAngle(targetHeading - previousHeading)
                    / elapsed;
            targetAcceleration = clamp(
                    (targetVelocity - previousVelocity) / elapsed, -2.0, 1.0);

            double energyDrop = previousEnergy - targetEnergy;
            if (energyDrop >= 0.1 && energyDrop <= 3.0) {
                orbit = -orbit;
                dodgeUntil = now + 18;
            }
        } else {
            targetTurnRate = 0.0;
            targetAcceleration = 0.0;
        }

        lastScan = now;
        scans++;

        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        double radarError = normalRelativeAngle(
                absoluteBearing - getRadarHeadingRadians());
        double radarExtra = Math.copySign(0.04, radarError == 0.0 ? 1.0 : radarError);
        setTurnRadarRightRadians(2.0 * radarError + radarExtra);

        moveAroundTarget(absoluteBearing);
        aimAndFire(absoluteBearing);
    }

    private void moveAroundTarget(double absoluteBearing) {
        boolean dodging = getTime() <= dodgeUntil;
        double rangeOffset = clamp((targetDistance - 320.0) / 500.0, -0.45, 0.45);
        double angle = Math.PI / 2.0 + rangeOffset;
        if (dodging) {
            angle += 0.28;
        }

        double desiredHeading = absoluteBearing + orbit * angle;
        double lookAhead = dodging ? 150.0 : 110.0;
        double x = getX() + Math.sin(desiredHeading) * lookAhead;
        double y = getY() + Math.cos(desiredHeading) * lookAhead;
        x = clamp(x, WALL_MARGIN, getBattleFieldWidth() - WALL_MARGIN);
        y = clamp(y, WALL_MARGIN, getBattleFieldHeight() - WALL_MARGIN);

        desiredHeading = Math.atan2(x - getX(), y - getY());
        double turn = normalRelativeAngle(desiredHeading - getHeadingRadians());
        double distance = dodging ? 180.0 : 140.0;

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
        double power = clamp(2.7 - targetDistance / 280.0, 0.7, 2.7);
        if (getEnergy() < 18.0) {
            power = Math.min(power, 1.5);
        }
        if (targetEnergy < 5.0) {
            power = Math.min(power, 1.2);
        }

        double bulletSpeed = 20.0 - 3.0 * power;
        double enemyX = getX() + Math.sin(absoluteBearing) * targetDistance;
        double enemyY = getY() + Math.cos(absoluteBearing) * targetDistance;
        double predictedX = enemyX;
        double predictedY = enemyY;

        for (int i = 0; i < 8; i++) {
            double flightTime = Math.hypot(predictedX - getX(),
                    predictedY - getY()) / bulletSpeed;
            double[] predicted = predictTarget(enemyX, enemyY, flightTime);
            predictedX = predicted[0];
            predictedY = predicted[1];
        }

        double aim = Math.atan2(predictedX - getX(), predictedY - getY());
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
            velocity = clamp(velocity + targetAcceleration, -8.0, 8.0);
            x += Math.sin(heading) * velocity;
            y += Math.cos(heading) * velocity;

            if (x < 18.0 || x > width - 18.0) {
                x = clamp(x, 18.0, width - 18.0);
                velocity = 0.0;
            }
            if (y < 18.0 || y > height - 18.0) {
                y = clamp(y, 18.0, height - 18.0);
                velocity = 0.0;
            }
        }
        return new double[] { x, y };
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        orbit = -orbit;
        dodgeUntil = getTime() + 20;
        setTurnRightRadians(normalRelativeAngle(
                e.getBearingRadians() + Math.PI / 2.0));
        setAhead(180.0);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        dodgeUntil = getTime() + 10;
        setBack(120.0);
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