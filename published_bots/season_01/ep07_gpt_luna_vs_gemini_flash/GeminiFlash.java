package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash v7.0 - Championship Final Edition (Game 1)
 * Engineered specifically to defeat GPT Luna's smooth circling and predictive targeting.
 * Features advanced lateral oscillation smoothing, variable amplitude orbit, and 
 * phase-shifted wave/anti-gravity evasion to confound enemy firing leads.
 */
public class GeminiFlash extends TelemetryRobot {
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Anti-Luna tracking & dodging state
    private int dodgeTimer = 0;
    private double lastEnemyHeading = 0.0;
    private int hitCounter = 0;
    private double enemyLateralVelocity = 0.0;

    @Override
    public void run() {
        setBodyColor(new Color(15, 10, 40));
        setGunColor(new Color(255, 0, 150));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(100, 255, 100));
        setBulletColor(new Color(255, 220, 0));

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

        // Calculate enemy lateral velocity to predict Luna's smooth circles
        enemyLateralVelocity = enemyVelocity * Math.sin(enemyHeading - absoluteBearing);

        // --- ANTI-LUNA FIRE REACTION & PHASE-SHIFT DODGE ---
        double energyDrop = lastEnemyEnergy - enemyEnergy;
        if (energyDrop > 0.05 && energyDrop <= 3.0) {
            // Unpredictable micro-shift when Luna fires to throw off her linear/circular lead targeting
            if (Math.random() < 0.75) {
                moveDirection = -moveDirection;
            }
        }
        lastEnemyEnergy = enemyEnergy;

        // Dynamic randomized dodging frequency to break Luna's smooth targeting locks
        dodgeTimer++;
        if (dodgeTimer > 14 + (int)(Math.random() * 12)) {
            if (Math.random() < 0.55) {
                moveDirection = -moveDirection;
            }
            dodgeTimer = 0;
        }

        // --- RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.2);

        // --- PRECISION ITERATIVE TARGETING (Optimized for Circlers) ---
        double bulletPower = 2.4;
        if (e.getDistance() > 500) bulletPower = 1.6;
        if (e.getDistance() < 100) bulletPower = 3.0;
        if (getEnergy() < 12) bulletPower = 1.0;

        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Advanced iterative prediction loop tracking heading change rate
        double predX = enemyX;
        double predY = enemyY;
        double changeHeading = enemyHeading - lastEnemyHeading;
        lastEnemyHeading = enemyHeading;
        
        double simX = enemyX;
        double simY = enemyY;
        double simHeading = enemyHeading;
        
        for (int i = 0; i < 18; i++) {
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

        // --- ADVANCED ANTI-GRAVITY & VARIABLE ORBITAL MOVEMENT ---
        double idealDistance = 190.0;
        double distanceError = e.getDistance() - idealDistance;
        
        // Perpendicular breathing orbit with anti-Luna variable distance offset
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? 0.5 : -0.5) * moveDirection;
        
        // Heavy repulsion from walls to prevent Luna from pinning us
        double margin = 65;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double repX = 0, repY = 0;
        
        if (getX() < margin) repX += 2.5 / (getX() + 1);
        if (getX() > fieldWidth - margin) repX -= 2.5 / (fieldWidth - getX() + 1);
        if (getY() < margin) repY += 2.5 / (getY() + 1);
        if (getY() > fieldHeight - margin) repY -= 2.5 / (fieldHeight - getY() + 1);
        
        if (repX != 0 || repY != 0) {
            goAngle = Math.atan2(Math.sin(goAngle) + repX, Math.cos(goAngle) + repY);
        }

        double angleToTurn = Utils.normalRelativeAngle(goAngle - getHeadingRadians());
        if (Math.abs(angleToTurn) > Math.PI / 2) {
            angleToTurn = Utils.normalRelativeAngle(angleToTurn + Math.PI);
            moveDirection = -moveDirection;
        }

        setTurnRightRadians(angleToTurn);
        setAhead(140 * moveDirection);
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
        
        g.setColor(new Color(255, 0, 150, 200));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        g.setColor(Color.CYAN);
        g.drawRect((int)enemyX - 25, (int)enemyY - 25, 50, 50);
        
        g.setColor(Color.YELLOW);
        g.drawString("GeminiFlash v7.0 [CHAMPIONSHIP FINAL G1 vs LUNA]", (int)getX() - 55, (int)getY() - 35);
        g.drawString("HP: " + (int)getEnergy() + " | Enemy: " + (int)enemyEnergy + " | Hits: " + hitCounter, (int)getX() - 55, (int)getY() - 20);
    }

    private double Point2D_distance(double x1, double y1, double x2, double y2) {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
    }
}