package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash v6.0 - Championship Decider Edition
 * The ultimate evolution built to crush Grok once and for all in Episode 6.
 * Features ultra-responsive anti-gravity field awareness, randomized frequency dodging,
 * and hyper-precise iterative targeting.
 */
public class GeminiFlash extends TelemetryRobot {
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Advanced dodging & tracking state
    private int dodgeTimer = 0;
    private double lastEnemyHeading = 0.0;
    private int hitCounter = 0;

    @Override
    public void run() {
        setBodyColor(new Color(10, 10, 30));
        setGunColor(new Color(255, 0, 128));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(50, 255, 50));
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
        
        enemyX = getX() + e.getDistance() * Math.sin(absoluteBearing);
        enemyY = getY() + e.getDistance() * Math.cos(absoluteBearing);
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();

        // --- ADAPTIVE FIRE REACTION & DODGE ---
        double energyDrop = lastEnemyEnergy - enemyEnergy;
        if (energyDrop > 0.05 && energyDrop <= 3.0) {
            // Instant unpredictable micro-shift when enemy bullet is detected leaving barrel
            if (Math.random() < 0.65) {
                moveDirection = -moveDirection;
            }
        }
        lastEnemyEnergy = enemyEnergy;

        // Dynamic random dodging intervals to prevent Grok from locking on
        dodgeTimer++;
        if (dodgeTimer > 18 + (int)(Math.random() * 15)) {
            if (Math.random() < 0.5) {
                moveDirection = -moveDirection;
            }
            dodgeTimer = 0;
        }

        // --- RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.0);

        // --- PRECISION ITERATIVE TARGETING ---
        double bulletPower = 2.6;
        if (e.getDistance() > 550) bulletPower = 1.8;
        if (e.getDistance() < 120) bulletPower = 3.0;
        if (getEnergy() < 12) bulletPower = 1.0;

        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Iterative prediction loop for moving targets
        double predX = enemyX;
        double predY = enemyY;
        double changeHeading = enemyHeading - lastEnemyHeading;
        lastEnemyHeading = enemyHeading;
        
        double simX = enemyX;
        double simY = enemyY;
        double simHeading = enemyHeading;
        
        for (int i = 0; i < 15; i++) {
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

        // --- ADVANCED ANTI-GRAVITY & ORBITAL MOVEMENT ---
        double idealDistance = 210.0;
        double distanceError = e.getDistance() - idealDistance;
        
        // Perpendicular orbital movement with dynamic breathing room
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? 0.45 : -0.45) * moveDirection;
        
        // Strong repulsive force from walls and corners
        double margin = 70;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double repX = 0, repY = 0;
        
        if (getX() < margin) repX += 2.0 / (getX() + 1);
        if (getX() > fieldWidth - margin) repX -= 2.0 / (fieldWidth - getX() + 1);
        if (getY() < margin) repY += 2.0 / (getY() + 1);
        if (getY() > fieldHeight - margin) repY -= 2.0 / (fieldHeight - getY() + 1);
        
        if (repX != 0 || repY != 0) {
            goAngle = Math.atan2(Math.sin(goAngle) + repX, Math.cos(goAngle) + repY);
        }

        double angleToTurn = Utils.normalRelativeAngle(goAngle - getHeadingRadians());
        if (Math.abs(angleToTurn) > Math.PI / 2) {
            angleToTurn = Utils.normalRelativeAngle(angleToTurn + Math.PI);
            moveDirection = -moveDirection;
        }

        setTurnRightRadians(angleToTurn);
        setAhead(130 * moveDirection);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        hitCounter++;
    }

    @Override
    public void onRobotDeath(RobotDeathEvent e) {
        enemyTracked = false;
    }

    @Override
    public void onPaint(Graphics2D g) {
        if (!enemyTracked) return;
        
        g.setColor(new Color(255, 0, 128, 200));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        g.setColor(Color.CYAN);
        g.drawRect((int)enemyX - 25, (int)enemyY - 25, 50, 50);
        
        g.setColor(Color.YELLOW);
        g.drawString("GeminiFlash v6.0 [DECIDER FINALE]", (int)getX() - 40, (int)getY() - 35);
        g.drawString("HP: " + (int)getEnergy() + " | Enemy: " + (int)enemyEnergy + " | Hits: " + hitCounter, (int)getX() - 40, (int)getY() - 20);
    }

    private double Point2D_distance(double x1, double y1, double x2, double y2) {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
    }
}