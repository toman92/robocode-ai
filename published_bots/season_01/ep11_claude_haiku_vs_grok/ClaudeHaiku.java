package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - Episode 11 BRONZE PLAYOFF (Game 2 of 3)
 * Aggressive adaptation vs Grok after 3-0 sweep in Game 1.
 * Enhanced: Tighter dodging, predictive aim refinement, 
 * pattern disruption, and aggressive energy management.
 * Leading 1-0 in Best-of-3 for 3rd Place!
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 60;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 10;
    private static final double SAFE_DISTANCE = 320;
    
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
    private double[] velocitySequence = {8, 3, 7, 2, 8, 4, 6, 1};
    private int velocityIndex = 0;
    private double wallAvoidanceAngle = 0;
    private int scanMisses = 0;
    private double lastFireTime = 0;
    private double grokAdaptationCounter = 0;
    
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
        grokAdaptationCounter++;
        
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
        
        // Refined prediction with Grok adaptation counter
        double predictionTicks = calculateRefinedPrediction(e.getDistance(), e.getVelocity());
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        // Clamp predicted position to battlefield
        predictedX = Math.max(WALL_MARGIN, Math.min(getBattleFieldWidth() - WALL_MARGIN, predictedX));
        predictedY = Math.max(WALL_MARGIN, Math.min(getBattleFieldHeight() - WALL_MARGIN, predictedY));
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Aggressive fire power with adaptation
        double firePower = calculateAggressiveFirePower(predictedDistance, getEnergy());
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 950) {
            fire(firePower);
            lastFireTime = getTime();
        }
        
        // Smart distance management - tighter control
        if (e.getDistance() > SAFE_DISTANCE + 80) {
            moveDirection = 1;
        } else if (e.getDistance() < SAFE_DISTANCE - 80) {
            moveDirection = -1;
        }
        
        // Perpendicular movement with tighter dodging
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2.1 : -Math.PI / 2.1);
    }
    
    private double calculateRefinedPrediction(double distance, double velocity) {
        // Enhanced prediction with tighter accuracy
        double baseTicks = distance / 15.0;
        if (Math.abs(velocity) < 0.5) baseTicks *= 0.7;
        if (distance < 150) return Math.max(0.4, baseTicks * 0.65);
        if (distance < 300) return Math.max(0.9, baseTicks * 0.85);
        if (distance < 500) return Math.max(1.4, baseTicks * 1.05);
        if (distance < 750) return Math.max(1.9, baseTicks * 1.25);
        return Math.max(2.4, baseTicks * 1.45);
    }
    
    private double calculateAggressiveFirePower(double distance, double energy) {
        // More aggressive fire power with accuracy bonus
        double basePower = Math.min(energy / 7, Math.max(1.8, 420 / distance));
        return Math.min(3.0, Math.max(1.2, basePower));
    }
    
    private void moveWithIntelligence() {
        // Faster velocity variation every 5 ticks for pattern disruption
        if (getTime() % 5 == 0) {
            velocityIndex = (velocityIndex + 1) % velocitySequence.length;
            currentVelocity = velocitySequence[velocityIndex];
        }
        
        // Tighter dodge pattern every 8-15 ticks
        if (getTime() - lastDodgeTime > 8 + (int)(Math.random() * 7)) {
            dodgePattern = (int)(Math.random() * 6);
            lastDodgeTime = getTime();
        }
        
        // Apply dodge patterns with wall awareness
        double dodgeAngle = preferredAngle;
        switch (dodgePattern) {
            case 0: // Perpendicular
                dodgeAngle = preferredAngle;
                break;
            case 1: // Sharp left
                dodgeAngle = preferredAngle + Math.PI / 2.5;
                break;
            case 2: // Sharp right
                dodgeAngle = preferredAngle - Math.PI / 2.5;
                break;
            case 3: // Diagonal escape
                dodgeAngle = preferredAngle + Math.PI / 3.2;
                break;
            case 4: // Reverse diagonal
                dodgeAngle = preferredAngle - Math.PI / 3.2;
                break;
            case 5: // Tight spiral
                dodgeAngle = preferredAngle + (Math.sin(getTime() / 3.0) * Math.PI / 2.2);
                break;
        }
        
        // Calculate next position with wall safety
        double nextX = getX() + currentVelocity * moveDirection * Math.sin(dodgeAngle);
        double nextY = getY() + currentVelocity * moveDirection * Math.cos(dodgeAngle);
        
        // Predictive wall avoidance - detect and correct early
        if (nextX < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 2.3;
            moveDirection = 1;
        } else if (nextX > getBattleFieldWidth() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 2.3;
            moveDirection = 1;
        } else if (nextY < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 2.8;
            moveDirection = 1;
        } else if (nextY > getBattleFieldHeight() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 2.8;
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
        if (getEnergy() < 12) {
            currentVelocity = MAX_VELOCITY;
            moveDirection = (Math.random() > 0.5) ? 1 : -1;
        }
    }
    
    private void fireIfReady() {
        // Firing handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Aggressive counter-evasion with pattern disruption
        moveDirection *= -1;
        dodgePattern = (int)(Math.random() * 6);
        lastDodgeTime = getTime();
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 1.8 + (Math.random() - 0.5) * Math.PI / 2.2;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        // Smart wall recovery with immediate direction reversal
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 2.0 + (Math.random() - 0.5) * Math.PI / 2.8;
        lastDodgeTime = getTime();
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Ram escape with aggressive response
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle = e.getBearingRadians() + Math.PI;
        fire(2.8);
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
        grokAdaptationCounter = 0;
    }
}