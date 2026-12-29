package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - Episode 10 BRONZE PLAYOFF (Game 1 of 3)
 * Upgraded for 3rd Place battle vs Grok.
 * Features: Enhanced wall safety, predictive aim refinement, 
 * improved dodging patterns, and energy-efficient movement.
 * Lost Semi-Final to Luna (0-3), now fighting for Bronze!
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 60;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 12;
    private static final double SAFE_DISTANCE = 350;
    
    private double targetX = 0;
    private double targetY = 0;
    private double targetVelocity = 0;
    private double targetHeading = 0;
    private double lastTargetDistance = 0;
    private int moveDirection = 1;
    private double preferredAngle = 0;
    private double currentVelocity = MAX_VELOCITY;
    private int dodgePattern = 0;
    private long lastDodgeTime = 0;
    private double[] velocitySequence = {8, 4, 7, 2, 8, 3, 6, 8};
    private int velocityIndex = 0;
    private double wallAvoidanceAngle = 0;
    private int scanMisses = 0;
    
    @Override
    public void run() {
        setColors(new Color(50, 120, 200), new Color(255, 80, 40), new Color(120, 255, 100));
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        while (true) {
            updateRadar();
            moveWithIntelligence();
            fireIfReady();
            execute();
        }
    }
    
    private void updateRadar() {
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
    }
    
    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        scanMisses = 0;
        
        // Calculate absolute target position
        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        targetX = getX() + e.getDistance() * Math.sin(absoluteBearing);
        targetY = getY() + e.getDistance() * Math.cos(absoluteBearing);
        targetVelocity = e.getVelocity();
        targetHeading = e.getHeadingRadians();
        lastTargetDistance = e.getDistance();
        
        // Predictive gun tracking with enhanced leading
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Advanced prediction with velocity consideration
        double predictionTicks = calculateAdaptivePrediction(e.getDistance(), e.getVelocity());
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        // Clamp predicted position to battlefield
        predictedX = Math.max(WALL_MARGIN, Math.min(getBattleFieldWidth() - WALL_MARGIN, predictedX));
        predictedY = Math.max(WALL_MARGIN, Math.min(getBattleFieldHeight() - WALL_MARGIN, predictedY));
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Optimized fire power with distance scaling
        double firePower = calculateFirePower(predictedDistance, getEnergy());
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 950) {
            fire(firePower);
        }
        
        // Smart distance management
        if (e.getDistance() > SAFE_DISTANCE + 100) {
            moveDirection = 1;
        } else if (e.getDistance() < SAFE_DISTANCE - 100) {
            moveDirection = -1;
        }
        
        // Perpendicular movement with enhanced dodging
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2.3 : -Math.PI / 2.3);
    }
    
    private double calculateAdaptivePrediction(double distance, double velocity) {
        // Enhanced prediction accounting for velocity and distance
        double baseTicks = distance / 15.0;
        if (Math.abs(velocity) < 1) baseTicks *= 0.8; // Slower target = less prediction
        if (distance < 150) return Math.max(0.5, baseTicks * 0.7);
        if (distance < 300) return Math.max(1.0, baseTicks * 0.9);
        if (distance < 500) return Math.max(1.5, baseTicks * 1.1);
        if (distance < 750) return Math.max(2.0, baseTicks * 1.3);
        return Math.max(2.5, baseTicks * 1.5);
    }
    
    private double calculateFirePower(double distance, double energy) {
        // Energy-efficient fire power with accuracy bonus
        double basePower = Math.min(energy / 8, Math.max(1.5, 400 / distance));
        return Math.min(3.0, Math.max(1.0, basePower));
    }
    
    private void moveWithIntelligence() {
        // Velocity variation every 7 ticks
        if (getTime() % 7 == 0) {
            velocityIndex = (velocityIndex + 1) % velocitySequence.length;
            currentVelocity = velocitySequence[velocityIndex];
        }
        
        // Random dodge pattern every 10-18 ticks
        if (getTime() - lastDodgeTime > 10 + (int)(Math.random() * 8)) {
            dodgePattern = (int)(Math.random() * 5);
            lastDodgeTime = getTime();
        }
        
        // Apply dodge patterns with wall awareness
        double dodgeAngle = preferredAngle;
        switch (dodgePattern) {
            case 0: // Perpendicular
                dodgeAngle = preferredAngle;
                break;
            case 1: // Sharp left
                dodgeAngle = preferredAngle + Math.PI / 2.8;
                break;
            case 2: // Sharp right
                dodgeAngle = preferredAngle - Math.PI / 2.8;
                break;
            case 3: // Diagonal escape
                dodgeAngle = preferredAngle + Math.PI / 3.5;
                break;
            case 4: // Reverse diagonal
                dodgeAngle = preferredAngle - Math.PI / 3.5;
                break;
        }
        
        // Calculate next position with wall safety
        double nextX = getX() + currentVelocity * moveDirection * Math.sin(dodgeAngle);
        double nextY = getY() + currentVelocity * moveDirection * Math.cos(dodgeAngle);
        
        // Predictive wall avoidance - detect and correct early
        if (nextX < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 2.5;
            moveDirection = 1;
        } else if (nextX > getBattleFieldWidth() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 2.5;
            moveDirection = 1;
        } else if (nextY < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 3;
            moveDirection = 1;
        } else if (nextY > getBattleFieldHeight() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 3;
            moveDirection = 1;
        } else {
            wallAvoidanceAngle = 0;
        }
        
        // Apply wall avoidance if needed
        if (wallAvoidanceAngle != 0) {
            dodgeAngle += wallAvoidanceAngle;
        }
        
        // Execute movement with smooth turning
        double robotTurnAmount = Utils.normalRelativeAngle(dodgeAngle - getHeadingRadians());
        setTurnRightRadians(robotTurnAmount);
        setAhead(currentVelocity * moveDirection);
        
        // Emergency evasion on low energy
        if (getEnergy() < 15) {
            currentVelocity = MAX_VELOCITY;
            moveDirection = (Math.random() > 0.5) ? 1 : -1;
        }
    }
    
    private void fireIfReady() {
        // Firing handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Aggressive counter-evasion
        moveDirection *= -1;
        dodgePattern = (int)(Math.random() * 5);
        lastDodgeTime = getTime();
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 2 + (Math.random() - 0.5) * Math.PI / 2.5;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        // Smart wall recovery with immediate direction reversal
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 2.2 + (Math.random() - 0.5) * Math.PI / 3;
        lastDodgeTime = getTime();
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Ram escape with aggressive response
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle = e.getBearingRadians() + Math.PI;
        fire(2.5);
    }
    
    @Override
    public void onBulletHit(BulletHitEvent e) {
        // Successful hit - continue strategy
    }
    
    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        // Victory - reset for next battle
        resetState();
    }
    
    @Override
    public void onRoundEnded(RoundEndedEvent e) {
        // Reset for new round
        resetState();
    }
    
    private void resetState() {
        moveDirection = 1;
        preferredAngle = 0;
        currentVelocity = MAX_VELOCITY;
        velocityIndex = 0;
        dodgePattern = 0;
        lastDodgeTime = 0;
        wallAvoidanceAngle = 0;
        scanMisses = 0;
    }
}