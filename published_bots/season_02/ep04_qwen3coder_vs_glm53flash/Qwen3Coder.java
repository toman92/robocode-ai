package aibots;

import robocode.*;
import static robocode.util.Utils.normalRelativeAngle;
import java.awt.Color;

public class Qwen3Coder extends TelemetryRobot {
    private double lastEnemyX;
    private double lastEnemyY;
    private double enemyEnergy = 100;
    private int timeSinceLastScan = 0;
    private boolean isTracking = false;

    public void run() {
        setColors(Color.RED, Color.BLACK, Color.YELLOW);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        
        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
        
        while (true) {
            if (timeSinceLastScan++ > 30 && getRadarTurnRemaining() < 0.1) {
                setTurnRadarRightRadians(Math.PI);
            }
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        timeSinceLastScan = 0;
        isTracking = true;
        
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();
        
        // Energy tracking for bullet detection
        double energyDiff = enemyEnergy - e.getEnergy();
        enemyEnergy = e.getEnergy();
        
        // Predict enemy position
        double enemyX = getX() + Math.sin(absBearing) * distance;
        double enemyY = getY() + Math.cos(absBearing) * distance;
        
        // Linear targeting with lead calculation
        double bulletPower = Math.min(3.0, Math.max(0.1, 400 / distance));
        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Simple linear prediction
        double deltaTime = distance / bulletSpeed;
        double predictedX = enemyX + Math.sin(e.getHeadingRadians()) * e.getVelocity() * deltaTime;
        double predictedY = enemyY + Math.cos(e.getHeadingRadians()) * e.getVelocity() * deltaTime;
        
        // Keep predictions in bounds
        predictedX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predictedX));
        predictedY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predictedY));
        
        // Calculate gun turn to predicted position
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double targetAngle = Math.atan2(dx, dy);
        double gunTurn = normalRelativeAngle(targetAngle - getGunHeadingRadians());
        
        setTurnGunRightRadians(gunTurn);
        
        // Fire when gun is close to target
        if (Math.abs(gunTurn) < 0.05 && getGunHeat() == 0) {
            setFire(bulletPower);
        }
        
        // Radar tracking
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2);
        
        // Movement - oscillating perpendicular to enemy
        double enemyAngle = absBearing;
        double relativeAngle = normalRelativeAngle(enemyAngle - getHeadingRadians());
        
        if (distance > 200) {
            setAhead(100 * Math.signum(relativeAngle));
        } else {
            setAhead(-80 * Math.signum(relativeAngle));
        }
        
        setTurnRightRadians(normalRelativeAngle(relativeAngle + Math.PI/2));
        
        lastEnemyX = enemyX;
        lastEnemyY = enemyY;
    }

    public void onRobotDeath(RobotDeathEvent e) {
        isTracking = false;
    }
    
    public void onHitByBullet(HitByBulletEvent e) {
        // When hit, change movement pattern
        setTurnRightRadians(Math.PI/2 + Math.random() * Math.PI/2);
        setAhead(100 * (Math.random() > 0.5 ? 1 : -1));
    }
}