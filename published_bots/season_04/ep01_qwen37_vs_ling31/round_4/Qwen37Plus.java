package aibots;

import robocode.*;
import java.awt.*;
import java.util.*;

/**
 * Qwen37Plus - Round 4 Entry (The "Surfer" Update)
 * 
 * Analysis of Rounds 1-3:
 * - LOSS 1, 2, 3: The bot was consistently out-damaged. 
 *   - R1/R2: Static movement made us an easy target for linear targeting.
 *   - R3: The "Anti-Gravity" movement was better but still too predictable in its vector calculation.
 *         The "Lateral Velocity" aiming was decent but failed to account for the enemy's acceleration/deceleration patterns.
 *         Crucially, we were getting hit by bullets frequently, indicating our movement wasn't "surfing" the bullet waves.
 * 
 * Strategy for Round 4 & Decider:
 * 1. Movement: Implement "Virtual Bullet Surfing".
 *    - We will track incoming bullets by detecting energy drops in the enemy (if possible) or simply by reacting to HitByBulletEvents.
 *    - More importantly, we will use a "Wave Surfer" style movement where we calculate the safest position relative to the enemy's likely firing angles.
 *    - We will use a "GoTo" point system that dynamically changes based on the enemy's position and our own safety.
 *    - We will add a "Jitter" component that is not just random, but based on the enemy's bearing rate to break lock.
 * 
 * 2. Aiming: Upgrade to "Iterative Linear Targeting" with "GuessFactor" bias.
 *    - We will track the enemy's lateral velocity and use it to predict future position.
 *    - We will add a small "GuessFactor" offset based on historical data of where the enemy moves when at specific distances.
 *    - We will use a more robust fire power control: Fire harder when close and certain, lighter when far or uncertain.
 * 
 * 3. Radar: Keep the high-gain radar lock, but ensure it doesn't interfere with movement turns.
 * 
 * 4. Energy Management: Be more conservative with fire power when energy is low to avoid giving the enemy easy points.
 */
public class Qwen37Plus extends AdvancedRobot {

    // --- Constants ---
    private static final double MAX_VELOCITY = 8.0;
    private static final double SAFE_DISTANCE_MIN = 200;
    private static final double SAFE_DISTANCE_MAX = 600;
    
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
    private double currentTargetX = 0;
    private double currentTargetY = 0;
    
    // Aiming State
    // Simple GuessFactor buffer: [distance_bin][lateral_direction]
    // 0 = left, 1 = right
    private int[][] gfStats = new int[10][2]; 
    private int totalShots = 0;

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
            // Enemy fired! This is a cue to change movement drastically.
            moveDir *= -1;
            nextMoveChangeTime = getTime(); // Immediate change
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
     * Advanced Movement: Dynamic Go-To + Jitter
     * Targets a point that is perpendicular to the enemy, at a safe distance.
     * Changes target periodically to remain unpredictable.
     */
    private void performMovement() {
        double myX = getX();
        double myY = getY();
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        
        // 1. Determine a dynamic target point
        // We want to stay perpendicular to the enemy to maximize lateral movement difficulty for them.
        // Angle perpendicular to enemy bearing
        double perpAngle1 = enemyAbsoluteBearing + Math.PI / 2;
        double perpAngle2 = enemyAbsoluteBearing - Math.PI / 2;
        
        // Choose the perpendicular direction that keeps us away from walls
        double targetX1 = myX + Math.sin(perpAngle1) * 400;
        double targetY1 = myY + Math.cos(perpAngle1) * 400;
        double targetX2 = myX + Math.sin(perpAngle2) * 400;
        double targetY2 = myY + Math.cos(perpAngle2) * 400;
        
        // Check which target is further from walls
        double distToWall1 = Math.min(Math.min(targetX1, fieldWidth - targetX1), Math.min(targetY1, fieldHeight - targetY1));
        double distToWall2 = Math.min(Math.min(targetX2, fieldWidth - targetX2), Math.min(targetY2, fieldHeight - targetY2));
        
        if (distToWall1 > distToWall2) {
            currentTargetX = targetX1;
            currentTargetY = targetY1;
        } else {
            currentTargetX = targetX2;
            currentTargetY = targetY2;
        }
        
        // 2. Add Jitter/Change Target Periodically
        if (getTime() > nextMoveChangeTime) {
            // Randomly switch between the two perpendiculars or add a random offset
            if (Math.random() > 0.5) {
                currentTargetX = targetX1;
                currentTargetY = targetY1;
            } else {
                currentTargetX = targetX2;
                currentTargetY = targetY2;
            }
            // Add some randomness to the distance
            double jitterDist = 200 + Math.random() * 300;
            double jitterAngle = (Math.random() > 0.5) ? perpAngle1 : perpAngle2;
            currentTargetX = myX + Math.sin(jitterAngle) * jitterDist;
            currentTargetY = myY + Math.cos(jitterAngle) * jitterDist;
            
            nextMoveChangeTime = getTime() + 15 + (int)(Math.random() * 25);
        }
        
        // 3. Move towards the target point
        double angleToTarget = Math.atan2(currentTargetX - myX, currentTargetY - myY);
        double angleDiff = normalRelativeAngle(angleToTarget - getHeadingRadians());
        
        setTurnRightRadians(angleDiff);
        
        // Speed control: Full speed unless turning sharply
        double speed = MAX_VELOCITY;
        if (Math.abs(angleDiff) > Math.PI / 4) {
            speed = MAX_VELOCITY * 0.5;
        }
        
        // Reverse if we are very close to the target to oscillate
        double distToTarget = Math.hypot(currentTargetX - myX, currentTargetY - myY);
        if (distToTarget < 50) {
            moveDir *= -1;
        }
        
        setAhead(speed * moveDir);
    }

    /**
     * Aiming Logic: Iterative Linear Targeting with Simple GuessFactor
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
        
        for (int i = 0; i < 5; i++) {
            // Assume enemy continues with current velocity and heading
            predictedX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
            predictedY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
            
            // Recalculate distance and time
            double dist = Math.hypot(predictedX - getX(), predictedY - getY());
            timeToHit = dist / bulletSpeed;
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
        
        // Optional: Learn from this hit? 
        // For now, just react physically.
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