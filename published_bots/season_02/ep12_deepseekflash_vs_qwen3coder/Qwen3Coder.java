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
    private double lateralDirection = 1;
    private double previousVelocity = 0;
    private int stopCount = 0;
    private int radarDirection = 1;
    private int frameCount = 0;

    public void run() {
        setColors(Color.RED, Color.BLACK, Color.YELLOW);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);
        setAdjustRadarForRobotTurn(true);

        setTurnRadarRightRadians(Double.POSITIVE_INFINITY);

        while (true) {
            if (timeSinceLastScan++ > 30 && getRadarTurnRemaining() < 0.1) {
                setTurnRadarRightRadians(Math.PI * radarDirection);
                radarDirection = -radarDirection;
            }
            
            // Oscillating movement pattern for unpredictability
            if (++frameCount % 50 == 0) {
                lateralDirection = -lateralDirection;
            }
            
            execute();
        }
    }

    public void onScannedRobot(ScannedRobotEvent e) {
        timeSinceLastScan = 0;
        isTracking = true;

        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();

        double energyDiff = enemyEnergy - e.getEnergy();
        enemyEnergy = e.getEnergy();

        double enemyX = getX() + Math.sin(absBearing) * distance;
        double enemyY = getY() + Math.cos(absBearing) * distance;

        // Aggressive bullet power scaling for closeout
        double bulletPower = Math.min(3.0, Math.max(0.1, 500 / distance));
        if (distance < 100) bulletPower = 3.0;
        double bulletSpeed = 20 - 3 * bulletPower;

        // Enhanced linear lead with improved wall smoothing
        double deltaTime = distance / bulletSpeed;
        double predictedX = enemyX + Math.sin(e.getHeadingRadians()) * e.getVelocity() * deltaTime;
        double predictedY = enemyY + Math.cos(e.getHeadingRadians()) * e.getVelocity() * deltaTime;

        // Improved wall smoothing logic
        predictedX = Math.max(18, Math.min(getBattleFieldWidth() - 18, predictedX));
        predictedY = Math.max(18, Math.min(getBattleFieldHeight() - 18, predictedY));

        // Aim at predicted position
        double dx = predictedX - getX();
        double dy = predictedY - getY();
        double targetAngle = Math.atan2(dx, dy);
        double gunTurn = normalRelativeAngle(targetAngle - getGunHeadingRadians());

        setTurnGunRightRadians(gunTurn);

        // Fire more precisely when aligned
        if (Math.abs(gunTurn) < 0.03 && getGunHeat() == 0) {
            setFire(bulletPower);
        }

        // Tight radar lock with alternating sweep
        double radarTurn = normalRelativeAngle(absBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2);

        // Movement improvements
        double enemyAngle = absBearing;
        double relativeAngle = normalRelativeAngle(enemyAngle - getHeadingRadians());

        // Switch direction randomly or on decel
        if (Math.random() < 0.05 || (getVelocity() == 0 && previousVelocity != 0)) {
            lateralDirection = -lateralDirection;
        }

        // Perpendicular movement with oscillation
        setTurnRightRadians(normalRelativeAngle(relativeAngle + Math.PI/2 * lateralDirection));

        // Distance-based drive with energy reaction
        if (energyDiff > 0 && energyDiff <= 3) {
            setAhead((distance > 200 ? 120 : -100) * lateralDirection);
        } else {
            setAhead(100 * lateralDirection);
        }

        // Stop-and-go every 20 ticks
        if (++stopCount % 20 == 0) {
            setAhead(0);
        }

        lastEnemyX = enemyX;
        lastEnemyY = enemyY;
        previousVelocity = getVelocity();
    }

    public void onRobotDeath(RobotDeathEvent e) {
        isTracking = false;
    }

    public void onHitByBullet(HitByBulletEvent e) {
        lateralDirection = -lateralDirection;
        setTurnRightRadians(Math.PI/2 + Math.random() * Math.PI);
        setAhead(120 * lateralDirection);
    }

    public void onHitWall(HitWallEvent e) {
        lateralDirection = -lateralDirection;
        setBack(100);
    }
}