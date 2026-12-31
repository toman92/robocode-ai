package aibots;

import robocode.*;
import java.awt.*;
import java.util.*;

public class MinimaxM4 extends AdvancedRobot {
    private static final Random RANDOM = new Random();

    private boolean hasEnemy = false;
    private double enemyX = 0;
    private double enemyY = 0;
    private double enemyHeading = 0;
    private double enemyVelocity = 0;
    private double enemyEnergy = 100;
    private double enemyTurnRate = 0;
    private double enemyAcceleration = 0;
    private double lastEnemyEnergy = -1;
    private long lastScanTime = -100;
    private long lastReverseTime = -100;
    private long nextMoveSwitch = 0;
    private long nextAimExplore = 0;
    private long lastOurHitTime = -100;
    private long threatTime = -100;
    private double threatHeading = 0;
    private double threatPower = 1.0;

    private int moveDirection = 1;
    private int aimMode = 0;
    private int lastShotMode = 0;
    private final double[] aimScores = {1.0, 0.85, 0.85, 0.85, 1.15};

    private final ArrayList<Shot> shots = new ArrayList<Shot>();
    private final ArrayList<EnemySample> enemyHistory = new ArrayList<EnemySample>();
    private final ArrayList<Wave> waves = new ArrayList<Wave>();

    private static final class Shot {
        private final double power;
        private final int mode;
        private final long time;

        private Shot(double power, int mode, long time) {
            this.power = power;
            this.mode = mode;
            this.time = time;
        }
    }

    private static final class EnemySample {
        private final double x;
        private final double y;
        private final double heading;
        private final double velocity;
        private final long time;

        private EnemySample(double x, double y, double heading, double velocity, long time) {
            this.x = x;
            this.y = y;
            this.heading = heading;
            this.velocity = velocity;
            this.time = time;
        }
    }

    private static final class Wave {
        private final double x;
        private final double y;
        private final double heading;
        private final double power;
        private final long time;

        private Wave(double x, double y, double heading, double power, long time) {
            this.x = x;
            this.y = y;
            this.heading = heading;
            this.power = power;
            this.time = time;
        }
    }

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setTurnRadarRight(360);

        while (true) {
            if (getTime() - lastScanTime > 3) {
                setTurnRadarRight(45);
            }

            updateMovement();
            execute();
        }
    }

    private void updateMovement() {
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double x = getX();
        double y = getY();
        long now = getTime();

        removeOldWaves(now);

        if (!hasEnemy || now - lastScanTime > 35) {
            goTo(fieldWidth * 0.5, fieldHeight * 0.5);
            return;
        }

        if (now >= nextMoveSwitch) {
            moveDirection = RANDOM.nextBoolean() ? 1 : -1;
            nextMoveSwitch = now + 18 + RANDOM.nextInt(42);
        }

        double dx = x - enemyX;
        double dy = y - enemyY;
        double distance = Math.hypot(dx, dy);

        if (enemyEnergy < 7 && distance < 300) {
            goTo(enemyX, enemyY);
            return;
        }

        double desiredDistance;
        if (distance < 180) {
            desiredDistance = 450;
        } else if (distance > 650) {
            desiredDistance = 300;
        } else {
            desiredDistance = 350;
        }

        double angleFromEnemy = Math.toDegrees(Math.atan2(dx, dy));
        double tangentAngle = angleFromEnemy + moveDirection * 90.0;
        double currentTravelAngle = getHeading();
        if (getVelocity() < 0) {
            currentTravelAngle += 180.0;
        }

        double[] offsets = {
            -150, -120, -90, -60, -30, 0, 30, 60, 90, 120, 150, 180
        };

        double bestScore = -1000000;
        double bestX = x;
        double bestY = y;

        for (int i = 0; i < offsets.length; i++) {
            double candidateAngle = getHeading() + offsets[i];
            double candidateRadians = Math.toRadians(candidateAngle);

            double targetX = x + Math.sin(candidateRadians) * 140.0;
            double targetY = y + Math.cos(candidateRadians) * 140.0;

            targetX = clamp(targetX, 42, fieldWidth - 42);
            targetY = clamp(targetY, 42, fieldHeight - 42);

            double moveX = targetX - x;
            double moveY = targetY - y;
            double moveDistance = Math.hypot(moveX, moveY);

            if (moveDistance < 1) {
                continue;
            }

            double vectorAngle = Math.toDegrees(Math.atan2(moveX, moveY));
            double relativeAngle = normalizeAngle(vectorAngle - getHeading());
            double travelAngle = vectorAngle;

            if (Math.abs(relativeAngle) > 90) {
                travelAngle += 180.0;
            }

            double candidateDistance = Math.hypot(targetX - enemyX, targetY - enemyY);
            double wallClearance = Math.min(
                    Math.min(targetX, fieldWidth - targetX),
                    Math.min(targetY, fieldHeight - targetY));

            double score = 0;

            score -= Math.abs(candidateDistance - desiredDistance) * 0.6;
            score += Math.min(wallClearance, 150.0) * 0.42;

            if (wallClearance < 85) {
                score -= (85.0 - wallClearance) * 3.4;
            }

            score += Math.cos(Math.toRadians(normalizeAngle(travelAngle - tangentAngle))) * 34.0;
            score += Math.cos(Math.toRadians(normalizeAngle(travelAngle - currentTravelAngle))) * 9.0;

            if (candidateDistance < 160) {
                score -= (160.0 - candidateDistance) * 2.4;
            }

            if (candidateDistance > 720) {
                score -= (candidateDistance - 720.0) * 0.35;
            }

            score -= waveDanger(targetX, targetY, now);

            if (now - threatTime < 60) {
                double threatRadians = Math.toRadians(threatHeading);
                double threatX = Math.sin(threatRadians);
                double threatY = Math.cos(threatRadians);
                double fromEnemyX = targetX - enemyX;
                double fromEnemyY = targetY - enemyY;
                double along = fromEnemyX * threatX + fromEnemyY * threatY;
                double perpendicular = Math.abs(fromEnemyX * threatY - fromEnemyY * threatX);
                double bulletSpeed = 20.0 - 3.0 * threatPower;
                double dangerLength = distance + bulletSpeed * 28.0;

                if (along > 0 && along < dangerLength) {
                    score -= Math.max(0.0, 85.0 - perpendicular) * 2.0;
                }
            }

            score += RANDOM.nextDouble() * 4.0;

            if (score > bestScore) {
                bestScore = score;
                bestX = targetX;
                bestY = targetY;
            }
        }

        goTo(bestX, bestY);
    }

    private double waveDanger(double targetX, double targetY, long now) {
        double danger = 0;

        for (int i = 0; i < waves.size(); i++) {
            Wave wave = waves.get(i);
            double age = now - wave.time;

            if (age < 0 || age > 140) {
                continue;
            }

            double speed = 20.0 - 3.0 * wave.power;
            double headingRadians = Math.toRadians(wave.heading);
            double directionX = Math.sin(headingRadians);
            double directionY = Math.cos(headingRadians);

            double relativeX = targetX - wave.x;
            double relativeY = targetY - wave.y;
            double along = relativeX * directionX + relativeY * directionY;
            double perpendicular = Math.abs(relativeX * directionY - relativeY * directionX);

            if (along <= 0) {
                continue;
            }

            double currentBulletDistance = speed * age;
            double futureBulletDistance = currentBulletDistance + speed * 30.0;

            if (along < currentBulletDistance - 30.0 || along > futureBulletDistance) {
                continue;
            }

            double width = 46.0 + wave.power * 7.0;
            if (perpendicular < width) {
                danger += (width - perpendicular) * 5.0;
            }
        }

        return danger;
    }

    private void removeOldWaves(long now) {
        for (int i = waves.size() - 1; i >= 0; i--) {
            if (now - waves.get(i).time > 150) {
                waves.remove(i);
            }
        }
    }

    private void addWave(double x, double y, double heading, double power, long time) {
        waves.add(new Wave(x, y, heading, clamp(power, 0.1, 3.0), time));
        if (waves.size() > 40) {
            waves.remove(0);
        }
    }

    private void goTo(double targetX, double targetY) {
        double dx = targetX - getX();
        double dy = targetY - getY();
        double distance = Math.hypot(dx, dy);

        if (distance < 1) {
            setAhead(0);
            return;
        }

        double absoluteAngle = Math.toDegrees(Math.atan2(dx, dy));
        double relativeAngle = normalizeAngle(absoluteAngle - getHeading());

        setTurnRight(relativeAngle);

        if (Math.abs(relativeAngle) > 90) {
            setBack(distance);
        } else {
            setAhead(distance);
        }

        if (Math.abs(relativeAngle) > 60) {
            setMaxVelocity(5);
        } else {
            setMaxVelocity(8);
        }
    }

    private void reverseMovement() {
        long now = getTime();
        if (now - lastReverseTime < 6) {
            return;
        }

        moveDirection = -moveDirection;
        lastReverseTime = now;
        nextMoveSwitch = now + 16 + RANDOM.nextInt(34);
    }

    private double chooseFirePower(double distance) {
        double power;

        if (distance < 150) {
            power = 3.0;
        } else if (distance < 280) {
            power = 2.4;
        } else if (distance < 430) {
            power = 1.9;
        } else if (distance < 650) {
            power = 1.45;
        } else {
            power = 1.0;
        }

        if (enemyEnergy < 10 && distance < 380) {
            power = Math.min(3.0, power + 0.5);
        }

        if (getEnergy() < 30) {
            power = Math.min(power, 1.8);
        }
        if (getEnergy() < 18) {
            power = Math.min(power, 1.35);
        }
        if (getEnergy() < 9) {
            power = Math.min(power, 0.9);
        }
        if (getEnergy() < 4) {
            power = Math.min(power, 0.45);
        }

        return Math.max(0.1, Math.min(3.0, power));
    }

    private double calculateLinearAimAngle(double firePower) {
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double targetX = enemyX;
        double targetY = enemyY;

        double velocityX = Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity;
        double velocityY = Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity;

        double time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;

        for (int i = 0; i < 7; i++) {
            targetX = enemyX + velocityX * time;
            targetY = enemyY + velocityY * time;
            time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;
        }

        return Math.toDegrees(Math.atan2(targetX - getX(), targetY - getY()));
    }

    private double calculateCircularAimAngle(double firePower) {
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double time = Math.hypot(enemyX - getX(), enemyY - getY()) / bulletSpeed;

        double targetX = enemyX;
        double targetY = enemyY;

        for (int i = 0; i < 7; i++) {
            double x = enemyX;
            double y = enemyY;
            double heading = enemyHeading;
            double steps = 10.0;
            double stepTime = time / steps;

            for (int j = 0; j < steps; j++) {
                heading += enemyTurnRate * stepTime;
                x += Math.sin(Math.toRadians(heading)) * enemyVelocity * stepTime;
                y += Math.cos(Math.toRadians(heading)) * enemyVelocity * stepTime;
            }

            targetX = x;
            targetY = y;
            time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;
        }

        return Math.toDegrees(Math.atan2(targetX - getX(), targetY - getY()));
    }

    private double calculateAcceleratingAimAngle(double firePower) {
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double time = Math.hypot(enemyX - getX(), enemyY - getY()) / bulletSpeed;

        double targetX = enemyX;
        double targetY = enemyY;

        for (int i = 0; i < 7; i++) {
            double x = enemyX;
            double y = enemyY;
            double heading = enemyHeading;
            double velocity = enemyVelocity;
            double steps = 12.0;
            double stepTime = time / steps;

            for (int j = 0; j < steps; j++) {
                heading += enemyTurnRate * stepTime;
                velocity += enemyAcceleration * stepTime;
                velocity = clamp(velocity, -8.0, 8.0);
                x += Math.sin(Math.toRadians(heading)) * velocity * stepTime;
                y += Math.cos(Math.toRadians(heading)) * velocity * stepTime;
            }

            targetX = x;
            targetY = y;
            time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;
        }

        return Math.toDegrees(Math.atan2(targetX - getX(), targetY - getY()));
    }

    private double calculateWallAwareAimAngle(double firePower) {
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double time = Math.hypot(enemyX - getX(), enemyY - getY()) / bulletSpeed;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();

        double targetX = enemyX;
        double targetY = enemyY;

        for (int i = 0; i < 7; i++) {
            double x = enemyX;
            double y = enemyY;
            double steps = 12.0;
            double stepTime = time / steps;
            double velocityX = Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity;
            double velocityY = Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity;

            for (int j = 0; j < steps; j++) {
                x += velocityX * stepTime;
                y += velocityY * stepTime;

                if (x < 18.0 || x > fieldWidth - 18.0) {
                    x = clamp(x, 18.0, fieldWidth - 18.0);
                    velocityX = 0.0;
                }
                if (y < 18.0 || y > fieldHeight - 18.0) {
                    y = clamp(y, 18.0, fieldHeight - 18.0);
                    velocityY = 0.0;
                }
            }

            targetX = x;
            targetY = y;
            time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;
        }

        return Math.toDegrees(Math.atan2(targetX - getX(), targetY - getY()));
    }

    private double calculatePatternAimAngle(double firePower) {
        double bulletSpeed = 20.0 - 3.0 * firePower;
        double time = Math.hypot(enemyX - getX(), enemyY - getY()) / bulletSpeed;
        double targetX = enemyX;
        double targetY = enemyY;

        for (int iteration = 0; iteration < 5; iteration++) {
            double[] predicted = predictPatternPosition(time);
            targetX = predicted[0];
            targetY = predicted[1];
            time = Math.hypot(targetX - getX(), targetY - getY()) / bulletSpeed;
        }

        return Math.toDegrees(Math.atan2(targetX - getX(), targetY - getY()));
    }

    private double[] predictPatternPosition(double time) {
        int size = enemyHistory.size();

        if (size < 14) {
            double velocityX = Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity;
            double velocityY = Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity;
            return new double[] {
                enemyX + velocityX * time,
                enemyY + velocityY * time
            };
        }

        int current = size - 1;
        int bestIndex = -1;
        double bestError = 1000000.0;

        for (int candidate = 6; candidate < size - 2; candidate++) {
            double error = 0.0;

            for (int k = 0; k < 5; k++) {
                EnemySample a = enemyHistory.get(current - 4 + k);
                EnemySample b = enemyHistory.get(candidate - 4 + k);

                error += Math.abs(a.velocity - b.velocity) * 0.8;
                error += Math.abs(normalizeAngle(a.heading - b.heading)) * 0.12;
            }

            if (error < bestError) {
                bestError = error;
                bestIndex = candidate;
            }
        }

        if (bestIndex < 0 || bestError > 9.0) {
            double velocityX = Math.sin(Math.toRadians(enemyHeading)) * enemyVelocity;
            double velocityY = Math.cos(Math.toRadians(enemyHeading)) * enemyVelocity;
            return new double[] {
                enemyX + velocityX * time,
                enemyY + velocityY * time
            };
        }

        EnemySample base = enemyHistory.get(bestIndex);
        EnemySample future = base;
        int index = bestIndex + 1;

        while (index < size && enemyHistory.get(index).time - base.time <= time) {
            future = enemyHistory.get(index);
            index++;
        }

        double remaining = time - (future.time - base.time);
        double velocityX = Math.sin(Math.toRadians(future.heading)) * future.velocity;
        double velocityY = Math.cos(Math.toRadians(future.heading)) * future.velocity;

        return new double[] {
            future.x + velocityX * remaining,
            future.y + velocityY * remaining
        };
    }

    private double calculateAimAngle(double firePower) {
        if (aimMode == 1) {
            return calculateCircularAimAngle(firePower);
        }
        if (aimMode == 2) {
            return calculateAcceleratingAimAngle(firePower);
        }
        if (aimMode == 3) {
            return calculateWallAwareAimAngle(firePower);
        }
        if (aimMode == 4) {
            return calculatePatternAimAngle(firePower);
        }
        return calculateLinearAimAngle(firePower);
    }

    private void chooseAimMode() {
        long now = getTime();

        if (now < nextAimExplore) {
            return;
        }

        int bestMode = aimMode;
        double bestScore = aimScores[aimMode];

        for (int i = 0; i < aimScores.length; i++) {
            if (aimScores[i] > bestScore * 1.08) {
                bestMode = i;
                bestScore = aimScores[i];
            }
        }

        if (RANDOM.nextDouble() < 0.07) {
            bestMode = RANDOM.nextInt(aimScores.length);
        }

        aimMode = bestMode;
        nextAimExplore = now + 30 + RANDOM.nextInt(45);
    }

    private void updateAimAndFire() {
        double distance = Math.hypot(enemyX - getX(), enemyY - getY());
        double firePower = chooseFirePower(distance);

        if (getGunHeat() <= 0.01) {
            chooseAimMode();
        }

        double aimAngle = calculateAimAngle(firePower);
        double gunTurn = normalizeAngle(aimAngle - getGunHeading());

        setTurnGunRight(gunTurn);

        double tolerance;
        if (distance < 180) {
            tolerance = 5.0;
        } else if (distance < 450) {
            tolerance = 3.0;
        } else {
            tolerance = 1.8;
        }

        boolean canFire = Math.abs(gunTurn) < tolerance;
        boolean enoughEnergy = getEnergy() > firePower + 0.3;
        boolean conserveEnergy = !(getEnergy() < 8 && distance > 350);
        boolean gunReady = getGunHeat() <= 0.01;
        boolean recentScan = getTime() - lastScanTime <= 3;

        if (canFire && enoughEnergy && conserveEnergy && gunReady && recentScan) {
            lastShotMode = aimMode;
            shots.add(new Shot(firePower, aimMode, getTime()));
            setFire(firePower);
        }
    }

    public void onScannedRobot(ScannedRobotEvent event) {
        double absoluteBearing = getHeading() + event.getBearing();
        double bearingRadians = Math.toRadians(absoluteBearing);
        double distance = event.getDistance();
        long now = getTime();

        if (hasEnemy && lastScanTime >= 0) {
            long elapsed = now - lastScanTime;
            if (elapsed > 0 && elapsed < 12) {
                double headingChange = normalizeAngle(event.getHeading() - enemyHeading);
                double measuredTurnRate = headingChange / elapsed;
                measuredTurnRate = clamp(measuredTurnRate, -12.0, 12.0);
                enemyTurnRate = enemyTurnRate * 0.65 + measuredTurnRate * 0.35;

                double measuredAcceleration = (event.getVelocity() - enemyVelocity) / elapsed;
                measuredAcceleration = clamp(measuredAcceleration, -1.0, 1.0);
                enemyAcceleration = enemyAcceleration * 0.7 + measuredAcceleration * 0.3;
            }
        } else {
            enemyTurnRate = 0;
            enemyAcceleration = 0;
        }

        enemyX = getX() + Math.sin(bearingRadians) * distance;
        enemyY = getY() + Math.cos(bearingRadians) * distance;
        enemyHeading = event.getHeading();
        enemyVelocity = event.getVelocity();
        enemyEnergy = event.getEnergy();
        hasEnemy = true;
        lastScanTime = now;

        enemyHistory.add(new EnemySample(enemyX, enemyY, enemyHeading, enemyVelocity, now));
        if (enemyHistory.size() > 260) {
            enemyHistory.remove(0);
        }

        if (lastEnemyEnergy >= 0 && lastEnemyEnergy - enemyEnergy > 0.1) {
            boolean likelyOurHit = now - lastOurHitTime <= 3;
            double energyDrop = lastEnemyEnergy - enemyEnergy;

            if (!likelyOurHit && energyDrop <= 3.1) {
                double firingHeading = Math.toDegrees(Math.atan2(getX() - enemyX, getY() - enemyY));
                addWave(enemyX, enemyY, firingHeading, energyDrop, now);

                threatHeading = firingHeading;
                threatPower = clamp(energyDrop, 0.1, 3.0);
                threatTime = now;

                if (RANDOM.nextDouble() < 0.8) {
                    reverseMovement();
                }
            }
        }
        lastEnemyEnergy = enemyEnergy;

        double radarTurn = normalizeAngle(absoluteBearing - getRadarHeading());
        if (radarTurn >= 0) {
            radarTurn += 2.0;
        } else {
            radarTurn -= 2.0;
        }
        setTurnRadarRight(radarTurn);

        updateAimAndFire();
    }

    public void onHitByBullet(HitByBulletEvent event) {
        reverseMovement();
        setMaxVelocity(8);

        if (event.getBullet() != null) {
            threatHeading = event.getBullet().getHeading();
            threatPower = event.getBullet().getPower();
            threatTime = getTime();

            addWave(enemyX, enemyY, threatHeading, threatPower, getTime());
        }
    }

    public void onHitWall(HitWallEvent event) {
        reverseMovement();
    }

    public void onHitRobot(HitRobotEvent event) {
        reverseMovement();
        if (getEnergy() > 4) {
            setFire(3);
        }
    }

    public void onBulletHit(BulletHitEvent event) {
        lastOurHitTime = getTime();

        int mode = findShotMode(event.getBullet().getPower());
        aimScores[mode] = Math.min(50.0, aimScores[mode] + 1.0);

        if (RANDOM.nextDouble() < 0.25) {
            reverseMovement();
        }
    }

    public void onBulletMissed(BulletMissedEvent event) {
        int mode = findShotMode(event.getBullet().getPower());
        aimScores[mode] = Math.max(0.2, aimScores[mode] - 0.4);

        if (RANDOM.nextDouble() < 0.35) {
            reverseMovement();
        }
    }

    private int findShotMode(double power) {
        for (int i = 0; i < shots.size(); i++) {
            Shot shot = shots.get(i);
            if (Math.abs(shot.power - power) < 0.01) {
                shots.remove(i);
                return shot.mode;
            }
        }

        return lastShotMode;
    }

    public void onRobotDeath(RobotDeathEvent event) {
        hasEnemy = false;
        lastEnemyEnergy = -1;
        enemyTurnRate = 0;
        enemyAcceleration = 0;
        shots.clear();
        enemyHistory.clear();
        waves.clear();
    }

    public void onWin(WinEvent event) {
        setAhead(0);
        setTurnRight(0);
        setTurnGunRight(0);
        setTurnRadarRight(0);
    }

    private static double normalizeAngle(double angle) {
        while (angle > 180.0) {
            angle -= 360.0;
        }
        while (angle < -180.0) {
            angle += 360.0;
        }
        return angle;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}