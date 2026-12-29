package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

public class Grok extends TelemetryRobot {
    private double enemyDistance;
    private double enemyVelocity;
    private double enemyHeading;
    private double enemyX, enemyY;
    private long lastScanTime;
    private double battleFieldWidth;
    private double battleFieldHeight;
    private int moveDirection = 1;
    private double lastEnemyHeading;
    private double avgLateralVelocity = 0;
    private double lastEnemyVel = 0;
    private double gunTurnFactor = 1.4;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        setColors(Color.BLACK, Color.RED, Color.WHITE, Color.ORANGE, Color.CYAN);
        
        battleFieldWidth = getBattleFieldWidth();
        battleFieldHeight = getBattleFieldHeight();
        
        setTurnRadarRight(Double.POSITIVE_INFINITY);
        
        while (true) {
            if (getTime() - lastScanTime > 5) {
                setTurnRadarRight(45);
            }
            executeMovement();
            execute();
        }
    }
    
    private void executeMovement() {
        double x = getX();
        double y = getY();
        double heading = getHeadingRadians();
        
        double wallMargin = 110;
        boolean nearWall = x < wallMargin || x > battleFieldWidth - wallMargin ||
                          y < wallMargin || y > battleFieldHeight - wallMargin;
        
        if (enemyDistance > 0) {
            if (enemyDistance < 180) {
                setBack(180);
                moveDirection *= -1;
            } else if (enemyDistance > 480) {
                setAhead(160);
            }
        }
        
        if (nearWall || Math.random() < 0.32) {
            moveDirection *= -1;
            double angle = 75 + Math.random() * 85;
            setTurnRight(angle * moveDirection);
            setAhead(170 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 450) {
            double lateral = avgLateralVelocity * 1.7;
            double angle = Math.toRadians(88 + Math.random() * 18);
            double turn = Math.sin(angle) * moveDirection + (lateral * 0.06);
            setTurnRightRadians(turn);
            setAhead((155 + Math.random() * 55) * moveDirection);
        } else {
            setAhead(220);
            if (Math.random() < 0.5) {
                setTurnRight(55 * moveDirection);
            }
        }
        
        if (Math.random() < 0.25) {
            setTurnRight(Math.random() * 65 - 32);
        }
    }
    
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        double bearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();
        enemyHeading = e.getHeadingRadians();
        
        double absoluteBearing = getHeadingRadians() + bearing;
        
        enemyX = getX() + Math.sin(absoluteBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absoluteBearing) * enemyDistance;
        
        double lateralVel = Math.sin(enemyHeading - absoluteBearing) * enemyVelocity;
        avgLateralVelocity = avgLateralVelocity * 0.55 + lateralVel * 0.45;
        
        double velChange = enemyVelocity - lastEnemyVel;
        
        double bulletPower = Math.min(3.0, Math.max(1.2, 780 / enemyDistance));
        if (enemyDistance < 220) bulletPower = 2.8;
        double bulletSpeed = 20 - 3 * bulletPower;
        double timeToHit = enemyDistance / bulletSpeed;
        
        double futureX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        double predictFactor = 1.9;
        futureX += Math.sin(enemyHeading + headingChange * predictFactor) * (avgLateralVelocity + velChange * 0.6) * timeToHit * 0.75;
        futureY += Math.cos(enemyHeading + headingChange * predictFactor) * (avgLateralVelocity + velChange * 0.6) * timeToHit * 0.75;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * gunTurnFactor);
        
        if (Math.abs(gunTurn) < 0.08 && getGunHeat() < 0.2) {
            setFire(bulletPower);
        }
        
        lastEnemyHeading = enemyHeading;
        lastEnemyVel = enemyVelocity;
        
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.5);
        
        if (enemyDistance < 160) {
            setTurnRightRadians(bearing + Math.PI / 2);
            setAhead(110 * moveDirection);
        }
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(220 * moveDirection);
        setTurnRight(110 + Math.random() * 45);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(140);
        setTurnRight(150);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(90);
        setTurnRight(75);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}