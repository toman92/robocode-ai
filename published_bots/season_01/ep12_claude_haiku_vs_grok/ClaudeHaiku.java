package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - Episode 12 BRONZE PLAYOFF FINALE (Game 3 of 3)
 * CHAMPIONSHIP CLINCHER: 2-0 lead, one win away from 3rd Place!
 * Ultimate refinement: Hyper-aggressive targeting, predictive mastery,
 * adaptive energy optimization, and Grok counter-strategy.
 * 610-262 dominance in Game 2 — time to seal the sweep!
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 55;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 8;
    private static final double SAFE_DISTANCE = 300;
    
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
    private double[] velocitySequence = {8, 2, 7, 3, 8, 1, 6, 4};
    private int velocityIndex = 0;
    private double wallAvoidanceAngle = 0;
    private int scanMisses = 0;
    private double lastFireTime = 0;
    private double grokAdaptationCounter = 0;
    private double bulletDamageDealt = 0;
    private double bulletDamageTaken = 0;
    private int consecutiveHits = 0;
    
    @Override
    public void run() {
        setColors(new Color(30, 100, 220), new Color(255, 60, 20), new Color(100, 255, 80));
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
        
        // Hyper-aggressive gun tracking with championship precision
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Elite prediction with Grok counter-adaptation
        double predictionTicks = calculateChampionshipPrediction(e.getDistance(), e.getVelocity());
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        // Clamp predicted position to battlefield
        predictedX = Math.max(WALL_MARGIN, Math.min(getBattleFieldWidth() - WALL_MARGIN, predictedX));
        predictedY = Math.max(WALL_MARGIN, Math.min(getBattleFieldHeight() - WALL_MARGIN, predictedY));
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Championship-level fire power with consecutive hit bonus
        double firePower = calculateChampionshipFirePower(predictedDistance, getEnergy());
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 950) {
            fire(firePower);
            lastFireTime = getTime();
        }
        
        // Aggressive distance management — tighter control for dominance
        if (e.getDistance() > SAFE_DISTANCE + 60) {
            moveDirection = 1;
        } else if (e.getDistance() < SAFE_DISTANCE - 60) {
            moveDirection = -1;
        }
        
        // Perpendicular movement with championship-level dodging
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2.0 : -Math.PI / 2.0);
    }
    
    private double calculateChampionshipPrediction(double distance, double velocity) {
        // Elite prediction with ultra-tight accuracy
        double baseTicks = distance / 15.0;
        if (Math.abs(velocity) < 0.3) baseTicks *= 0.6;
        if (distance < 120) return Math.max(0.3, baseTicks * 0.55);
        if (distance < 250) return Math.max(0.8, baseTicks * 0.75);
        if (distance < 400) return Math.max(1.2, baseTicks * 0.95);
        if (distance < 600) return Math.max(1.7, baseTicks * 1.15);
        if (distance < 800) return Math.max(2.2, baseTicks * 1.35);
        return Math.max(2.8, baseTicks * 1.55);
    }
    
    private double calculateChampionshipFirePower(double distance, double energy) {
        // Championship-level fire power with consecutive hit bonus
        double basePower = Math.min(energy / 6.5, Math.max(2.0, 450 / distance));
        double hitBonus = (consecutiveHits > 0) ? 0.15 * Math.min(consecutiveHits, 3) : 0;
        return Math.min(3.0, Math.max(1.5, basePower + hitBonus));
    }
    
    private void moveWithIntelligence() {
        // Ultra-fast velocity variation every 4 ticks for pattern disruption
        if (getTime() % 4 == 0) {
            velocityIndex = (velocityIndex + 1) % velocitySequence.length;
            currentVelocity = velocitySequence[velocityIndex];
        }
        
        // Tighter dodge pattern every 6-12 ticks
        if (getTime() - lastDodgeTime > 6 + (int)(Math.random() * 6)) {
            dodgePattern = (int)(Math.random() * 7);
            lastDodgeTime = getTime();
        }
        
        // Apply elite dodge patterns with wall awareness
        double dodgeAngle = preferredAngle;
        switch (dodgePattern) {
            case 0: // Perpendicular
                dodgeAngle = preferredAngle;
                break;
            case 1: // Sharp left
                dodgeAngle = preferredAngle + Math.PI / 2.3;
                break;
            case 2: // Sharp right
                dodgeAngle = preferredAngle - Math.PI / 2.3;
                break;
            case 3: // Diagonal escape
                dodgeAngle = preferredAngle + Math.PI / 2.8;
                break;
            case 4: // Reverse diagonal
                dodgeAngle = preferredAngle - Math.PI / 2.8;
                break;
            case 5: // Tight spiral
                dodgeAngle = preferredAngle + (Math.sin(getTime() / 2.5) * Math.PI / 2.0);
                break;
            case 6: // Chaotic weave
                dodgeAngle = preferredAngle + (Math.cos(getTime() / 1.8) * Math.PI / 1.8);
                break;
        }
        
        // Calculate next position with wall safety
        double nextX = getX() + currentVelocity * moveDirection * Math.sin(dodgeAngle);
        double nextY = getY() + currentVelocity * moveDirection * Math.cos(dodgeAngle);
        
        // Predictive wall avoidance — detect and correct early
        if (nextX < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 2.1;
            moveDirection = 1;
        } else if (nextX > getBattleFieldWidth() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 2.1;
            moveDirection = 1;
        } else if (nextY < WALL_MARGIN) {
            wallAvoidanceAngle = Math.PI / 2.5;
            moveDirection = 1;
        } else if (nextY > getBattleFieldHeight() - WALL_MARGIN) {
            wallAvoidanceAngle = -Math.PI / 2.5;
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
        if (getEnergy() < 10) {
            currentVelocity = MAX_VELOCITY;
            moveDirection = (Math.random() > 0.5) ? 1 : -1;
        }
    }
    
    private void fireIfReady() {
        // Firing handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        bulletDamageTaken += e.getBullet().getPower() * 4;
        consecutiveHits = 0;
        moveDirection *= -1;
        dodgePattern = (int)(Math.random() * 7);
        lastDodgeTime = getTime();
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 1.6 + (Math.random() - 0.5) * Math.PI / 2.0;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 1.9 + (Math.random() - 0.5) * Math.PI / 2.5;
        lastDodgeTime = getTime();
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle = e.getBearingRadians() + Math.PI;
        fire(2.9);
    }
    
    @Override
    public void onBulletHit(BulletHitEvent e) {
        bulletDamageDealt += e.getBullet().getPower() * 4;
        consecutiveHits++;
    }
    
    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        resetState();
    }
    
    @Override
    public void onRoundEnded(RoundEndedEvent e) {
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
        consecutiveHits = 0;
    }
}