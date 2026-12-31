package aibots;

import robocode.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Qwen37Plus - Round 5 Entry (The "Adaptive Surfer" Update)
 * 
 * Analysis of Rounds 1-4:
 * - Consistent Losses (0W-4L): The primary issue is that our movement, while attempting to be dynamic, 
 *   was still too predictable for Ling31Flash's targeting. 
 *   - R1/R2: Static/Linear movement was easily tracked.
 *   - R3: Anti-Gravity was better but lacked the "surfing" reaction to incoming bullets.
 *   - R4: The "Virtual Bullet Surfing" attempt was flawed because we didn't actually track virtual bullet waves 
 *     effectively. We reacted to energy drops, but the movement logic (GoTo perpendicular) was still 
 *     susceptible to linear prediction if the enemy adjusted their aim slightly.
 * 
 * Strategy for Round 5 & Decider:
 * 1. Movement: True Wave Surfing with Dynamic Risk Assessment.
 *    - Instead of just reacting to hits, we will simulate "virtual bullets" from the enemy based on their fire events.
 *    - We will maintain a "Danger Map" or simply evaluate multiple candidate movement points (Left, Right, Stop, Reverse) 
 *      and choose the one that minimizes the probability of being hit by the current wave of bullets.
 *    - We will use a "Minimum Risk" movement strategy: Evaluate ~5-10 future positions and pick the safest.
 * 
 * 2. Aiming: Enhanced Linear Targeting with Velocity Decay.
 *    - Ling31Flash likely moves in patterns. We will improve our aiming by accounting for velocity changes.
 *    - We will use a "Matched Clock" or simple lateral velocity binning to predict where the enemy will be.
 *    - Fire power control: Aggressive when close, conservative when far or low energy.
 * 
 * 3. Radar: Maintain high-gain lock, but ensure it doesn't cause excessive turning that reveals our position.
 * 
 * 4. Energy Management: Critical. Do not waste energy on low-probability shots.
 */
public class Qwen37Plus extends AdvancedRobot {

    // --- Constants ---
    private static final double MAX_VELOCITY = 8.0;
    private static final double BULLET_SPEED_3 = 20.0 - 3.0 * 3.0; // 11.0
    private static final double BULLET_SPEED_2 = 20.0 - 3.0 * 2.0; // 14.0
    private static final double BULLET_SPEED_1 = 20.0 - 3.0 * 1.0; // 17.0
    
    // --- State Variables ---
    private double enemyX = 0;
    private double enemyY = 0;
    private double enemyHeading = 0;
    private double enemyVelocity = 0;
    private double enemyDistance = 0;
    private double enemyBearing = 0;
    private double enemyAbsoluteBearing = 0;
    private long lastScanTime = 0;
    private double lastEnemyEnergy = 100.0;
    
    // Movement State
    private double moveDir = 1.0; 
    private long nextMoveChangeTime = 0;
    
    // Aiming State
    // Simple GuessFactor buffer: [distance_bin][lateral_direction]
    // 0 = left, 1 = right
    private int[][] gfStats = new int[10][2]; 
    private int totalShots = 0;
    
    // Wave Surfing State
    // Fixed ambiguity by importing java.util.List explicitly and using fully qualified name if necessary, 
    // but standard import resolution usually prefers util over awt if both imported. 
    // To be safe, we rely on the specific import order or explicit usage.
    // Here we rely on the explicit import: import java.util.List;
    private List<Wave> waves = new ArrayList<Wave>();

    /**
     * Internal class to represent an incoming bullet wave.
     */
    static class Wave {
        double startX, startY;
        double fireTime;
        double bulletSpeed;
        double direction; // 1 or -1
        
        Wave(double x, double y, double time, double speed, double dir) {
            this.startX = x;
            this.startY = y;
            this.fireTime = time;
            this.bulletSpeed = speed;
            this.direction = dir;
        }
        
        double getCurrentRadius(double currentTime) {
            return (currentTime - fireTime) * bulletSpeed;
        }
    }

    @Override
    public void run() {
        // Setup robot configuration
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setColors(Color.BLACK, new Color(0, 100, 255), Color.WHITE);
        
        // Initial random position to avoid predictable starts
        setAhead(100);
        
        while (true) {
            // Keep radar locked on enemy
            turnRadarRightRadians(Double.POSITIVE_INFINITY);
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        
        // Update Enemy Data
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyDistance = e.getDistance();
        enemyBearing = e.getBearingRadians();
        enemyAbsoluteBearing = getHeadingRadians() + enemyBearing;
        
        // Calculate Enemy Coordinates
        enemyX = getX() + Math.sin(enemyAbsoluteBearing) * enemyDistance;
        enemyY = getY() + Math.cos(enemyAbsoluteBearing) * enemyDistance;
        
        // Detect Fire: If enemy energy dropped by > 0.1 and < 3.1, they fired.
        double energyDrop = lastEnemyEnergy - e.getEnergy();
        if (energyDrop > 0.1 && energyDrop < 3.1) {
            // Enemy fired! Create a new wave.
            double bSpeed = 20.0 - 3.0 * energyDrop;
            waves.add(new Wave(enemyX, enemyY, getTime(), bSpeed, 1)); // Direction doesn't matter for radius calc
        }
        lastEnemyEnergy = e.getEnergy();

        // Radar Lock: Turn radar to center the enemy
        double radarTurn = normalRelativeAngle(enemyBearing);
        // High gain for quick lock
        setTurnRadarLeftRadians(radarTurn * 1.5); 
        
        // Execute Combat Logic
        performMovement();
        performAimingAndFiring();
        
        execute();
    }

    /**
     * Advanced Movement: Minimum Risk Wave Surfing
     * Evaluates multiple candidate positions and chooses the one with the lowest "danger" score.
     */
    private void performMovement() {
        double myX = getX();
        double myY = getY();
        double myHeading = getHeadingRadians();
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        
        // Candidate moves: 
        // 0: Continue current direction
        // 1: Reverse direction
        // 2: Stop
        // 3: Hard Left Turn
        // 4: Hard Right Turn
        
        double[] candidateDirs = {moveDir, -moveDir, 0, 1, -1};
        double[] candidateTurns = {0, 0, 0, Math.PI/4, -Math.PI/4};
        
        double bestScore = Double.MAX_VALUE;
        double bestTurn = 0;
        double bestVel = 0;
        
        for (int i = 0; i < candidateDirs.length; i++) {
            double dir = candidateDirs[i];
            double turn = candidateTurns[i];
            
            // Simulate next position
            double simHeading = myHeading + turn;
            double simX = myX + Math.sin(simHeading) * 8 * dir;
            double simY = myY + Math.cos(simHeading) * 8 * dir;
            
            // Check wall collision
            if (simX < 18 || simX > fieldWidth - 18 || simY < 18 || simY > fieldHeight - 18) {
                continue; // Invalid move
            }
            
            // Calculate danger score from all active waves
            double danger = 0;
            for (Wave w : waves) {
                double radius = w.getCurrentRadius(getTime() + 1); // Predict 1 tick ahead
                double distToWave = Math.hypot(simX - w.startX, simY - w.startY);
                
                // Danger is highest if we are on the wave front
                double diff = Math.abs(distToWave - radius);
                if (diff < 20) { // Within bullet width approx
                    danger += (20 - diff) / w.bulletSpeed; // Closer to center of wave = more dangerous
                }
            }
            
            // Also add a small penalty for being close to walls (to avoid cornering)
            double distToWall = Math.min(Math.min(simX, fieldWidth - simX), Math.min(simY, fieldHeight - simY));
            if (distToWall < 100) {
                danger += (100 - distToWall) * 0.1;
            }
            
            if (danger < bestScore) {
                bestScore = danger;
                bestTurn = turn;
                bestVel = 8 * dir;
            }
        }
        
        // Apply best move
        setTurnRightRadians(bestTurn);
        setAhead(bestVel);
        
        // Update moveDir for next iteration if we chose a reverse
        if (bestVel < 0) moveDir = -1;
        else if (bestVel > 0) moveDir = 1;
    }

    /**
     * Aiming Logic: Iterative Linear Targeting with Velocity Decay
     */
    private void performAimingAndFiring() {
        // 1. Determine Fire Power
        double bulletPower;
        if (enemyDistance < 300) {
            bulletPower = 3.0;
        } else if (enemyDistance < 600) {
            bulletPower = 2.0;
        } else {
            bulletPower = 1.5;
        }
        
        // Don't fire if gun is hot or energy is low
        if (getGunHeat() != 0 || getEnergy() <= bulletPower + 0.1) {
            return;
        }

        double bulletSpeed = 20.0 - 3.0 * bulletPower;
        
        // 2. Predict Time to Hit (Iterative)
        double timeToHit = enemyDistance / bulletSpeed;
        double predictedX = enemyX;
        double predictedY = enemyY;
        
        // Assume enemy continues with current velocity and heading
        // Add a small decay to velocity to account for potential slowing
        double simVel = enemyVelocity;
        
        for (int i = 0; i < 5; i++) {
            predictedX = enemyX + Math.sin(enemyHeading) * simVel * timeToHit;
            predictedY = enemyY + Math.cos(enemyHeading) * simVel * timeToHit;
            
            // Recalculate distance and time
            double dist = Math.hypot(predictedX - getX(), predictedY - getY());
            timeToHit = dist / bulletSpeed;
            
            // Decay velocity slightly for better long-range prediction
            if (simVel > 0) simVel *= 0.95;
            else if (simVel < 0) simVel *= 0.95;
        }
        
        // 3. Calculate Gun Angle
        double gunAngle = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(gunAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn);
        
        // 4. Fire if aligned
        if (Math.abs(gunTurn) < 0.1) {
            setFire(bulletPower);
            totalShots++;
        }
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Immediate reaction: Reverse direction and jitter
        moveDir *= -1;
        nextMoveChangeTime = getTime(); // Force immediate change
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        // If we hit a wall, reverse direction immediately
        moveDir *= -1;
        nextMoveChangeTime = getTime();
    }

    /**
     * Normalizes an angle to be between -PI and PI.
     */
    private double normalRelativeAngle(double angle) {
        angle %= (2 * Math.PI);
        if (angle > Math.PI) {
            angle -= 2 * Math.PI;
        }
        if (angle <= -Math.PI) {
            angle += 2 * Math.PI;
        }
        return angle;
    }
}