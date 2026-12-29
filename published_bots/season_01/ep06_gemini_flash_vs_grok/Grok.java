package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

public class Grok extends TelemetryRobot {
    private double enemyBearing;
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

    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        setColors(Color.BLACK, Color.RED, Color.WHITE, Color.ORANGE, Color.CYAN);
        
        battleFieldWidth = getBattleFieldWidth();
        battleFieldHeight = getBattleFieldHeight();
        
        setTurnRadarRight(Double.POSITIVE_INFINITY);
        
        while (true) {
            if (getTime() - lastScanTime > 8) {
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
        
        // Range control: stay 280-420
        if (enemyDistance > 0) {
            if (enemyDistance < 220) {
                setBack(140);
                moveDirection *= -1;
            } else if (enemyDistance > 480) {
                setAhead(120);
            }
        }
        
        if (nearWall || Math.random() < 0.22) {
            moveDirection *= -1;
            double angle = 60 + Math.random() * 80;
            setTurnRight(angle * moveDirection);
            setAhead(150 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 450) {
            // Improved circle strafe with lateral prediction
            double lateral = avgLateralVelocity * 1.3;
            double angle = Math.toRadians(80 + Math.random() * 25);
            double turn = Math.sin(angle) * moveDirection + (lateral * 0.04);
            setTurnRightRadians(turn);
            setAhead((140 + Math.random() * 50) * moveDirection);
        } else {
            setAhead(180);
            if (Math.random() < 0.4) {
                setTurnRight(40 * moveDirection);
            }
        }
        
        if (Math.random() < 0.18) {
            setTurnRight(Math.random() * 60 - 30);
        }
    }
    
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();
        enemyHeading = e.getHeadingRadians();
        
        double absoluteBearing = getHeadingRadians() + enemyBearing;
        
        // Track enemy position
        enemyX = getX() + Math.sin(absoluteBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absoluteBearing) * enemyDistance;
        
        // Lateral velocity tracking for better prediction
        double lateralVel = Math.sin(enemyHeading - absoluteBearing) * enemyVelocity;
        avgLateralVelocity = avgLateralVelocity * 0.65 + lateralVel * 0.35;
        
        // Improved predictive targeting (linear + circular guess)
        double bulletPower = Math.min(2.8, Math.max(1.2, 780 / enemyDistance));
        double bulletSpeed = 20 - 3 * bulletPower;
        double timeToHit = enemyDistance / bulletSpeed;
        
        // Predict future position with lateral movement
        double futureX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        // Add circular adjustment
        double headingChange = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        futureX += Math.sin(enemyHeading + headingChange * 1.5) * avgLateralVelocity * timeToHit * 0.6;
        futureY += Math.cos(enemyHeading + headingChange * 1.5) * avgLateralVelocity * timeToHit * 0.6;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * 1.2);
        
        if (Math.abs(gunTurn) < 0.09 && getGunHeat() < 0.3) {
            setFire(bulletPower);
        }
        
        lastEnemyHeading = enemyHeading;
        
        // Radar lock
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.1);
        
        // Controlled close range (less aggressive)
        if (enemyDistance < 160) {
            setTurnRightRadians(enemyBearing + Math.PI / 2);
            setAhead(90 * moveDirection);
        }
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(180 * moveDirection);
        setTurnRight(90 + Math.random() * 40);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(100);
        setTurnRight(120);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(70);
        setTurnRight(60);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}