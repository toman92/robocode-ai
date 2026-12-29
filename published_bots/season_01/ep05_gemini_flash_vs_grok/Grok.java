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
    private double lastEnemyX, lastEnemyY;
    private double avgEnemySpeed = 6;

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
        
        double wallMargin = 90;
        boolean nearWall = x < wallMargin || x > battleFieldWidth - wallMargin ||
                          y < wallMargin || y > battleFieldHeight - wallMargin;
        
        if (nearWall || Math.random() < 0.18) {
            moveDirection *= -1;
            double angle = Math.random() * 100 + 40;
            setTurnRight(angle * moveDirection);
            setAhead(130 * moveDirection);
        } else if (enemyDistance > 0 && enemyDistance < 420) {
            // Improved circle strafe with speed variation
            double angle = Math.toRadians(75 + Math.random() * 20);
            double turn = Math.sin(angle) * moveDirection;
            setTurnRightRadians(turn);
            setAhead((130 + Math.random() * 40) * moveDirection);
        } else {
            setAhead(200);
            if (Math.random() < 0.35) {
                setTurnRight(35 * moveDirection);
            }
        }
        
        if (Math.random() < 0.22) {
            setTurnRight(Math.random() * 50 - 25);
        }
    }
    
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        enemyBearing = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyVelocity = e.getVelocity();
        enemyHeading = e.getHeadingRadians();
        
        double absoluteBearing = getHeadingRadians() + enemyBearing;
        
        // Update average speed for better prediction
        avgEnemySpeed = avgEnemySpeed * 0.7 + Math.abs(enemyVelocity) * 0.3;
        
        // Improved predictive targeting
        double bulletPower = Math.min(3.0, Math.max(1.0, 850 / enemyDistance));
        double bulletSpeed = 20 - 3 * bulletPower;
        double timeToHit = enemyDistance / bulletSpeed;
        
        double futureX = getX() + Math.sin(absoluteBearing) * enemyDistance +
                        Math.sin(enemyHeading) * enemyVelocity * timeToHit * 1.15;
        double futureY = getY() + Math.cos(absoluteBearing) * enemyDistance +
                        Math.cos(enemyHeading) * enemyVelocity * timeToHit * 1.15;
        
        double predictedAngle = Math.atan2(futureX - getX(), futureY - getY());
        double gunTurn = Utils.normalRelativeAngle(predictedAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn * 1.15);
        
        if (Math.abs(gunTurn) < 0.10) {
            setFire(bulletPower);
        }
        
        // Radar lock
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.2);
        
        // Aggressive close range
        if (enemyDistance < 130) {
            setTurnRightRadians(enemyBearing);
            setAhead(220);
            setFire(3.0);
        }
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        moveDirection *= -1;
        setAhead(160 * moveDirection);
        setTurnRight(70 + Math.random() * 30);
    }
    
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        setBack(90);
        setTurnRight(100);
    }
    
    public void onHitRobot(HitRobotEvent e) {
        setFire(3);
        setBack(60);
        setTurnRight(50);
    }
    
    public void onRobotDeath(RobotDeathEvent e) {
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }
}