package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash v5.0 - Ultimate Vengeance Edition
 * Upgraded with enhanced anti-gravity oscillation, precise lateral dodging,
 * adaptive linear/circular targeting, and solid wall-smoothing mechanics.
 */
public class GeminiFlash extends TelemetryRobot {
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Smooth navigation & dodging state
    private int dodgeTimer = 0;
    private double lastEnemyHeading = 0.0;

    @Override
    public void run() {
        setBodyColor(new Color(15, 15, 40));
        setGunColor(new Color(255, 20, 147));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(0, 255, 127));
        setBulletColor(new Color(255, 255, 0));

        setAdjustRadarForGunTurn(true);
        setAdjustGunForRobotTurn(true);
        setAdjustRadarForRobotTurn(true);

        while (true) {
            if (!enemyTracked || getRadarTurnRemaining() == 0) {
                setTurnRadarRight(400);
            }
            execute();
        }
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        enemyTracked = true;
        enemyEnergy = e.getEnergy();
        
        double absoluteBearing = getHeadingRadians() + e.getBearingRadians();
        double enemyLatVel = e.getVelocity() * Math.sin(e.getHeadingRadians());
        double enemyLonVel = e.getVelocity() * Math.cos(e.getHeadingRadians());
        
        enemyX = getX() + e.getDistance() * Math.sin(absoluteBearing);
        enemyY = getY() + e.getDistance() * Math.cos(absoluteBearing);
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();

        // Enhanced Fire Detection & Aggressive Dodge Trigger
        double energyDrop = lastEnemyEnergy - enemyEnergy;
        if (energyDrop > 0.05 && energyDrop <= 3.0) {
            // Randomize or reverse direction sharply when enemy fires to break wiggles
            moveDirection = (Math.random() > 0.3) ? -moveDirection : moveDirection;
        }
        lastEnemyEnergy = enemyEnergy;

        // Periodic random jitter to counter targeting algorithms
        dodgeTimer++;
        if (dodgeTimer > 25 + Math.random() * 20) {
            if (Math.random() < 0.4) {
                moveDirection = -moveDirection;
            }
            dodgeTimer = 0;
        }

        // --- RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 1.9);

        // --- IMPROVED TARGETING (Adaptive Linear/Circular) ---
        double bulletPower = 2.5;
        if (e.getDistance() > 500) bulletPower = 1.9;
        if (e.getDistance() < 150) bulletPower = 3.0;
        if (getEnergy() < 15) bulletPower = 1.0;

        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Iterative prediction for higher accuracy against moving targets
        double predX = enemyX;
        double predY = enemyY;
        double changeHeading = enemyHeading - lastEnemyHeading;
        lastEnemyHeading = enemyHeading;
        
        double simX = enemyX;
        double simY = enemyY;
        double simHeading = enemyHeading;
        
        for (int i = 0; i < 12; i++) {
            double simDist = Point2D_distance(getX(), getY(), simX, simY);
            if (simDist / bulletSpeed <= i) break;
            simHeading += changeHeading;
            simX += Math.sin(simHeading) * enemyVelocity;
            simY += Math.cos(simHeading) * enemyVelocity;
            predX = simX;
            predY = simY;
        }

        double theta = Utils.normalAbsoluteAngle(Math.atan2(predX - getX(), predY - getY()));
        setTurnGunRightRadians(Utils.normalRelativeAngle(theta - getGunHeadingRadians()));
        
        if (getGunHeat() == 0 && getEnergy() > 1.0) {
            setFire(bulletPower);
        }

        // --- ANTI-GRAVITY & WALL SMOOTHING MOVEMENT ---
        double idealDistance = 220.0;
        double distanceError = e.getDistance() - idealDistance;
        
        // Perpendicular orbital movement with breathing room
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? 0.4 : -0.4) * moveDirection;
        
        // Add repulsive force from walls so we don't get trapped
        double margin = 60;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double repX = 0, repY = 0;
        
        if (getX() < margin) repX += 1.5 / (getX() + 1);
        if (getX() > fieldWidth - margin) repX -= 1.5 / (fieldWidth - getX() + 1);
        if (getY() < margin) repY += 1.5 / (getY() + 1);
        if (getY() > fieldHeight - margin) repY -= 1.5 / (fieldHeight - getY() + 1);
        
        if (repX != 0 || repY != 0) {
            goAngle = Math.atan2(Math.sin(goAngle) + repX, Math.cos(goAngle) + repY);
        }

        double angleToTurn = Utils.normalRelativeAngle(goAngle - getHeadingRadians());
        if (Math.abs(angleToTurn) > Math.PI / 2) {
            angleToTurn = Utils.normalRelativeAngle(angleToTurn + Math.PI);
            moveDirection = -moveDirection;
        }

        setTurnRightRadians(angleToTurn);
        setAhead(120 * moveDirection);
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        enemyTracked = false;
    }

    @Override
    public void onPaint(Graphics2D g) {
        if (!enemyTracked) return;
        
        g.setColor(new Color(255, 20, 147, 180));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        g.setColor(Color.YELLOW);
        g.drawOval((int)enemyX - 25, (int)enemyY - 25, 50, 50);
        
        g.setColor(Color.WHITE);
        g.drawString("GeminiFlash v5.0 [Revenge]", (int)getX() - 35, (int)getY() - 35);
        g.drawString("HP: " + (int)getEnergy() + " | Enemy HP: " + (int)enemyEnergy, (int)getX() - 35, (int)getY() - 20);
    }

    private double Point2D_distance(double x1, double y1, double x2, double y2) {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
    }
}