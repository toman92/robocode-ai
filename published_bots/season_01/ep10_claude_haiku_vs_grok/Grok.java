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

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        setColors(Color.BLACK, Color.RED, Color.WHITE, Color.ORANGE, Color.CYAN);
        
        battleFieldWidth = getBattleFieldWidth();
        battleFieldHeight = getBattleFieldHeight();
        
        setTurnRadarRight(Double.POSITIVE_INFINITY);
        
        while (true) {
            if (getTime() - lastScanTime > 6) {
                setTurnRadarRight(60);
            }
            executeMovement();
            execute();
        }
    }
    
    private void executeMovement() {
        double x = getX();
        double y = getY();
        double heading = getHeadingRadians();
        
        double wallMargin = 120;
        boolean nearWall = x < wallMargin || x > battleFieldWidth - wallMargin ||
                          y < wallMargin || y > battleFieldHeight - wallMargin;
        
        if (enemyDistance > 0) {
            if (enemyDistance < 200) {
                setBack(160);
                moveDirection *= -1;
            } else if (enemyDistance > 520) {
                setAhead(140);
            }
        }
        
        if (nearWall || Math.random() < 0.28) {
            moveDirection *= -1;
            double angle = 70 + Math.random() * 90;
            setTurnRight(angle * moveDirection);
            setAhead(160 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 480) {
            double lateral = avgLateralVelocity * 1.5;
            double angle = Math.toRadians(85 + Math.random() * 20);
            double turn = Math.sin(angle) * moveDirection + (lateral * 0.05);
            setTurnRightRadians(turn);
            setAhead((150 + Math.random() * 60) * moveDirection);
        } else {
            setAhead(200);
            if (Math.random() < 0.45) {
                setTurnRight(50 * moveDirection);
            }
        }
        
        if (Math.random() < 0.22) {
            setTurnRight(Math.random() * 70 - 35);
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
        avgLateralVelocity = avgLateralVelocity * 0.6 + lateralVel * 0.4;
        
        double velChange = enemyVelocity - lastEnemyVel;
        
        double bulletPower = Math.min(3.0, Math.max(1.1, 820 / enemyDistance));
        double bulletSpeed = 20 - 3 * bulletPower;
        double timeToHit = enemyDistance / bulletSpeed;
        
        double futureX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        futureX += Math.sin(enemyHeading + headingChange * 1.8) * (avgLateralVelocity + velChange * 0.5) * timeToHit * 0.7;
        futureY += Math.cos(enemyHeading + headingChange * 1.8) * (avgLateralVelocity + velChange * 0.5) * timeToHit * 0.7;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * 1.35);
        
        if (Math.abs(gunTurn) < 0.085 && getGunHeat() < 0.25) {
            setFire(bulletPower);
        }
        
        lastEnemyHeading = enemyHeading;
        lastEnemyVel = enemyVelocity;
        
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.3);
        
        if (enemyDistance < 150) {
            setTurnRightRadians(bearing + Math.PI / 2);
            setAhead(100 * moveDirection);
        }
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(200 * moveDirection);
        setTurnRight(100 + Math.random() * 50);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(120);
        setTurnRight(140);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(80);
        setTurnRight(70);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}