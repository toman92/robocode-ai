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

    private int moveDirection = 1;
    private int aimMode = 0;
    private int lastShotMode = 0;
    private final double[] aimScores = {1.0, 1.0, 1.0, 1.0};

    private final ArrayList<Shot> shots = new ArrayList<Shot>();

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

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        setTurnRadarRight(360);

        while (true) {
            if (getTime() - lastScanTime > 4) {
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

        if (!hasEnemy || now - lastScanTime > 40) {
            goTo(fieldWidth * 0.5, fieldHeight * 0.5);
            return;
        }

        if (now >= nextMoveSwitch) {
            moveDirection = RANDOM.nextBoolean() ? 1 : -1;
            nextMoveSwitch = now + 20 + RANDOM.nextInt(40);
        }

        double dx = x - enemyX;
        double dy = y - enemyY;
        double distance = Math.hypot(dx, dy);

        if (enemyEnergy < 8 && distance < 260) {
            goTo(enemyX, enemyY);
            return;
        }

        double desiredDistance;
        if (distance < 170) {
            desiredDistance = 430;
        } else if (distance > 620) {
            desiredDistance = 270;
        } else {
            desiredDistance = 330;
        }

        double angleFromEnemy = Math.toDegrees(Math.atan2(dx, dy));
        double tangentAngle = angleFromEnemy + moveDirection * 90.0;
        double currentTravelAngle = getHeading();
        if (getVelocity() < 0) {
            currentTravelAngle += 180.0;
        }

        double[] offsets = {
            -135, -90, -60, -30, 0, 30, 60, 90, 135, 180
        };

        double bestScore = -1000000;
        double bestX = x;
        double bestY = y;

        for (int i = 0; i < offsets.length; i++) {
            double candidateAngle = getHeading() + offsets[i];
            double candidateRadians = Math.toRadians(candidateAngle);

            double targetX = x + Math.sin(candidateRadians) * 130.0;
            double targetY = y + Math.cos(candidateRadians) * 130.0;

            targetX = clamp(targetX, 50, fieldWidth - 50);
            targetY = clamp(targetY, 50, fieldHeight - 50);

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

            score -= Math.abs(candidateDistance - desiredDistance) * 0.55;
            score += Math.min(wallClearance, 140.0) * 0.35;

            if (wallClearance < 75) {
                score -= (75.0 - wallClearance) * 3.0;
            }

            score += Math.cos(Math.toRadians(normalizeAngle(travelAngle - tangentAngle))) * 30.0;
            score += Math.cos(Math.toRadians(normalizeAngle(travelAngle - currentTravelAngle))) * 10.0;

            if (candidateDistance < 150) {
                score -= (150.0 - candidateDistance) * 2.0;
            }

            if (now - threatTime < 45) {
                double threatRadians = Math.toRadians(threatHeading);
                double threatX = Math.sin(threatRadians);
                double threatY = Math.cos(threatRadians);
                double fromEnemyX = targetX - enemyX;
                double fromEnemyY = targetY - enemyY;
                double along = fromEnemyX * threatX + fromEnemyY * threatY;
                double perpendicular = Math.abs(fromEnemyX * threatY - fromEnemyY * threatX);

                if (along > 0 && along < distance + 260) {
                    score -= Math.max(0.0, 70.0 - perpendicular) * 1.6;
                }
            }

            score += RANDOM.nextDouble() * 3.0;

            if (score > bestScore) {
                bestScore = score;
                bestX = targetX;
                bestY = targetY;
            }
        }

        goTo(bestX, bestY);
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
        if (now - lastReverseTime < 7) {
            return;
        }

        moveDirection = -moveDirection;
        lastReverseTime = now;
        nextMoveSwitch = now + 20 + RANDOM.nextInt(35);
    }

    private double chooseFirePower(double distance) {
        double power;

        if (distance < 140) {
            power = 3.0;
        } else if (distance < 280) {
            power = 2.5;
        } else if (distance < 450) {
            power = 2.0;
        } else if (distance < 700) {
            power = 1.5;
        } else {
            power = 1.0;
        }

        if (enemyEnergy < 10 && distance < 350) {
            power = Math.min(3.0, power + 0.5);
        }

        if (getEnergy() < 18) {
            power = Math.min(power, 1.5);
        }
        if (getEnergy() < 9) {
            power = Math.min(power, 1.0);
        }
        if (getEnergy() < 4) {
            power = Math.min(power, 0.5);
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

        for (int i = 0; i < 6; i++) {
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

        for (int i = 0; i < 6; i++) {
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

        for (int i = 0; i < 6; i++) {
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

        for (int i = 0; i < 6; i++) {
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
        return calculateLinearAimAngle(firePower);
    }

    private void chooseAimMode() {
        long now = getTime();

        if (now >= nextAimExplore) {
            aimMode = RANDOM.nextInt(aimScores.length);
            nextAimExplore = now + 25 + RANDOM.nextInt(40);
            return;
        }

        int bestMode = aimMode;
        double bestScore = aimScores[aimMode];

        for (int i = 0; i < aimScores.length; i++) {
            if (aimScores[i] > bestScore * 1.12) {
                bestMode = i;
                bestScore = aimScores[i];
            }
        }

        aimMode = bestMode;
    }

    private void updateAimAndFire() {
        double distance = Math.hypot(enemyX - getX(), enemyY - getY());
        double firePower = chooseFirePower(distance);

        chooseAimMode();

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

        if (canFire && enoughEnergy && conserveEnergy && gunReady) {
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

        if (lastEnemyEnergy >= 0 && lastEnemyEnergy - enemyEnergy > 0.1) {
            boolean likelyOurHit = now - lastOurHitTime <= 3;

            if (!likelyOurHit) {
                threatHeading = Math.toDegrees(Math.atan2(getX() - enemyX, getY() - enemyY));
                threatTime = now;

                if (RANDOM.nextDouble() < 0.78) {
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
            threatTime = getTime();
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