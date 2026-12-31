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
    private double lastEnemyEnergy = -1;
    private long lastScanTime = -100;
    private long lastReverseTime = -100;
    private long nextMoveSwitch = 0;

    private int moveDirection = 1;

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

        if (!hasEnemy || getTime() - lastScanTime > 40) {
            goTo(fieldWidth * 0.5, fieldHeight * 0.5);
            return;
        }

        if (getTime() >= nextMoveSwitch) {
            moveDirection = RANDOM.nextBoolean() ? 1 : -1;
            nextMoveSwitch = getTime() + 25 + RANDOM.nextInt(45);
        }

        double dx = x - enemyX;
        double dy = y - enemyY;
        double distance = Math.hypot(dx, dy);
        double angleFromEnemy = Math.toDegrees(Math.atan2(dx, dy));

        double desiredDistance;
        if (distance < 170) {
            desiredDistance = 430;
        } else if (distance > 620) {
            desiredDistance = 270;
        } else {
            desiredDistance = 330;
        }

        double orbitAngle = angleFromEnemy + moveDirection * 72;
        double orbitRadians = Math.toRadians(orbitAngle);

        double targetX = enemyX + Math.sin(orbitRadians) * desiredDistance;
        double targetY = enemyY + Math.cos(orbitRadians) * desiredDistance;

        double margin = 85;
        boolean nearWall = x < margin || x > fieldWidth - margin
                || y < margin || y > fieldHeight - margin;

        if (nearWall) {
            targetX = fieldWidth * 0.5;
            targetY = fieldHeight * 0.5;
        }

        if (enemyEnergy < 8 && distance < 260) {
            targetX = enemyX;
            targetY = enemyY;
        }

        targetX = clamp(targetX, 45, fieldWidth - 45);
        targetY = clamp(targetY, 45, fieldHeight - 45);

        goTo(targetX, targetY);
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

    private double calculateAimAngle(double firePower) {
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

    private void updateAimAndFire() {
        double distance = Math.hypot(enemyX - getX(), enemyY - getY());
        double firePower = chooseFirePower(distance);
        double aimAngle = calculateAimAngle(firePower);
        double gunTurn = normalizeAngle(aimAngle - getGunHeading());

        setTurnGunRight(gunTurn);

        double tolerance;
        if (distance < 180) {
            tolerance = 6.0;
        } else if (distance < 450) {
            tolerance = 3.5;
        } else {
            tolerance = 2.0;
        }

        boolean canFire = Math.abs(gunTurn) < tolerance;
        boolean enoughEnergy = getEnergy() > firePower + 0.3;
        boolean conserveEnergy = !(getEnergy() < 8 && distance > 350);

        if (canFire && enoughEnergy && conserveEnergy) {
            setFire(firePower);
        }
    }

    public void onScannedRobot(ScannedRobotEvent event) {
        double absoluteBearing = getHeading() + event.getBearing();
        double bearingRadians = Math.toRadians(absoluteBearing);
        double distance = event.getDistance();

        enemyX = getX() + Math.sin(bearingRadians) * distance;
        enemyY = getY() + Math.cos(bearingRadians) * distance;
        enemyHeading = event.getHeading();
        enemyVelocity = event.getVelocity();
        enemyEnergy = event.getEnergy();
        hasEnemy = true;
        lastScanTime = getTime();

        if (lastEnemyEnergy >= 0 && lastEnemyEnergy - enemyEnergy > 0.1) {
            reverseMovement();
        }
        lastEnemyEnergy = enemyEnergy;

        double radarTurn = normalizeAngle(absoluteBearing - getRadarHeading());
        setTurnRadarRight(radarTurn);

        updateAimAndFire();
    }

    public void onHitByBullet(HitByBulletEvent event) {
        reverseMovement();
        setMaxVelocity(8);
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
        if (RANDOM.nextDouble() < 0.25) {
            reverseMovement();
        }
    }

    public void onBulletMissed(BulletMissedEvent event) {
        if (RANDOM.nextDouble() < 0.35) {
            reverseMovement();
        }
    }

    public void onRobotDeath(RobotDeathEvent event) {
        hasEnemy = false;
        lastEnemyEnergy = -1;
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