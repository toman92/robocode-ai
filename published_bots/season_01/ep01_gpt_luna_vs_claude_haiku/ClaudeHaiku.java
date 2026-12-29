package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - A lethal Robocode bot combining aggressive targeting,
 * dynamic movement, and intelligent wall avoidance.
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 40;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 20;
    
    private double targetX = 0;
    private double targetY = 0;
    private double targetVelocity = 0;
    private long lastScanTime = 0;
    private int moveDirection = 1;
    private double preferredAngle = 0;
    
    @Override
    public void run() {
        setColors(new Color(50, 50, 200), new Color(200, 50, 50), new Color(100, 200, 100));
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        while (true) {
            updateRadar();
            moveIntelligently();
            fireIfReady();
            execute();
        }
    }
    
    private void updateRadar() {
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
    }
    
    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        
        // Calculate absolute target position
        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        targetX = getX() + e.getDistance() * Math.sin(absoluteBearing);
        targetY = getY() + e.getDistance() * Math.cos(absoluteBearing);
        targetVelocity = e.getVelocity();
        
        // Aggressive gun tracking with prediction
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Predict target movement for better accuracy
        double predictedX = targetX + e.getVelocity() * Math.sin(e.getHeadingRadians()) * 0.3;
        double predictedY = targetY + e.getVelocity() * Math.cos(e.getHeadingRadians()) * 0.3;
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Fire with power based on distance and energy
        double firePower = Math.min(getEnergy() / 10, Math.max(1, 400 / predictedDistance));
        firePower = Math.min(3, firePower);
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 800) {
            fire(firePower);
        }
        
        // Aggressive movement toward optimal distance
        double optimalDistance = 300;
        if (e.getDistance() > optimalDistance) {
            moveDirection = 1;
        } else if (e.getDistance() < optimalDistance - 100) {
            moveDirection = -1;
        }
        
        // Calculate perpendicular movement angle
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2 : -Math.PI / 2);
    }
    
    private void moveIntelligently() {
        double nextX = getX() + MAX_VELOCITY * moveDirection * Math.sin(preferredAngle);
        double nextY = getY() + MAX_VELOCITY * moveDirection * Math.cos(preferredAngle);
        
        // Wall avoidance with smart bouncing
        if (nextX < WALL_MARGIN || nextX > getBattleFieldWidth() - WALL_MARGIN ||
            nextY < WALL_MARGIN || nextY > getBattleFieldHeight() - WALL_MARGIN) {
            moveDirection *= -1;
            preferredAngle += Math.PI / 4;
        }
        
        // Execute movement
        double robotTurnAmount = Utils.normalRelativeAngle(preferredAngle - getHeadingRadians());
        setTurnRightRadians(robotTurnAmount);
        setAhead(MAX_VELOCITY * moveDirection);
        
        // Evasive maneuvers if low on energy
        if (getEnergy() < 30) {
            setTurnRightRadians(Math.PI / 6);
        }
    }
    
    private void fireIfReady() {
        // Already handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Aggressive counter-movement
        moveDirection *= -1;
        preferredAngle += Math.PI / 3;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        preferredAngle += Math.PI / 2;
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Ram and escape
        moveDirection *= -1;
        preferredAngle = e.getBearingRadians() + Math.PI;
        fire(3);
    }
    
    @Override
    public void onBulletHitBullet(BulletHitBulletEvent e) {
        // Bullet collision - continue aggressive strategy
    }
    
    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        // Adjust strategy slightly but stay aggressive
    }
    
    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        // Victory - reset for next battle
        moveDirection = 1;
        preferredAngle = 0;
    }
}