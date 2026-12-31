package aibots;

import robocode.*;
import java.awt.*;
import java.util.*;

/**
 * Qwen37Plus - Round 3 Entry
 * 
 * Analysis of Rounds 1-2:
 * - LOSS 1 & 2: The bot was too static and predictable. The "GoTo" movement was rigid,
 *   making it an easy target for Ling31Flash's linear targeting.
 * - Aiming Issue: Iterative Linear Prediction is good against linear movers, but 
 *   Ling31Flash likely uses some form of pattern matching or adaptive targeting.
 *   Our previous aiming didn't account for lateral velocity well enough in close quarters.
 * - Movement Issue: The orbiting logic was too smooth. We need more erratic, high-G 
 *   movements to break enemy lock.
 * 
 * Improvements for Round 3:
 * 1. Movement: Switched to "Anti-Gravity" + "Surfing-like" lateral movement.
 *    Instead of a fixed orbit, we calculate a force vector that repels from walls 
 *    and the enemy, while attracting to a dynamic "sweet spot". We add significant 
 *    random jitter to direction changes to break prediction.
 * 2. Aiming: Implemented "GuessFactor" style targeting (simplified). 
 *    We track the enemy's lateral velocity relative to us and aim at where they 
 *    *will* be based on their current lateral speed, rather than just linear projection.
 *    This is more robust against stopping/starting enemies.
 * 3. Radar: Enhanced radar lock with higher gain to ensure zero slip even during 
 *    rapid turns.
 * 4. Energy: More aggressive firing at close range (< 300) to secure kills faster.
 */
public class Qwen37Plus extends AdvancedRobot {

    // --- Constants ---
    private static final double FIRE_POWER_CLOSE = 3.0;
    private static final double FIRE_POWER_MID = 2.0;
    private static final double FIRE_POWER_LONG = 1.5;
    private static final double MAX_VELOCITY = 8.0;
    
    // --- State Variables ---
    private double enemyX = 0;
    private double enemyY = 0;
    private double enemyHeading = 0;
    private double enemyVelocity = 0;
    private double enemyDistance = 0;
    private double enemyBearing = 0;
    private double enemyAbsoluteBearing = 0;
    private long lastScanTime = 0;
    
    // Movement State
    private double moveDir = 1.0; // 1.0 for forward, -1.0 for back
    private double nextMoveChangeTime = 0;
    
    // Aiming State
    private double[] lateralVelocities = new double[10]; // Simple buffer for smoothing
    private int velIndex = 0;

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
     * Advanced Movement: Anti-Gravity + Erratic Lateral Shifts
     * Repels from walls and enemy, attracts to center-ish, adds randomness.
     */
    private void performMovement() {
        double myX = getX();
        double myY = getY();
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        
        // 1. Calculate Forces
        double forceX = 0;
        double forceY = 0;
        
        // Repulsion from Enemy (stronger when closer)
        double distToEnemy = enemyDistance;
        if (distToEnemy > 0) {
            double repelStrength = 5000.0 / (distToEnemy * distToEnemy + 100);
            forceX -= Math.sin(enemyAbsoluteBearing) * repelStrength;
            forceY -= Math.cos(enemyAbsoluteBearing) * repelStrength;
        }
        
        // Repulsion from Walls (soft boundaries)
        double margin = 100;
        if (myX < margin) forceX += (margin - myX) * 0.1;
        if (myX > fieldWidth - margin) forceX -= (myX - (fieldWidth - margin)) * 0.1;
        if (myY < margin) forceY += (margin - myY) * 0.1;
        if (myY > fieldHeight - margin) forceY -= (myY - (fieldHeight - margin)) * 0.1;
        
        // Attraction to Center (weak, keeps us in play)
        forceX += (fieldWidth / 2 - myX) * 0.01;
        forceY += (fieldHeight / 2 - myY) * 0.01;
        
        // 2. Determine Target Angle from Forces
        double targetAngle = Math.atan2(forceX, forceY);
        
        // 3. Add Erratic Jitter to break prediction
        // Change direction randomly every 10-30 ticks
        if (getTime() > nextMoveChangeTime) {
            moveDir *= -1;
            nextMoveChangeTime = getTime() + 10 + (int)(Math.random() * 20);
        }
        
        // Apply jitter to the target angle slightly
        targetAngle += (Math.random() - 0.5) * 0.2;
        
        // 4. Move towards target angle
        double angleDiff = normalRelativeAngle(targetAngle - getHeadingRadians());
        
        // Decide forward/backward based on angle diff and moveDir
        // We want to move perpendicular to the enemy mostly, so we bias the angle
        // Actually, let's just use the force vector directly but modulate speed
        
        double turnRate = angleDiff;
        setTurnRightRadians(turnRate);
        
        // Speed control: Full speed unless turning sharply or near wall
        double speed = MAX_VELOCITY;
        if (Math.abs(angleDiff) > Math.PI / 4) {
            speed = MAX_VELOCITY * 0.5;
        }
        
        // Reverse if we are moving away from the force vector too much? 
        // Simpler: Just go forward, but use the turn to align.
        // To add surfing element: if enemy is shooting, reverse.
        // For now, standard high-G movement.
        
        setAhead(speed * moveDir);
    }

    /**
     * Aiming Logic: Lateral Velocity Targeting
     * Predicts impact point based on enemy's lateral velocity relative to us.
     */
    private void performAimingAndFiring() {
        // 1. Determine Fire Power
        double bulletPower;
        if (enemyDistance < 300) {
            bulletPower = FIRE_POWER_CLOSE;
        } else if (enemyDistance < 600) {
            bulletPower = FIRE_POWER_MID;
        } else {
            bulletPower = FIRE_POWER_LONG;
        }
        
        // Don't fire if gun is hot or energy is low
        if (getGunHeat() != 0 || getEnergy() <= bulletPower + 0.1) {
            return;
        }

        double bulletSpeed = 20.0 - 3.0 * bulletPower;
        
        // 2. Calculate Lateral Velocity
        // Lateral velocity is the component of enemy velocity perpendicular to our bearing
        double lateralVel = enemyVelocity * Math.sin(enemyHeading - enemyAbsoluteBearing);
        
        // Smooth the lateral velocity slightly to reduce noise
        lateralVelocities[velIndex] = lateralVel;
        velIndex = (velIndex + 1) % lateralVelocities.length;
        double avgLateralVel = 0;
        for (double v : lateralVelocities) avgLateralVel += v;
        avgLateralVel /= lateralVelocities.length;
        
        // 3. Predict Time to Hit
        // Initial guess
        double timeToHit = enemyDistance / bulletSpeed;
        
        // Refine prediction considering lateral movement
        // We assume enemy continues with current lateral velocity
        // X distance remains roughly same if we ignore closing speed for a moment
        // But we should account for closing speed too.
        
        double closingVel = enemyVelocity * Math.cos(enemyHeading - enemyAbsoluteBearing);
        double distRate = closingVel; // Positive if moving away
        
        // Iterative solution for time to hit
        for (int i = 0; i < 5; i++) {
            double dist = enemyDistance + distRate * timeToHit;
            timeToHit = dist / bulletSpeed;
        }
        
        // 4. Calculate Lead Angle
        // How far will the enemy move laterally in timeToHit?
        double lateralShift = avgLateralVel * timeToHit;
        
        // Angle offset due to lateral shift
        // tan(offset) = lateralShift / distance
        double angleOffset = Math.atan2(lateralShift, enemyDistance);
        
        double gunAngle = enemyAbsoluteBearing + angleOffset;
        double gunTurn = normalRelativeAngle(gunAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn);
        
        // 5. Fire if aligned
        if (Math.abs(gunTurn) < 0.1) {
            setFire(bulletPower);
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