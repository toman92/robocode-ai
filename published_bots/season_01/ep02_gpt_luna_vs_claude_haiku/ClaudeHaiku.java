package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - Episode 2 REMATCH
 * Upgraded with stronger opening defense, improved accuracy, and adaptive targeting.
 * Won Episode 1 (311-298) but needs better Round 1 performance and bullet damage.
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 40;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 20;
    private static final double OPENING_DEFENSE_DISTANCE = 250;
    
    private double targetX = 0;
    private double targetY = 0;
    private double targetVelocity = 0;
    private double targetHeading = 0;
    private long lastScanTime = 0;
    private int moveDirection = 1;
    private double preferredAngle = 0;
    private int roundNumber = 0;
    private boolean isOpeningRound = true;
    private double lastTargetDistance = 0;
    private int consecutiveHits = 0;
    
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
        targetHeading = e.getHeadingRadians();
        lastTargetDistance = e.getDistance();
        
        // OPENING DEFENSE: Stay defensive in first 50 ticks
        if (getTime() < 50) {
            isOpeningRound = true;
            handleOpeningDefense(e, absoluteBearing);
        } else {
            isOpeningRound = false;
            handleAggressivePhase(e, absoluteBearing);
        }
    }
    
    private void handleOpeningDefense(ScannedRobotEvent e, double absoluteBearing) {
        // Conservative positioning - maintain distance and accuracy
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Enhanced prediction for opening round accuracy
        double predictionTicks = 1.5;
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Higher fire power in opening to establish dominance
        double firePower = Math.min(getEnergy() / 8, Math.max(2, 400 / predictedDistance));
        firePower = Math.min(3, firePower);
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 900) {
            fire(firePower);
        }
        
        // Defensive positioning - stay at medium distance
        double optimalDistance = OPENING_DEFENSE_DISTANCE;
        if (e.getDistance() > optimalDistance + 50) {
            moveDirection = 1;
        } else if (e.getDistance() < optimalDistance - 50) {
            moveDirection = -1;
        }
        
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2.5 : -Math.PI / 2.5);
    }
    
    private void handleAggressivePhase(ScannedRobotEvent e, double absoluteBearing) {
        // Aggressive gun tracking with enhanced prediction
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Improved prediction based on target velocity and heading
        double predictionTicks = 2.0;
        if (Math.abs(targetVelocity) < 1) {
            predictionTicks = 1.0; // Stationary target needs less prediction
        }
        
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Adaptive fire power - increase with consecutive hits
        double basePower = Math.min(getEnergy() / 9, Math.max(1.5, 400 / predictedDistance));
        double firePower = Math.min(3, basePower * (1 + consecutiveHits * 0.1));
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 850) {
            fire(firePower);
        }
        
        // Aggressive movement toward optimal distance
        double optimalDistance = 300;
        if (e.getDistance() > optimalDistance) {
            moveDirection = 1;
        } else if (e.getDistance() < optimalDistance - 100) {
            moveDirection = -1;
        }
        
        // Perpendicular movement with slight randomization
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
        if (getEnergy() < 25) {
            setTurnRightRadians(Math.PI / 5);
        }
    }
    
    private void fireIfReady() {
        // Already handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Aggressive counter-movement with more evasion
        moveDirection *= -1;
        preferredAngle += Math.PI / 2.5;
        consecutiveHits = 0; // Reset hit counter
    }
    
    @Override
    public void onBulletHit(BulletHitEvent e) {
        // Track successful hits for adaptive fire power
        consecutiveHits++;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        preferredAngle += Math.PI / 2;
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Ram and escape with better positioning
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
        // Reset hit counter on miss
        consecutiveHits = 0;
    }
    
    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        // Victory - reset for next battle
        moveDirection = 1;
        preferredAngle = 0;
        consecutiveHits = 0;
        isOpeningRound = true;
    }
    
    @Override
    public void onRoundEnded(RoundEndedEvent e) {
        roundNumber++;
        consecutiveHits = 0;
        isOpeningRound = true;
    }
}