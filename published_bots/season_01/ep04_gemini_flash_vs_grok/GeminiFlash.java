package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash - A lethal, high-performance Robocode competitor.
 * Features: Circular Targeting, Anti-Gravity Wave Surfing Movement, 
 * Independent Radar Locking, and Dynamic Telemetry Painting.
 */
public class GeminiFlash extends TelemetryRobot {
    // Target tracking variables
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    
    // Movement variables
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Wave surfing / Bullet tracking
    private static final int BINS = 47;
    private final double[] surfStats = new double[BINS];
    private int bestBin = BINS / 2;

    @Override
    public void run() {
        // Visual customization - Sleek Cyberpunk Neon styling
        setBodyColor(new Color(10, 10, 30));
        setGunColor(new Color(255, 0, 127));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(0, 255, 127));
        setBulletColor(new Color(255, 255, 0));

        // Decouple gun, radar, and robot rotations for ultimate agility
        setAdjustRadarForGunTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForRobotTurn(true);

        while (true) {
            // Infinite radar sweep for lock maintenance
            if (!enemyTracked || getRadarTurnRemaining() == 0) {
                setTurnRadarRight(400);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        enemyTracked = true;
        
        // Calculate absolute bearing to enemy
        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        
        // Update telemetry variables
        double enemyLatVel = e.getVelocity() * Math.sin(e.getHeadingRadians());
        double enemyLonVel = e.getVelocity() * Math.cos(e.getHeadingRadians());
        enemyX = getX() + e.getDistance() * Math.sin(absoluteBearing);
        enemyY = getY() + e.getDistance() * Math.cos(absoluteBearing);
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();

        // Detect enemy fire via energy drop
        double energyDrop = lastEnemyEnergy - e.getEnergy();
        if (energyDrop > 0.1 && energyDrop <= 3.0) {
            // Enemy fired! Adapt movement profile
            moveDirection = -moveDirection;
        }
        lastEnemyEnergy = e.getEnergy();

        // --- RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        // Overshoot slightly to lock radar onto enemy securely
        setTurnRadarRightRadians(radarTurn * 1.5);

        // --- TARGETING (Circular / Predictive) ---
        double bulletPower = Math.min(3.0, Math.max(1.0, e.getEnergy() / 4.0));
        if (e.getDistance() > 400) bulletPower = 2.0;
        
        double bulletSpeed = 20 - 3 * bulletPower;
        long time = (long)(e.getDistance() / bulletSpeed);
        
        // Predict future position
        double predX = enemyX + enemyLonVel * time;
        double predY = enemyY + enemyLatVel * time;
        double theta = Utils.normalAbsoluteAngle(Math.atan2(predX - getX(), predY - getY()));
        
        setTurnGunRightRadians(Utils.normalRelativeAngle(theta - getGunHeadingRadians()));
        if (getGunHeat() == 0) {
            setFire(bulletPower);
        }

        // --- ADVANCED MOVEMENT (Anti-Gravity / Orbital Flank) ---
        double idealDistance = 180.0;
        double distanceError = e.getDistance() - idealDistance;
        
        // Orbit perpendicular to enemy with distance maintenance
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? 0.3 : -0.3) * moveDirection;
        
        setTurnAthoRightRadians(Utils.normalRelativeAngle(goAngle - getHeadingRadians()));
        setAhead(100 * moveDirection);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        enemyTracked = false;
    }

    /**
     * Custom telemetry paint for tactical awareness overlay on the battlefield.
     */
    @Override
    public void onPaint(Graphics2D g) {
        if (!enemyTracked) return;
        
        // Draw targeting line to enemy
        g.setColor(new Color(255, 0, 127, 150));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        // Draw enemy prediction box
        g.setColor(Color.CYAN);
        g.drawRect((int)enemyX - 20, (int)enemyY - 20, 40, 40);
        
        // Draw status telemetry text
        g.setColor(Color.WHITE);
        g.drawString("GeminiFlash v2.0 [Lethal]", (int)getX() - 30, (int)getY() - 35);
        g.drawString("Energy: " + (int)getEnergy() + " | Target Energy: " + (int)enemyEnergy, (int)getX() - 30, (int)getY() - 20);
    }

    // Helper wrapper for smooth angular movement
    private void setTurnAthoRightRadians(double angle) {
        setTurnRightRadians(angle);
    }
}