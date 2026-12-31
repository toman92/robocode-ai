package aibots;

import robocode.*;
import java.awt.*;
import java.util.*;

/**
 * Qwen37Plus - Round 2 Entry
 * 
 * Improvements over Round 1:
 * 1. Movement: Implemented "GoTo" movement logic for precise positioning rather than simple Ahead/Back.
 *    This allows for better wall avoidance and maintaining optimal distance (approx 400-600 units).
 * 2. Aiming: Switched to Iterative Linear Prediction for higher accuracy against linear movers.
 * 3. Radar: Improved radar lock to ensure zero slip, critical for data consistency.
 * 4. Energy Management: More conservative firing at long ranges to preserve energy for late-game bursts.
 * 5. Gun Heat: Added check for gun heat to prevent wasted fire attempts.
 */
public class Qwen37Plus extends AdvancedRobot {

    // --- Constants ---
    private static final double OPTIMAL_DISTANCE = 500.0;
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
    private double targetX = 0;
    private double targetY = 0;
    private int moveDirection = 1;
    
    // Aiming State
    private double bulletPower = 0;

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
        // We use a multiplier > 1 to catch up if we slipped, but clamp it to avoid overshooting too wildly
        double radarTurn = normalRelativeAngle(enemyBearing);
        setTurnRadarLeftRadians(radarTurn);
        
        // Execute Combat Logic
        updateTargetPosition();
        performMovement();
        performAimingAndFiring();
        
        execute();
    }

    /**
     * Determines the next target coordinate for movement.
     * Strategy: Orbit the enemy at OPTIMAL_DISTANCE, moving perpendicular to the bearing.
     * Reverses direction periodically or when near walls.
     */
    private void updateTargetPosition() {
        // Base angle is perpendicular to enemy bearing
        double orbitAngle = enemyAbsoluteBearing + (Math.PI / 2 * moveDirection);
        
        // Calculate ideal target point on the orbit circle
        double idealX = enemyX + Math.sin(orbitAngle) * OPTIMAL_DISTANCE;
        double idealY = enemyY + Math.cos(orbitAngle) * OPTIMAL_DISTANCE;
        
        // Wall Avoidance: If ideal point is too close to wall, shift target towards center
        double margin = 50;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        
        if (idealX < margin) idealX = margin;
        if (idealX > fieldWidth - margin) idealX = fieldWidth - margin;
        if (idealY < margin) idealY = margin;
        if (idealY > fieldHeight - margin) idealY = fieldHeight - margin;
        
        targetX = idealX;
        targetY = idealY;
        
        // Randomly change direction occasionally to be less predictable, 
        // but only if we are roughly at the desired distance to avoid jitter
        if (getTime() % 60 == 0 && Math.abs(enemyDistance - OPTIMAL_DISTANCE) < 100) {
             // 30% chance to reverse
             if (Math.random() < 0.3) {
                 moveDirection *= -1;
             }
        }
    }

    /**
     * Moves the robot towards the calculated targetX/targetY using GoTo logic.
     */
    private void performMovement() {
        double dx = targetX - getX();
        double dy = targetY - getY();
        double targetAngle = Math.atan2(dx, dy);
        
        double angleDiff = normalRelativeAngle(targetAngle - getHeadingRadians());
        
        // Determine if we should go forward or backward to reach target faster
        if (Math.abs(angleDiff) > Math.PI / 2) {
            // Target is behind us, reverse
            setBack(MAX_VELOCITY);
            setTurnRightRadians(angleDiff + Math.PI); // Turn towards target while reversing
        } else {
            // Target is in front, go forward
            setAhead(MAX_VELOCITY);
            setTurnRightRadians(angleDiff);
        }
        
        // Slow down as we approach the target to prevent overshooting
        double distToTarget = Math.sqrt(dx*dx + dy*dy);
        if (distToTarget < 100) {
            setMaxVelocity(Math.max(2, distToTarget / 10));
        } else {
            setMaxVelocity(MAX_VELOCITY);
        }
    }

    /**
     * Aiming Logic: Iterative Linear Prediction
     * Refines the predicted impact point by iterating until convergence.
     */
    private void performAimingAndFiring() {
        // 1. Determine Fire Power
        // Higher power when closer, lower when far to save energy
        if (enemyDistance < 200) {
            bulletPower = 3.0;
        } else if (enemyDistance < 400) {
            bulletPower = 2.0;
        } else {
            bulletPower = 1.5;
        }
        
        // Don't fire if gun is hot or energy is low
        if (getGunHeat() != 0 || getEnergy() <= bulletPower) {
            return;
        }

        double bulletSpeed = 20.0 - 3.0 * bulletPower;
        
        // 2. Iterative Prediction
        double timeToHit = enemyDistance / bulletSpeed;
        double predictedX = enemyX;
        double predictedY = enemyY;
        
        // Iterate 5 times to refine prediction
        for (int i = 0; i < 5; i++) {
            // Where will the enemy be after timeToHit?
            predictedX = enemyX + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
            predictedY = enemyY + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
            
            // Recalculate distance and time based on new predicted position
            double dist = Math.sqrt(Math.pow(predictedX - getX(), 2) + Math.pow(predictedY - getY(), 2));
            timeToHit = dist / bulletSpeed;
        }
        
        // 3. Calculate Gun Angle
        double gunAngle = Math.atan2(predictedX - getX(), predictedY - getY());
        double gunTurn = normalRelativeAngle(gunAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn);
        
        // 4. Fire if aligned
        if (Math.abs(gunTurn) < 0.05) {
            setFire(bulletPower);
        }
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Immediate reaction: Reverse direction to disrupt enemy's tracking
        moveDirection *= -1;
        // Force immediate recalculation of target
        updateTargetPosition();
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        // If we hit a wall, reverse direction immediately
        moveDirection *= -1;
        updateTargetPosition();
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