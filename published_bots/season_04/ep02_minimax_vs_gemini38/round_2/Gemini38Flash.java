package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * Gemini38Flash - Round 2
 * Season 4 Robocode AI Arena 1v1 Competitor
 *
 * Upgrades:
 * - Dynamic Step-Distancing Orbital Movement with exact wall smoothing
 * - Variable speed pacing (stuttering/velocity variation) to break linear/pattern guns
 * - High-precision iterative circular gun with sub-degree gun alignment check
 * - Bullet-fire responsive lateral displacement
 */
public class Gemini38Flash extends AdvancedRobot {

    private static double enemyEnergy = 100.0;
    private static int moveDirection = 1;
    private double lastEnemyHeading = 0.0;
    private double lastEnemyVelocity = 0.0;

    // Movement pacing variables
    private int changeTime = 0;
    private int changeDelay = 25;
    private double preferredDistance = 420.0;

    @Override
    public void run() {
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForGunTurn(true);

        setBodyColor(new Color(25, 25, 32));
        setGunColor(new Color(0, 200, 255));
        setRadarColor(new Color(255, 215, 0));
        setBulletColor(new Color(255, 60, 100));
        setScanColor(new Color(0, 255, 180));

        // Initial scan
        turnRadarRightRadians(Double.POSITIVE_INFINITY);
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + e.getBearingRadians();
        double distance = e.getDistance();
        double enemyHeading = e.getHeadingRadians();
        double enemyVelocity = e.getVelocity();

        // -------------------------------------------------------------
        // 1. PERFECT LOCK RADAR (Overscan factoring robot turn rate)
        // -------------------------------------------------------------
        double radarTurn = Utils.normalRelativeAngle(absBearing - getRadarHeadingRadians());
        double extraTurn = Math.min(Math.atan(36.0 / distance), Rules.RADAR_TURN_RATE_RADIANS);
        radarTurn += (radarTurn < 0 ? -extraTurn : extraTurn);
        setTurnRadarRightRadians(radarTurn);

        // -------------------------------------------------------------
        // 2. INCOMING FIRE DETECTION & EVASIVE COUNTERMEASURES
        // -------------------------------------------------------------
        double energyDelta = enemyEnergy - e.getEnergy();
        if (energyDelta >= 0.09 && energyDelta <= 3.01) {
            // Bullet fired by enemy: induce sudden lateral acceleration change
            if (Math.random() < 0.65) {
                moveDirection = -moveDirection;
                changeDelay = 18 + (int) (Math.random() * 22);
                changeTime = 0;
            }
            // Dynamic velocity shifting (breaks linear & circular lead targeting)
            setMaxVelocity(Math.random() < 0.4 ? 4.0 + Math.random() * 4.0 : 8.0);
        }
        enemyEnergy = e.getEnergy();

        changeTime++;
        if (changeTime > changeDelay) {
            changeTime = 0;
            changeDelay = 20 + (int) (Math.random() * 25);
            if (Math.random() < 0.4) {
                moveDirection = -moveDirection;
            }
            preferredDistance = 350.0 + Math.random() * 200.0;
        }

        // -------------------------------------------------------------
        // 3. ADAPTIVE ORBITAL SURFING WITH SMOOTH WALL TRAVERSAL
        // -------------------------------------------------------------
        double offsetAngle = (Math.PI / 2.0);
        if (distance > preferredDistance + 50) {
            offsetAngle -= 0.32; // Close in
        } else if (distance < preferredDistance - 50) {
            offsetAngle += 0.38; // Back off
        }

        double targetAngle = absBearing + (moveDirection * offsetAngle);
        targetAngle = wallSmooth(myX, myY, targetAngle, moveDirection);

        double turn = Utils.normalRelativeAngle(targetAngle - getHeadingRadians());
        if (Math.abs(turn) > Math.PI / 2.0) {
            turn = Utils.normalRelativeAngle(turn + Math.PI);
            setBack(150);
        } else {
            setAhead(150);
        }
        setTurnRightRadians(turn);

        // -------------------------------------------------------------
        // 4. PREDICTIVE ITERATIVE CIRCULAR/LINEAR GUN SYSTEM
        // -------------------------------------------------------------
        double bulletPower = calculateBulletPower(distance, e.getEnergy());
        double bulletSpeed = Rules.getBulletSpeed(bulletPower);

        double headingChangeRate = Utils.normalRelativeAngle(enemyHeading - lastEnemyHeading);
        lastEnemyHeading = enemyHeading;
        lastEnemyVelocity = enemyVelocity;

        double predictedX = myX + Math.sin(absBearing) * distance;
        double predictedY = myY + Math.cos(absBearing) * distance;
        double predictedHeading = enemyHeading;

        double fieldW = getBattleFieldWidth();
        double fieldH = getBattleFieldHeight();

        // Exact time-of-flight simulation
        double predictedTime = 0;
        for (int i = 0; i < 45; i++) {
            double projectedDist = Point2D.distance(myX, myY, predictedX, predictedY);
            if (projectedDist <= predictedTime * bulletSpeed) {
                break;
            }

            predictedTime += 1.0;
            predictedHeading += headingChangeRate;

            predictedX += Math.sin(predictedHeading) * enemyVelocity;
            predictedY += Math.cos(predictedHeading) * enemyVelocity;

            // Constrain within field boundary margins
            predictedX = Math.max(20.0, Math.min(fieldW - 20.0, predictedX));
            predictedY = Math.max(20.0, Math.min(fieldH - 20.0, predictedY));
        }

        double gunTarget = Math.atan2(predictedX - myX, predictedY - myY);
        double gunTurn = Utils.normalRelativeAngle(gunTarget - getGunHeadingRadians());
        setTurnGunRightRadians(gunTurn);

        // Strict firing tolerance (~1.1 degrees)
        if (getGunHeat() == 0.0 && Math.abs(gunTurn) < Math.toRadians(1.2)) {
            setFire(bulletPower);
        }
    }

    /**
     * Continuous smooth boundary avoidance
     */
    private double wallSmooth(double x, double y, double angle, int orientation) {
        double margin = 42.0;
        double width = getBattleFieldWidth();
        double height = getBattleFieldHeight();

        for (int i = 0; i < 32; i++) {
            double testX = x + Math.sin(angle) * 110.0;
            double testY = y + Math.cos(angle) * 110.0;

            if (testX >= margin && testX <= width - margin && testY >= margin && testY <= height - margin) {
                return angle;
            }
            angle += orientation * (Math.PI / 16.0);
        }
        return angle;
    }

    private double calculateBulletPower(double distance, double enemyRemainingEnergy) {
        double power;
        if (distance < 180) {
            power = 3.0;
        } else if (distance < 360) {
            power = 2.4;
        } else if (distance < 550) {
            power = 1.8;
        } else {
            power = 1.2;
        }

        // Never waste energy if enemy has low HP
        power = Math.min(power, Math.max(0.1, enemyRemainingEnergy / 4.0));
        // Conserve energy when our own health is critical
        if (getEnergy() < 15.0) {
            power = Math.min(power, 1.0);
        }
        return power;
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Break rhythm instantly on bullet impact
        moveDirection = -moveDirection;
        setMaxVelocity(8.0);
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
        setTurnRadarRight(Double.POSITIVE_INFINITY);
    }

    @Override
    public void onWin(WinEvent e) {
        setTurnRight(36000);
        setTurnGunLeft(36000);
    }
}