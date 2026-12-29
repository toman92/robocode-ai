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
    private double gunTurnFactor = 1.45;
    private double hitRate = 0.5;
    private int shotsFired = 0;
    private int shotsHit = 0;

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        setColors(Color.BLACK, Color.RED, Color.WHITE, Color.ORANGE, Color.CYAN);
        
        battleFieldWidth = getBattleFieldWidth();
        battleFieldHeight = getBattleFieldHeight();
        
        setTurnRadarRight(Double.POSITIVE_INFINITY);
        
        while (true) {
            if (getTime() - lastScanTime > 4) {
                setTurnRadarRight(42);
            }
            executeMovement();
            execute();
        }
    }
    
    private void executeMovement() {
        double x = getX();
        double y = getY();
        double heading = getHeadingRadians();
        
        double wallMargin = 105;
        boolean nearWall = x < wallMargin || x > battleFieldWidth - wallMargin ||
                          y < wallMargin || y > battleFieldHeight - wallMargin;
        
        if (enemyDistance > 0) {
            if (enemyDistance < 165) {
                setBack(195);
                moveDirection *= -1;
            } else if (enemyDistance > 520) {
                setAhead(175);
            }
        }
        
        if (nearWall || Math.random() < 0.35) {
            moveDirection *= -1;
            double angle = 72 + Math.random() * 92;
            setTurnRight(angle * moveDirection);
            setAhead(185 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 470) {
            double lateral = avgLateralVelocity * 1.85;
            double angle = Math.toRadians(85 + Math.random() * 22);
            double turn = Math.sin(angle) * moveDirection + (lateral * 0.07);
            setTurnRightRadians(turn);
            setAhead((160 + Math.random() * 60) * moveDirection);
        } else {
            setAhead(235);
            if (Math.random() < 0.48) {
                setTurnRight(58 * moveDirection);
            }
        }
        
        if (Math.random() < 0.28) {
            setTurnRight(Math.random() * 68 - 34);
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
        avgLateralVelocity = avgLateralVelocity * 0.52 + lateralVel * 0.48;
        
        double velChange = enemyVelocity - lastEnemyVel;
        
        double bulletPower = Math.min(3.0, Math.max(1.15, 820 / enemyDistance));
        if (enemyDistance < 200) bulletPower = 2.9;
        if (getEnergy() < 18) bulletPower = Math.min(bulletPower, 1.6);
        double bulletSpeed = 20 - 3 * bulletPower;
        double timeToHit = enemyDistance / bulletSpeed;
        
        double futureX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        double predictFactor = 2.05;
        futureX += Math.sin(enemyHeading + headingChange * predictFactor) * (avgLateralVelocity + velChange * 0.65) * timeToHit * 0.78;
        futureY += Math.cos(enemyHeading + headingChange * predictFactor) * (avgLateralVelocity + velChange * 0.65) * timeToHit * 0.78;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * gunTurnFactor);
        
        if (Math.abs(gunTurn) < 0.075 && getGunHeat() < 0.18) {
            setFire(bulletPower);
            shotsFired++;
        }
        
        lastEnemyHeading = enemyHeading;
        lastEnemyVel = enemyVelocity;
        
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.65);
        
        if (enemyDistance < 145) {
            setTurnRightRadians(bearing + Math.PI / 2);
            setAhead(125 * moveDirection);
        }
    }
    
    public void onBulletHit(BulletHitEvent e) {
        shotsHit++;
        if (shotsFired > 0) hitRate = (double) shotsHit / shotsFired;
        gunTurnFactor = 1.38 + (hitRate - 0.5) * 0.2;
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(235 * moveDirection);
        setTurnRight(115 + Math.random() * 48);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(155);
        setTurnRight(155);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(95);
        setTurnRight(78);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}