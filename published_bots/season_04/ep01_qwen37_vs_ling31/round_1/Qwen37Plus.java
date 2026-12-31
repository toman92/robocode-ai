package aibots;

import robocode.*;
import java.awt.*;
import java.util.*;

/**
 * Qwen37Plus - Round 1 Entry
 * A competitive 1v1 AdvancedRobot focusing on predictive aiming, 
 * wave surfing-inspired movement, and efficient energy management.
 */
public class Qwen37Plus extends AdvancedRobot {

    // --- Constants & Configuration ---
    private static final double FIRE_POWER_MIN = 0.1;
    private static final double FIRE_POWER_MAX = 3.0;
    private static final double MOVE_SPEED = 8.0;
    
    // --- State Variables ---
    private double enemyHeading = 0;
    private double enemyVelocity = 0;
    private double enemyDistance = 0;
    private double enemyBearing = 0;
    private double enemyAbsoluteBearing = 0;
    private long lastScanTime = 0;
    private int direction = 1; // Movement direction: 1 or -1
    private double nextChangeTime = 0;
    
    // For predictive aiming
    private double bulletSpeed = 0;
    private double predictedX = 0;
    private double predictedY = 0;

    @Override
    public void run() {
        // Initial setup
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);
        setColors(Color.BLACK, Color.RED, Color.ORANGE);
        
        // Infinite loop for radar locking
        while (true) {
            turnRadarRightRadians(Double.POSITIVE_INFINITY);
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        lastScanTime = getTime();
        
        // Update enemy data
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyDistance = e.getDistance();
        enemyBearing = e.getBearingRadians();
        enemyAbsoluteBearing = getHeadingRadians() + enemyBearing;
        
        // Lock radar on enemy
        double offset = e.getBearingRadians();
        setTurnRadarLeftRadians(offset * 2); // Aggressive lock
        
        // Execute combat logic
        performMovement(e);
        performAimingAndFiring(e);
        
        execute();
    }

    /**
     * Movement Logic: Simple Wall Avoidance + Lateral Movement
     * Attempts to stay perpendicular to the enemy while avoiding walls.
     */
    private void performMovement(ScannedRobotEvent e) {
        double absBearing = enemyAbsoluteBearing;
        
        // Calculate desired position relative to enemy (perpendicular)
        // We want to move along the arc around the enemy
        double goAngle = absBearing + Math.PI / 2 * direction;
        
        // Check wall distance to decide if we need to reverse or adjust
        double myX = getX();
        double myY = getY();
        double battleFieldWidth = getBattleFieldWidth();
        double battleFieldHeight = getBattleFieldHeight();
        
        // Predict future position slightly to avoid hitting walls
        double nextX = myX + Math.sin(goAngle) * MOVE_SPEED * 10;
        double nextY = myY + Math.cos(goAngle) * MOVE_SPEED * 10;
        
        boolean nearWall = false;
        if (nextX < 50 || nextX > battleFieldWidth - 50 || 
            nextY < 50 || nextY > battleFieldHeight - 50) {
            nearWall = true;
        }
        
        // Change direction periodically or if near wall
        if (getTime() > nextChangeTime || nearWall) {
            direction *= -1;
            nextChangeTime = getTime() + (long)(Math.random() * 40 + 20);
        }
        
        // Set movement
        setTurnRightRadians(normalRelativeAngle(goAngle - getHeadingRadians()));
        setAhead(MOVE_SPEED * 10); // Move in the calculated direction
        
        // If very close, back up to maintain distance
        if (enemyDistance < 150) {
             setBack(MOVE_SPEED * 5);
        }
    }

    /**
     * Aiming Logic: Linear Prediction
     * Calculates where the enemy will be when the bullet arrives.
     */
    private void performAimingAndFiring(ScannedRobotEvent e) {
        // 1. Determine Fire Power based on distance
        // Closer = higher power (easier hit), Farther = lower power (save energy)
        double firePower = Math.min(FIRE_POWER_MAX, Math.max(FIRE_POWER_MIN, 
                (400 / enemyDistance) * 1.5));
        
        // 2. Calculate Bullet Speed
        bulletSpeed = 20.0 - 3.0 * firePower;
        
        // 3. Predict Enemy Position
        // Time until bullet hits
        double timeToHit = enemyDistance / bulletSpeed;
        
        // Simple linear prediction: assume enemy continues current velocity/heading
        double futureX = getX() + Math.sin(enemyAbsoluteBearing) * enemyDistance 
                       + Math.sin(enemyHeading) * enemyVelocity * timeToHit;
        double futureY = getY() + Math.cos(enemyAbsoluteBearing) * enemyDistance 
                       + Math.cos(enemyHeading) * enemyVelocity * timeToHit;
        
        // 4. Calculate Angle to Future Position
        double angleToTarget = Math.atan2(futureX - getX(), futureY - getY());
        
        // 5. Turn Gun
        double gunTurn = normalRelativeAngle(angleToTarget - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);
        
        // 6. Fire if gun is roughly aligned
        if (Math.abs(gunTurn) < 0.1) {
            setFire(firePower);
        }
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // React to being hit: change direction immediately to throw off enemy aim
        direction *= -1;
        nextChangeTime = getTime() + 10; // Force a quick re-evaluation
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        // Reverse direction if we hit a wall
        direction *= -1;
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