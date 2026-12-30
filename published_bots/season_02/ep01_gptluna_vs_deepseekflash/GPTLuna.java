package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;

public class GPTLuna extends TelemetryRobot {
    private String target;
    private double targetEnergy;
    private double targetDistance;
    private double targetBearing;
    private double targetHeading;
    private double targetVelocity;
    private double orbit = 1.0;
    private long lastScan = -100;
    private int scans;
    private static final double WALL_MARGIN = 40.0;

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
        target = e.getName();
        targetEnergy = e.getEnergy();
        targetDistance = e.getDistance();
        targetBearing = e.getBearingRadians();
        targetHeading = e.getHeadingRadians();
        targetVelocity = e.getVelocity();
        lastScan = getTime();
        scans++;

        double absoluteBearing = getHeadingRadians() + targetBearing;
        double radarError = normalRelativeAngle(
                absoluteBearing - getRadarHeadingRadians());
        if (Math.abs(radarError) < 0.01) {
            radarError = Math.copySign(0.01, radarError == 0.0 ? 1.0 : radarError);
        }
        setTurnRadarRightRadians(2.0 * radarError);

        moveAroundTarget(absoluteBearing);
        aimAndFire(absoluteBearing);
    }

    private void moveAroundTarget(double absoluteBearing) {
        double rangeCorrection = clamp((350.0 - targetDistance) / 500.0,
                -0.45, 0.45);
        double desiredHeading = absoluteBearing
                + orbit * (Math.PI / 2.0 + rangeCorrection);

        double x = getX() + Math.sin(desiredHeading) * 110.0;
        double y = getY() + Math.cos(desiredHeading) * 110.0;
        x = clamp(x, WALL_MARGIN, getBattleFieldWidth() - WALL_MARGIN);
        y = clamp(y, WALL_MARGIN, getBattleFieldHeight() - WALL_MARGIN);

        desiredHeading = Math.atan2(x - getX(), y - getY());
        driveToHeading(desiredHeading, 140.0);
    }

    private void driveToHeading(double heading, double distance) {
        double turn = normalRelativeAngle(heading - getHeadingRadians());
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
        double power = clamp(2.8 - targetDistance / 260.0, 0.8, 2.8);
        if (getEnergy() < 15.0) {
            power = Math.min(power, 1.4);
        }
        if (targetEnergy < 4.0) {
            power = Math.min(power, 1.2);
        }

        double bulletSpeed = 20.0 - 3.0 * power;
        double x = getX() + Math.sin(absoluteBearing) * targetDistance;
        double y = getY() + Math.cos(absoluteBearing) * targetDistance;
        double predictedX = x;
        double predictedY = y;
        double flightTime = 0.0;

        for (int i = 0; i < 8; i++) {
            flightTime = Math.hypot(predictedX - getX(), predictedY - getY())
                    / bulletSpeed;
            predictedX = x + Math.sin(targetHeading) * targetVelocity * flightTime;
            predictedY = y + Math.cos(targetHeading) * targetVelocity * flightTime;
            predictedX = clamp(predictedX, 18.0, getBattleFieldWidth() - 18.0);
            predictedY = clamp(predictedY, 18.0, getBattleFieldHeight() - 18.0);
        }

        double aim = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(aim - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < 0.16) {
            setFire(power);
        }
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        orbit = -orbit;
        setTurnRightRadians(normalRelativeAngle(
                e.getBearingRadians() + Math.PI / 2.0));
        setAhead(160.0);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        orbit = -orbit;
        setBack(120.0);
        setTurnRight(45.0 * orbit);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        if (e.getName().equals(target)) {
            target = null;
            lastScan = -100;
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