package aibots;

import robocode.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class GPTLuna extends TelemetryRobot {
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double WALL_MARGIN = 80.0;

    private String targetName;
    private long lastScanTime = -1000;
    private long lastDirectionChange = -1000;

    private double enemyX;
    private double enemyY;
    private double previousEnemyX;
    private double previousEnemyY;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy = 100.0;
    private double previousEnemyEnergy = 100.0;
    private double enemyDistance = Double.POSITIVE_INFINITY;
    private double enemyBearing;

    private int orbitDirection = 1;
    private int movementDirection = 1;
    private long nextDirectionChange = 35;

    private final List<EnemyWave> enemyWaves = new ArrayList<EnemyWave>();

    private static class EnemyWave {
        double x;
        double y;
        double speed;
        double startTime;
        boolean reacted;

        EnemyWave(double x, double y, double speed, double startTime) {
            this.x = x;
            this.y = y;
            this.speed = speed;
            this.startTime = startTime;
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
            updateEnemyWaves();

            if (targetName == null || getTime() - lastScanTime > 5) {
                setTurnRadarRightRadians(TWO_PI);
            }

            if (targetName != null && getTime() - lastScanTime <= 12) {
                moveTactically();
            } else {
                setMaxVelocity(7.0);
                setTurnRightRadians(0.45);
                setAhead(100.0 * movementDirection);
            }

            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent event) {
        long now = getTime();

        boolean switchingTarget = targetName == null
                || (!targetName.equals(event.getName())
                && (now - lastScanTime > 12 || event.getDistance() < enemyDistance * 0.72));

        if (switchingTarget) {
            targetName = event.getName();
            previousEnemyEnergy = event.getEnergy();
            previousEnemyX = getX() + Math.sin(getHeadingRadians() + event.getBearingRadians())
                    * event.getDistance();
            previousEnemyY = getY() + Math.cos(getHeadingRadians() + event.getBearingRadians())
                    * event.getDistance();
        }

        if (!targetName.equals(event.getName())) {
            return;
        }

        double oldEnemyX = enemyX;
        double oldEnemyY = enemyY;
        double oldEnergy = previousEnemyEnergy;
        long elapsed = now - lastScanTime;

        lastScanTime = now;
        enemyDistance = event.getDistance();
        enemyBearing = getHeadingRadians() + event.getBearingRadians();
        enemyHeading = event.getHeadingRadians();
        enemyVelocity = event.getVelocity();

        enemyX = getX() + Math.sin(enemyBearing) * enemyDistance;
        enemyY = getY() + Math.cos(enemyBearing) * enemyDistance;

        if (!switchingTarget && elapsed > 0) {
            double energyDrop = oldEnergy - event.getEnergy();
            if (energyDrop > 0.09 && energyDrop <= 3.01) {
                double originX = oldEnemyX;
                double originY = oldEnemyY;

                if (Double.isNaN(originX) || Double.isNaN(originY)
                        || (originX == 0.0 && originY == 0.0)) {
                    originX = previousEnemyX;
                    originY = previousEnemyY;
                }

                double power = Math.max(0.1, Math.min(3.0, energyDrop));
                enemyWaves.add(new EnemyWave(originX, originY,
                        20.0 - 3.0 * power, now));
                orbitDirection = -orbitDirection;
                lastDirectionChange = now;
            }
        }

        previousEnemyX = enemyX;
        previousEnemyY = enemyY;
        previousEnemyEnergy = event.getEnergy();
        enemyEnergy = event.getEnergy();

        aimAndFire(event.getDistance());
        lockRadar();
    }

    private void aimAndFire(double distance) {
        double power;
        if (distance < 150.0) {
            power = 2.6;
        } else if (distance < 350.0) {
            power = 2.2;
        } else if (distance < 600.0) {
            power = 1.7;
        } else {
            power = 1.2;
        }

        if (getEnergy() < 18.0) {
            power = Math.min(power, 1.6);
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
            double futureTime = Math.min(travelTime, 30.0);
            predictedX = enemyX + Math.sin(enemyHeading) * enemyVelocity * futureTime;
            predictedY = enemyY + Math.cos(enemyHeading) * enemyVelocity * futureTime;

            double margin = 20.0;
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

        double alignmentLimit = distance < 140.0 ? 0.24 : 0.10;
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < alignmentLimit) {
            setFire(power);
        }
    }

    private void lockRadar() {
        double radarOffset = normalRelativeAngle(enemyBearing - getRadarHeadingRadians());
        double overshoot = radarOffset >= 0.0 ? 0.045 : -0.045;
        setTurnRadarRightRadians(2.0 * radarOffset + overshoot);
    }

    private void moveTactically() {
        long now = getTime();

        if (now >= nextDirectionChange && now - lastDirectionChange > 8) {
            orbitDirection = -orbitDirection;
            lastDirectionChange = now;
            nextDirectionChange = now + 24 + (now % 29);
        }

        double desiredAngle;
        if (enemyDistance > 520.0) {
            desiredAngle = enemyBearing + orbitDirection * 0.45;
        } else if (enemyDistance > 350.0) {
            desiredAngle = enemyBearing + orbitDirection * 0.95;
        } else if (enemyDistance > 170.0) {
            desiredAngle = enemyBearing + orbitDirection * 1.35;
        } else {
            desiredAngle = enemyBearing + orbitDirection * 2.25;
        }

        desiredAngle = wallSmooth(desiredAngle, orbitDirection);
        double turn = normalRelativeAngle(desiredAngle - getHeadingRadians());

        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = normalRelativeAngle(turn + Math.PI);
            movementDirection = -1;
        } else {
            movementDirection = 1;
        }

        double speed = enemyDistance < 130.0 ? 8.0 : 8.0;
        setMaxVelocity(speed);
        setTurnRightRadians(turn);
        setAhead(140.0 * movementDirection);
    }

    private void updateEnemyWaves() {
        if (enemyWaves.isEmpty()) {
            return;
        }

        double myX = getX();
        double myY = getY();
        long now = getTime();

        Iterator<EnemyWave> iterator = enemyWaves.iterator();
        while (iterator.hasNext()) {
            EnemyWave wave = iterator.next();
            double distance = Math.hypot(myX - wave.x, myY - wave.y);
            double radius = (now - wave.startTime) * wave.speed;
            double gap = distance - radius;

            if (!wave.reacted && gap <= wave.speed * 2.2 && gap >= -wave.speed * 1.2) {
                orbitDirection = -orbitDirection;
                lastDirectionChange = now;
                wave.reacted = true;
            }

            if (gap < -wave.speed * 3.0) {
                iterator.remove();
            }
        }
    }

    private double wallSmooth(double angle, int direction) {
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();
        double candidate = angle;

        for (int i = 0; i < 48; i++) {
            double probeX = getX() + Math.sin(candidate) * 150.0;
            double probeY = getY() + Math.cos(candidate) * 150.0;

            if (probeX >= WALL_MARGIN && probeX <= width - WALL_MARGIN
                    && probeY >= WALL_MARGIN && probeY <= height - WALL_MARGIN) {
                return candidate;
            }

            candidate += direction * 0.07;
        }

        return candidate;
    }

    @Override
    public void onHitByBullet(HitByBulletEvent event) {
        if (getTime() - lastDirectionChange > 3) {
            orbitDirection = -orbitDirection;
            lastDirectionChange = getTime();
        }
    }

    @Override
    public void onHitWall(HitWallEvent event) {
        orbitDirection = -orbitDirection;
        movementDirection = -movementDirection;
        lastDirectionChange = getTime();
        setBack(100.0);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent event) {
        if (event.getName().equals(targetName)) {
            targetName = null;
            enemyDistance = Double.POSITIVE_INFINITY;
            enemyWaves.clear();
        }
    }

    @Override
    public void onWin(WinEvent event) {
        setTurnRightRadians(TWO_PI);
        setAhead(0.0);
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