package aibots;

import robocode.*;
import java.awt.Color;

public class GPTLuna extends TelemetryRobot {
    private String targetName;
    private long lastScanTime = -1000;
    private long lastDirectionChange = -1000;
    private double enemyX;
    private double enemyY;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy = 100.0;
    private double previousEnemyEnergy = 100.0;
    private double enemyDistance = Double.POSITIVE_INFINITY;
    private double enemyBearing;
    private int orbitDirection = 1;

    private static final double TWO_PI = Math.PI * 2.0;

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
            if (targetName == null || getTime() - lastScanTime > 5) {
                setTurnRadarRightRadians(TWO_PI);
            }

            if (targetName != null && getTime() - lastScanTime <= 12) {
                moveTactically();
            } else {
                setAhead(80);
                setTurnRightRadians(0.35);
            }

            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent event) {
        long now = getTime();

        if (targetName == null
                || targetName.equals(event.getName())
                || now - lastScanTime > 12
                || event.getDistance() < enemyDistance * 0.72) {
            targetName = event.getName();
        }

        if (!targetName.equals(event.getName())) {
            return;
        }

        lastScanTime = now;
        enemyDistance = event.getDistance();
        enemyBearing = getHeadingRadians() + event.getBearingRadians();
        enemyHeading = event.getHeadingRadians();
        enemyVelocity = event.getVelocity();

        enemyX = getX() + Math.sin(enemyBearing) * enemyDistance;
        enemyY = getY() + Math.cos(enemyBearing) * enemyDistance;

        double energyDrop = previousEnemyEnergy - event.getEnergy();
        if (energyDrop > 0.09 && energyDrop <= 3.01
                && now - lastDirectionChange > 8) {
            orbitDirection = -orbitDirection;
            lastDirectionChange = now;
        }

        previousEnemyEnergy = event.getEnergy();
        enemyEnergy = event.getEnergy();

        aimAndFire(event.getDistance());
        lockRadar();
    }

    private void aimAndFire(double distance) {
        double power;
        if (distance < 170) {
            power = 3.0;
        } else if (distance < 350) {
            power = 2.4;
        } else if (distance < 600) {
            power = 1.8;
        } else {
            power = 1.25;
        }

        if (getEnergy() < 18.0) {
            power = Math.min(power, 1.8);
        }
        if (getEnergy() < 5.0) {
            power = Math.min(power, 1.0);
        }
        power = Math.min(power, Math.max(0.1, enemyEnergy));

        double bulletSpeed = 20.0 - 3.0 * power;
        double travelTime = distance / bulletSpeed;
        double predictedX = enemyX;
        double predictedY = enemyY;

        for (int i = 0; i < 6; i++) {
            predictedX = enemyX + Math.sin(enemyHeading) * enemyVelocity * travelTime;
            predictedY = enemyY + Math.cos(enemyHeading) * enemyVelocity * travelTime;

            double margin = 18.0;
            predictedX = Math.max(margin,
                    Math.min(getBattleFieldWidth() - margin, predictedX));
            predictedY = Math.max(margin,
                    Math.min(getBattleFieldHeight() - margin, predictedY));

            double dx = predictedX - getX();
            double dy = predictedY - getY();
            travelTime = Math.sqrt(dx * dx + dy * dy) / bulletSpeed;
        }

        double aimAngle = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        double alignmentLimit = distance < 140 ? 0.32 : 0.12;
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < alignmentLimit) {
            setFire(power);
        }
    }

    private void lockRadar() {
        double radarOffset = normalRelativeAngle(
                enemyBearing - getRadarHeadingRadians());
        double overshoot = radarOffset >= 0.0 ? 0.035 : -0.035;
        setTurnRadarRightRadians(2.0 * radarOffset + overshoot);
    }

    private void moveTactically() {
        double desiredAngle;

        if (enemyDistance > 520.0) {
            desiredAngle = enemyBearing + orbitDirection * 0.55;
        } else if (enemyDistance > 190.0) {
            desiredAngle = enemyBearing + orbitDirection * 1.20;
        } else {
            desiredAngle = enemyBearing + orbitDirection * 2.05;
        }

        desiredAngle = wallSmooth(desiredAngle, orbitDirection);
        double turn = normalRelativeAngle(desiredAngle - getHeadingRadians());

        setTurnRightRadians(turn);
        setAhead(120.0);
        setMaxVelocity(enemyDistance < 150.0 ? 7.0 : 8.0);
    }

    private double wallSmooth(double angle, int direction) {
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();
        double margin = 90.0;
        double probeDistance = 150.0;
        double candidate = angle;

        for (int i = 0; i < 40; i++) {
            double probeX = getX() + Math.sin(candidate) * probeDistance;
            double probeY = getY() + Math.cos(candidate) * probeDistance;

            if (probeX >= margin && probeX <= width - margin
                    && probeY >= margin && probeY <= height - margin) {
                return candidate;
            }

            candidate += direction * 0.075;
        }

        return candidate;
    }

    @Override
    public void onHitByBullet(HitByBulletEvent event) {
        if (getTime() - lastDirectionChange > 5) {
            orbitDirection = -orbitDirection;
            lastDirectionChange = getTime();
        }
    }

    @Override
    public void onHitWall(HitWallEvent event) {
        orbitDirection = -orbitDirection;
        lastDirectionChange = getTime();
        setBack(100);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent event) {
        if (event.getName().equals(targetName)) {
            targetName = null;
            enemyDistance = Double.POSITIVE_INFINITY;
        }
    }

    @Override
    public void onWin(WinEvent event) {
        setTurnRightRadians(TWO_PI);
        setAhead(0);
    }

    private double normalRelativeAngle(double angle) {
        while (angle > Math.PI) {
            angle -= TWO_PI;
        }
        while (angle < -Math.PI) {
            angle += TWO_PI;
        }
        return angle;
    }
}