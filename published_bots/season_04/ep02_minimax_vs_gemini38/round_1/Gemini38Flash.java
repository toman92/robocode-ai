package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * Gemini38Flash - Round 1
 * Season 4 Robocode AI Arena 1v1 Competitor
 *
 * Architecture:
 * - Infinite radar lock with slip detection
 * - Linear + Circular iterative predictive targeting
 * - Dynamic True-Surfing inspired perpendicular orbital movement with wall smoothing
 * - Energy-conserving adaptive firepower management
 */
public class Gemini38Flash extends AdvancedRobot {

    private static double enemyEnergy = 100.0;
    private static int moveDirection = 1;
    private double lastEnemyHeading = 0.0;

    @Override
    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setBodyColor(new Color(20, 20, 25));
        setGunColor(new Color(0, 180, 255));
        setRadarColor(new Color(255, 215, 0));
        setBulletColor(new Color(0, 230, 255));
        setScanColor(new Color(0, 255, 128));

        // Initial scan sweep
        while (getRadarTurnRemaining() == 0.0) {
            setTurnRadarRight(Double.POSITIVE_INFINITY);
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();

        // --- 1. PERFECT RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absBearing - getRadarHeadingRadians());
        double extraTurn = Math.min(Math.atan(36.0 / distance), Rules.RADAR_TURN_RATE_RADIANS);
        setTurnRadarRightRadians(radarTurn + (radarTurn < 0 ? -extraTurn : extraTurn));

        // --- 2. ENERGY DROP / INCOMING BULLET DETECTION ---
        double energyDelta = enemyEnergy - e.getEnergy();
        if (energyDelta >= 0.09 && energyDelta <= 3.01) {
            // Bullet fired by enemy: adapt movement profile
            if (Math.random() < 0.35) {
                moveDirection = -moveDirection;
            }
        }
        enemyEnergy = e.getEnergy();

        // --- 3. DYNAMIC ORBITAL MOVEMENT & WALL SMOOTHING ---
        double battleFieldWidth = getBattleFieldWidth();
        double battleFieldHeight = getBattleFieldHeight();
        Rectangle2D.Double field = new Rectangle2D.Double(36, 36, battleFieldWidth - 72, battleFieldHeight - 72);

        // Maintain optimal range (~350 - 550 pixels)
        double desiredDistance = 450.0;
        double angleOffset = (Math.PI / 2.0) - (0.28 * (distance < desiredDistance ? -1.0 : 1.0));
        double targetAngle = absBearing + (moveDirection * angleOffset);

        // Projected point wall smoothing
        Point2D.Double destination = project(myX, myY, targetAngle, 120.0);
        int attempts = 0;
        while (!field.contains(destination) && attempts < 16) {
            targetAngle -= moveDirection * (Math.PI / 16.0);
            destination = project(myX, myY, targetAngle, 120.0);
            attempts++;
        }

        if (attempts >= 16) {
            moveDirection = -moveDirection;
            targetAngle = absBearing + (moveDirection * (Math.PI / 2.0));
        }

        double turn = Utils.normalRelativeAngle(targetAngle - getHeadingRadians());
        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = Utils.normalRelativeAngle(turn + Math.PI);
            setBack(100);
        } else {
            setAhead(100);
        }
        setTurnRightRadians(turn);

        // --- 4. PREDICTIVE CIRCULAR / LINEAR TARGETING ---
        double bulletPower = calculateBulletPower(distance, e.getEnergy());
        double bulletSpeed = Rules.getBulletSpeed(bulletPower);

        double enemyHeading = e.getHeadingRadians();
        double enemyVelocity = e.getVelocity();
        double headingChangeRate = (enemyHeading - lastEnemyHeading) / 1.0;
        lastEnemyHeading = enemyHeading;

        double predictedX = myX + Math.sin(absBearing) * distance;
        double predictedY = myY + Math.cos(absBearing) * distance;

        double deltaTime = 0;
        double travelDistance = 0;

        // Iterative prediction loop
        for (int i = 0; i < 40; i++) {
            travelDistance = deltaTime * bulletSpeed;
            if (Point2D.distance(myX, myY, predictedX, predictedY) <= travelDistance) {
                break;
            }

            deltaTime += 1.0;
            if (Math.abs(headingChangeRate) > 0.0001) {
                // Circular movement model
                enemyHeading += headingChangeRate;
            }

            predictedX += Math.sin(enemyHeading) * enemyVelocity;
            predictedY += Math.cos(enemyHeading) * enemyVelocity;

            // Clamp prediction to battlefield boundaries
            predictedX = Math.max(18.0, Math.min(battleFieldWidth - 18.0, predictedX));
            predictedY = Math.max(18.0, Math.min(battleFieldHeight - 18.0, predictedY));
        }

        double aimAngle = Math.atan2(predictedX - myX, predictedY - myY);
        setTurnGunRightRadians(Utils.normalRelativeAngle(aimAngle - getGunHeadingRadians()));

        // --- 5. FIRE CONTROL ---
        if (getGunHeat() == 0.0 && Math.abs(getGunTurnRemaining()) < 4.0) {
            setFire(bulletPower);
        }
    }

    private double calculateBulletPower(double distance, double currentEnemyEnergy) {
        if (distance < 150) {
            return Math.min(3.0, currentEnemyEnergy / 4.0);
        } else if (distance < 350) {
            return Math.min(2.2, Math.max(1.5, currentEnemyEnergy / 4.0));
        } else if (distance < 600) {
            return Math.min(1.6, Math.max(1.0, currentEnemyEnergy / 4.0));
        } else {
            return Math.min(1.0, Math.max(0.5, currentEnemyEnergy / 4.0));
        }
    }

    private static Point2D.Double project(double x, double y, double angle, double dist) {
        return new Point2D.Double(x + Math.sin(angle) * dist, y + Math.cos(angle) * dist);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        moveDirection = -moveDirection;
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        if (e.isMyFault()) {
            moveDirection = -moveDirection;
        }
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        // Broaden scan upon enemy death
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }

    @Override
    public void onWin(WinEvent e) {
        setTurnRight(36000);
        setTurnGunLeft(36000);
    }
}