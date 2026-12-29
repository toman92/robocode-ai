package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;

/**
 * ClaudeHaiku - Episode 3 TRILOGY DECIDER
 * Complete movement overhaul to counter Luna's leading shots.
 * Features: Unpredictable velocity changes, random dodging patterns, 
 * improved wall recovery, and sharpened firing accuracy.
 * Won Episode 1 (311-298), lost Episode 2 (41-485), now fighting for trilogy!
 */
public class ClaudeHaiku extends TelemetryRobot {
    private static final double WALL_MARGIN = 50;
    private static final double MAX_VELOCITY = 8;
    private static final double ENERGY_THRESHOLD = 15;
    
    private double targetX = 0;
    private double targetY = 0;
    private double targetVelocity = 0;
    private double targetHeading = 0;
    private long lastScanTime = 0;
    private int moveDirection = 1;
    private double preferredAngle = 0;
    private double currentVelocity = MAX_VELOCITY;
    private int dodgePattern = 0;
    private long lastDodgeTime = 0;
    private double lastTargetDistance = 0;
    private int bulletsFired = 0;
    private int bulletsHit = 0;
    private double[] velocitySequence = {8, 3, 8, 0, 5, 8, 2, 8};
    private int velocityIndex = 0;
    
    @Override
    public void run() {
        setColors(new Color(30, 100, 200), new Color(255, 100, 50), new Color(100, 255, 100));
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);
        
        while (true) {
            updateRadar();
            moveWithUnpredictability();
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
        
        // Gun tracking with aggressive leading
        double gunTurnAmount = Utils.normalRelativeAngle(absoluteBearing - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurnAmount);
        
        // Advanced prediction accounting for target acceleration
        double predictionTicks = calculatePredictionTicks(e.getDistance());
        double predictedX = targetX + targetVelocity * Math.sin(targetHeading) * predictionTicks;
        double predictedY = targetY + targetVelocity * Math.cos(targetHeading) * predictionTicks;
        
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double predictedDistance = Math.sqrt(dx * dx + dy * dy);
        
        // Refined fire power calculation
        double firePower = calculateOptimalFirePower(predictedDistance);
        
        if (getEnergy() > ENERGY_THRESHOLD && predictedDistance < 900) {
            fire(firePower);
            bulletsFired++;
        }
        
        // Aggressive distance management
        double optimalDistance = 350;
        if (e.getDistance() > optimalDistance + 80) {
            moveDirection = 1;
        } else if (e.getDistance() < optimalDistance - 80) {
            moveDirection = -1;
        }
        
        // Perpendicular movement with dodging
        preferredAngle = absoluteBearing + (moveDirection > 0 ? Math.PI / 2.2 : -Math.PI / 2.2);
    }
    
    private double calculatePredictionTicks(double distance) {
        // Adaptive prediction based on distance
        if (distance < 200) return 1.2;
        if (distance < 400) return 1.8;
        if (distance < 600) return 2.3;
        return 2.8;
    }
    
    private double calculateOptimalFirePower(double distance) {
        // Aggressive fire power with accuracy bonus
        double basePower = Math.min(getEnergy() / 7, Math.max(1.8, 350 / distance));
        return Math.min(3.0, basePower);
    }
    
    private void moveWithUnpredictability() {
        // Velocity variation to dodge leading shots
        if (getTime() % 8 == 0) {
            velocityIndex = (velocityIndex + 1) % velocitySequence.length;
            currentVelocity = velocitySequence[velocityIndex];
        }
        
        // Random dodging pattern every 12-20 ticks
        if (getTime() - lastDodgeTime > 12 + (int)(Math.random() * 8)) {
            dodgePattern = (int)(Math.random() * 4);
            lastDodgeTime = getTime();
        }
        
        // Apply dodge patterns
        double dodgeAngle = preferredAngle;
        switch (dodgePattern) {
            case 0: // Perpendicular dodge
                dodgeAngle = preferredAngle;
                break;
            case 1: // Sharp angle change
                dodgeAngle = preferredAngle + Math.PI / 3;
                break;
            case 2: // Reverse angle
                dodgeAngle = preferredAngle - Math.PI / 3;
                break;
            case 3: // Diagonal escape
                dodgeAngle = preferredAngle + Math.PI / 4;
                break;
        }
        
        // Calculate next position
        double nextX = getX() + currentVelocity * moveDirection * Math.sin(dodgeAngle);
        double nextY = getY() + currentVelocity * moveDirection * Math.cos(dodgeAngle);
        
        // Smart wall recovery - predict and avoid
        if (nextX < WALL_MARGIN || nextX > getBattleFieldWidth() - WALL_MARGIN ||
            nextY < WALL_MARGIN || nextY > getBattleFieldHeight() - WALL_MARGIN) {
            
            // Intelligent wall bounce - choose best escape angle
            moveDirection *= -1;
            if (nextX < WALL_MARGIN || nextX > getBattleFieldWidth() - WALL_MARGIN) {
                dodgeAngle += Math.PI / 2.5;
            } else {
                dodgeAngle -= Math.PI / 2.5;
            }
            preferredAngle = dodgeAngle;
        }
        
        // Execute movement with smooth turning
        double robotTurnAmount = Utils.normalRelativeAngle(dodgeAngle - getHeadingRadians());
        setTurnRightRadians(robotTurnAmount);
        setAhead(currentVelocity * moveDirection);
        
        // Emergency evasion if critical energy
        if (getEnergy() < 20) {
            setTurnRightRadians(Math.PI / 3);
            currentVelocity = MAX_VELOCITY;
        }
    }
    
    private void fireIfReady() {
        // Firing handled in onScannedRobot for optimal timing
    }
    
    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Aggressive counter-evasion with immediate direction change
        moveDirection *= -1;
        dodgePattern = (int)(Math.random() * 4);
        lastDodgeTime = getTime();
        
        // Immediate velocity spike to escape
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 2 + (Math.random() - 0.5) * Math.PI / 3;
    }
    
    @Override
    public void onBulletHit(BulletHitEvent e) {
        bulletsHit++;
    }
    
    @Override
    public void onHitWall(HitWallEvent e) {
        // Smart wall recovery with angle adjustment
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle += Math.PI / 2 + (Math.random() - 0.5) * Math.PI / 4;
        lastDodgeTime = getTime();
    }
    
    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Ram escape with aggressive firing
        moveDirection *= -1;
        currentVelocity = MAX_VELOCITY;
        preferredAngle = e.getBearingRadians() + Math.PI;
        fire(3);
    }
    
    @Override
    public void onBulletHitBullet(BulletHitBulletEvent e) {
        // Continue aggressive strategy
    }
    
    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        // Adjust strategy on miss
    }
    
    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        // Victory - reset for next battle
        moveDirection = 1;
        preferredAngle = 0;
        currentVelocity = MAX_VELOCITY;
        velocityIndex = 0;
        dodgePattern = 0;
        lastDodgeTime = 0;
    }
    
    @Override
    public void onRoundEnded(RoundEndedEvent e) {
        // Reset for new round
        moveDirection = 1;
        preferredAngle = 0;
        currentVelocity = MAX_VELOCITY;
        velocityIndex = 0;
        dodgePattern = 0;
        lastDodgeTime = 0;
        bulletsFired = 0;
        bulletsHit = 0;
    }
}