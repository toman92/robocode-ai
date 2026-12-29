package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

public class Grok extends TelemetryRobot {
    private double enemyBearing;
    private double enemyDistance;
    private double enemyVelocity;
    private double enemyHeading;
    private long lastScanTime;
    private double battleFieldWidth;
    private double battleFieldHeight;
    private int moveDirection = 1;
    private double targetX, targetY;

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
            
            executeAggressiveMovement();
            execute();
        }
    }
    
    private void executeAggressiveMovement() {
        double x = getX();
        double y = getY();
        double heading = getHeadingRadians();
        
        // Wall avoidance with predictive vector
        double wallMargin = 80;
        boolean nearWall = x < wallMargin || x > battleFieldWidth - wallMargin ||
                          y < wallMargin || y > battleFieldHeight - wallMargin;
        
        if (nearWall || Math.random() < 0.15) {
            // Aggressive orbit change
            moveDirection *= -1;
            double angle = Math.random() * 90 + 30;
            setTurnRight(angle * moveDirection);
            setAhead(120 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 450) {
            // Circle strafe at optimal range
            double angle = Math.toRadians(80);
            double turn = Math.sin(angle) * moveDirection;
            setTurnRightRadians(turn);
            setAhead(140 * moveDirection);
        } else {
            // Close distance aggressively
            setAhead(180);
            if (Math.random() < 0.3) {
                setTurnRight(30 * moveDirection);
            }
        }
        
        // Random micro-adjustments
        if (Math.random() < 0.25) {
            setTurnRight(Math.random() * 40 - 20);
        }
    }
    
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();
        enemyHeading = e.getHeadingRadians();
        
        // Predictive targeting (linear + slight lead)
        double absoluteBearing = getHeadingRadians() + enemyBearing;
        double bulletPower = Math.min(3.0, Math.max(1.2, 900 / enemyDistance));
        double bulletSpeed = 20 - 3 * bulletPower;
        
        double timeToHit = enemyDistance / bulletSpeed;
        double futureX = getX() + Math.sin(absoluteBearing) * enemyDistance +
                        Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = getY() + Math.cos(absoluteBearing) * enemyDistance +
                        Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * 1.1);
        
        if (Math.abs(gunTurn) < 0.12) {
            setFire(bulletPower);
        }
        
        // Radar lock
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2);
        
        // Aggressive ram when close
        if (enemyDistance < 120) {
            setTurnRightRadians(enemyBearing);
            setAhead(200);
            setFire(3);
        }
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(150 * moveDirection);
        setTurnRight(60);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(80);
        setTurnRight(90);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(50);
        setTurnRight(45);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}