package aibots;

import robocode.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static robocode.util.Utils.normalRelativeAngle;

public class GPTLuna extends TelemetryRobot {
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double WALL_MARGIN = 70.0;

    private String targetName;
    private long lastScanTime = -1000;
    private long lastDirectionChange = -1000;
    private long nextDirectionChange = 40;

    private double enemyX;
    private double enemyY;
    private double previousEnemyX;
    private double previousEnemyY;
    private double enemyHeading;
    private double previousEnemyHeading;
    private double enemyVelocity;
    private double enemyEnergy = 100.0;
    private double previousEnemyEnergy = 100.0;
    private double enemyDistance = Double.POSITIVE_INFINITY;
    private double enemyBearing;
    private double enemyTurnRate;

    private int orbitDirection = 1;
    private int movementDirection = 1;
    private final List<EnemyWave> enemyWaves = new ArrayList<EnemyWave>();

    private static class EnemyWave {
        final double x;
        final double y;
        final double speed;
        final long startTime;
        boolean reacted;

        EnemyWave(double x, double y, double speed, long startTime) {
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

        double scanX = getX() + Math.sin(getHeadingRadians() + event.getBearingRadians())
                * event.getDistance();
        double scanY = getY() + Math.cos(getHeadingRadians() + event.getBearingRadians())
                * event.getDistance();

        if (switchingTarget) {
            targetName = event.getName();
            previousEnemyEnergy = event.getEnergy();
            previousEnemyX = scanX;
            previousEnemyY = scanY;
            previousEnemyHeading = event.getHeadingRadians();
            enemyTurnRate = 0.0;
            enemyWaves.clear();
        }

        if (!targetName.equals(event.getName())) {
            return;
        }

        double oldEnemyX = enemyX;
        double oldEnemyY = enemyY;
        double oldEnergy = previousEnemyEnergy;
        double oldHeading = previousEnemyHeading;
        long elapsed = now - lastScanTime;

        lastScanTime = now;
        enemyDistance = event.getDistance();
        enemyBearing = getHeadingRadians() + event.getBearingRadians();
        enemyHeading = event.getHeadingRadians();
        enemyVelocity = event.getVelocity();
        enemyX = scanX;
        enemyY = scanY;

        if (!switchingTarget && elapsed > 0) {
            double headingChange = normalRelativeAngle(enemyHeading - oldHeading);
            enemyTurnRate = headingChange / elapsed;
            enemyTurnRate = Math.max(-Math.toRadians(10.0),
                    Math.min(Math.toRadians(10.0), enemyTurnRate));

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
            }
        }

        previousEnemyX = enemyX;
        previousEnemyY = enemyY;
        previousEnemyHeading = enemyHeading;
        previousEnemyEnergy = event.getEnergy();
        enemyEnergy = event.getEnergy();

        aimAndFire();
        lockRadar();
    }

    private void aimAndFire() {
        double power;
        if (enemyDistance < 140.0) {
            power = 2.5;
        } else if (enemyDistance < 320.0) {
            power = 2.1;
        } else if (enemyDistance < 550.0) {
            power = 1.65;
        } else {
            power = 1.15;
        }

        if (getEnergy() < 18.0) {
            power = Math.min(power, 1.5);
        }
        if (getEnergy() < 5.0) {
            power = Math.min(power, 1.0);
        }
        power = Math.min(power, Math.max(0.1, enemyEnergy));

        double bulletSpeed = 20.0 - 3.0 * power;
        double travelTime = enemyDistance / bulletSpeed;
        double predictedX = enemyX;
        double predictedY = enemyY;

        for (int i = 0; i < 8; i++) {
            double time = Math.min(travelTime, 35.0);
            predictedX = enemyX;
            predictedY = enemyY;

            double heading = enemyHeading;
            double velocity = enemyVelocity;
            int steps = (int) Math.ceil(time);

            for (int step = 0; step < steps; step++) {
                double fraction = Math.min(1.0, time - step);
                heading += enemyTurnRate * fraction;
                predictedX += Math.sin(heading) * velocity * fraction;
                predictedY += Math.cos(heading) * velocity * fraction;

                double margin = 18.0;
                if (predictedX < margin || predictedX > getBattleFieldWidth() - margin) {
                    predictedX = Math.max(margin,
                            Math.min(getBattleFieldWidth() - margin, predictedX));
                    velocity = 0.0;
                }
                if (predictedY < margin || predictedY > getBattleFieldHeight() - margin) {
                    predictedY = Math.max(margin,
                            Math.min(getBattleFieldHeight() - margin, predictedY));
                    velocity = 0.0;
                }
            }

            double dx = predictedX - getX();
            double dy = predictedY - getY();
            travelTime = Math.sqrt(dx * dx + dy * dy) / bulletSpeed;
        }

        double aimAngle = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(aimAngle - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        double alignmentLimit = enemyDistance < 140.0 ? 0.22 : 0.085;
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
            nextDirectionChange = now + 30 + (now % 31);
        }

        chooseWaveDodgeDirection();

        double offset;
        if (enemyDistance > 520.0) {
            offset = 0.42;
        } else if (enemyDistance > 350.0) {
            offset = 0.88;
        } else if (enemyDistance > 170.0) {
            offset = 1.28;
        } else {
            offset = 2.15;
        }

        double desiredAngle = wallSmooth(enemyBearing + orbitDirection * offset,
                orbitDirection);
        double turn = normalRelativeAngle(desiredAngle - getHeadingRadians());

        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = normalRelativeAngle(turn + Math.PI);
            movementDirection = -1;
        } else {
            movementDirection = 1;
        }

        setMaxVelocity(8.0);
        setTurnRightRadians(turn);
        setAhead(140.0 * movementDirection);
    }

    private void chooseWaveDodgeDirection() {
        if (enemyWaves.isEmpty()) {
            return;
        }

        double leftScore = projectedDanger(-1);
        double rightScore = projectedDanger(1);

        if (leftScore + 0.15 < rightScore && orbitDirection != -1) {
            orbitDirection = -1;
            lastDirectionChange = getTime();
        } else if (rightScore + 0.15 < leftScore && orbitDirection != 1) {
            orbitDirection = 1;
            lastDirectionChange = getTime();
        }
    }

    private double projectedDanger(int direction) {
        double score = 0.0;
        double x = getX();
        double y = getY();
        double heading = getHeadingRadians();
        double distanceOffset = enemyDistance > 520.0 ? 0.42
                : enemyDistance > 350.0 ? 0.88
                : enemyDistance > 170.0 ? 1.28 : 2.15;
        double desired = enemyBearing + direction * distanceOffset;
        long now = getTime();

        for (int step = 1; step <= 18; step++) {
            double turn = normalRelativeAngle(desired - heading);
            turn = Math.max(-Math.toRadians(10.0), Math.min(Math.toRadians(10.0), turn));
            heading += turn;

            double nx = x + Math.sin(heading) * 8.0;
            double ny = y + Math.cos(heading) * 8.0;
            if (nx < WALL_MARGIN || nx > getBattleFieldWidth() - WALL_MARGIN
                    || ny < WALL_MARGIN || ny > getBattleFieldHeight() - WALL_MARGIN) {
                score += 0.35;
                nx = Math.max(WALL_MARGIN,
                        Math.min(getBattleFieldWidth() - WALL_MARGIN, nx));
                ny = Math.max(WALL_MARGIN,
                        Math.min(getBattleFieldHeight() - WALL_MARGIN, ny));
            }
            x = nx;
            y = ny;

            for (int i = 0; i < enemyWaves.size(); i++) {
                EnemyWave wave = enemyWaves.get(i);
                double gap = Math.hypot(x - wave.x, y - wave.y)
                        - (now + step - wave.startTime) * wave.speed;
                if (Math.abs(gap) < wave.speed * 1.7) {
                    double closeness = 1.0 - Math.abs(gap) / (wave.speed * 1.7);
                    score += closeness * closeness;
                }
            }
        }

        return score;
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
            double gap = Math.hypot(myX - wave.x, myY - wave.y)
                    - (now - wave.startTime) * wave.speed;

            if (!wave.reacted && gap <= wave.speed * 1.8 && gap >= -wave.speed * 1.2) {
                wave.reacted = true;
                orbitDirection = -orbitDirection;
                lastDirectionChange = now;
            }

            if (gap < -wave.speed * 4.0) {
                iterator.remove();
            }
        }
    }

    private double wallSmooth(double angle, int direction) {
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();
        double candidate = angle;

        for (int i = 0; i < 48; i++) {
            double probeX = getX() + Math.sin(candidate) * 145.0;
            double probeY = getY() + Math.cos(candidate) * 145.0;

            if (probeX >= WALL_MARGIN && probeX <= width - WALL_MARGIN
                    && probeY >= WALL_MARGIN && probeY <= height - WALL_MARGIN) {
                return candidate;
            }
            candidate += direction * 0.07;
        }

        return candidate;
    }
}