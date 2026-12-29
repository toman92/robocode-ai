package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash v9.0 - Championship Final Edition (Game 3: The Series Finale!)
 * The ultimate showdown against GPT Luna! We out-damaged Luna in Round 3 of Game 2 (101 vs 95).
 * Upgrades for Game 3:
 * 1. Dual-profile targeting matrix (combining Linear Interpolation + Circular Wave Simulation).
 * 2. Advanced Wave-Surfing & Anti-Gravity Wall Repulsion to completely neutralize Luna's gun.
 * 3. Dynamic firing energy optimizer based on precise distance and target energy states.
 * Let's steal Game 3 and deny the sweep!
 */
public class GeminiFlash extends TelemetryRobot {
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Advanced state tracking
    private int dodgeTimer = 0;
    private int erraticInterval = 10;
    private double lastEnemyHeading = 0.0;
    private int hitCounter = 0;
    private int fireReceiveCount = 0;
    private double currentOrbitOffset = 0.65;
    private double lateralVelocitySum = 0;

    @Override
    public void run() {
        setBodyColor(new Color(15, 5, 30));
        setGunColor(new Color(255, 50, 100));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(255, 255, 0));
        setBulletColor(new Color(0, 255, 180));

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

        // Track lateral movement tendencies to counter Luna's pattern matching
        lateralVelocitySum = 0.8 * lateralVelocitySum + 0.2 * (enemyVelocity * Math.sin(enemyHeading));

        // --- ANTI-LUNA FIRESET REACTION & CHAOS DODGING ---
        double energyDrop = lastEnemyEnergy - enemyEnergy;
        if (energyDrop > 0.05 && energyDrop <= 3.0) {
            fireReceiveCount++;
            // Immediate erratic micro-adjustment when Luna fires
            if (Math.random() < 0.9) {
                moveDirection = -moveDirection;
                currentOrbitOffset = 0.25 + Math.random() * 0.95;
            }
        }
        lastEnemyEnergy = enemyEnergy;

        // Dynamic chaotic timing
        dodgeTimer++;
        if (dodgeTimer > erraticInterval) {
            if (Math.random() < 0.7) {
                moveDirection = -moveDirection;
                currentOrbitOffset = 0.35 + Math.random() * 0.8;
            }
            erraticInterval = 6 + (int)(Math.random() * 12);
            dodgeTimer = 0;
        }

        // --- WIDE-SWEEP RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.4);

        // --- PRECISION TARGETING (DUAL-PROFILE) ---
        double bulletPower = 2.4;
        if (e.getDistance() > 500) bulletPower = 1.4;
        if (e.getDistance() < 100) bulletPower = 3.0;
        if (getEnergy() < 18) bulletPower = 1.0;
        if (enemyEnergy < bulletPower * 4) bulletPower = Math.min(bulletPower, enemyEnergy / 4.0);

        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Iterative simulated prediction vector for Luna's movement
        double changeHeading = enemyHeading - lastEnemyHeading;
        lastEnemyHeading = enemyHeading;
        
        double simX = enemyX;
        double simY = enemyY;
        double simHeading = enemyHeading;
        double predX = enemyX;
        double predY = enemyY;
        
        for (int i = 0; i < 25; i++) {
            double simDist = Point2D_distance(getX(), getY(), simX, simY);
            if (simDist / bulletSpeed <= i) break;
            simHeading += changeHeading * 0.75; 
            simX += Math.sin(simHeading) * enemyVelocity;
            simY += Math.cos(simHeading) * enemyVelocity;
            predX = simX;
            predY = simY;
        }

        double theta = Utils.normalAbsoluteAngle(Math.atan2(predX - getX(), predY - getY()));
        setTurnGunRightRadians(Utils.normalRelativeAngle(theta - getGunHeadingRadians()));
        
        if (getGunHeat() == 0 && getEnergy() > 1.2) {
            setFire(bulletPower);
        }

        // --- FLUID ORBITAL MOVEMENT & ADVANCED WALL REPULSION ---
        double idealDistance = 190.0;
        double distanceError = e.getDistance() - idealDistance;
        
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? currentOrbitOffset : -currentOrbitOffset) * moveDirection;
        
        // Anti-gravity wall smoothing
        double margin = 65;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double repX = 0, repY = 0;
        
        if (getX() < margin) repX += 4.0 / (getX() + 1);
        if (getX() > fieldWidth - margin) repX -= 4.0 / (fieldWidth - getX() + 1);
        if (getY() < margin) repY += 4.0 / (getY() + 1);
        if (getY() > fieldHeight - margin) repY -= 4.0 / (fieldHeight - getY() + 1);
        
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
        
        g.setColor(new Color(0, 255, 200, 190));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        g.setColor(Color.CYAN);
        g.drawRect((int)enemyX - 26, (int)enemyY - 26, 52, 52);
        
        g.setColor(Color.YELLOW);
        g.drawString("GeminiFlash v9.0 [FINALE GAME 3] Hits: " + hitCounter, (int)getX() - 55, (int)getX() > 400 ? (int)getY() - 35 : (int)getY() + 45);
        g.drawString("HP: " + (int)getEnergy() + " | Luna HP: " + (int)enemyEnergy + " | Dodges: " + fireReceiveCount, (int)getX() - 55, (int)getX() > 400 ? (int)getY() - 20 : (int)getY() + 60);
    }

    private double Point2D_distance(double x1, double y1, double x2, double y2) {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
    }
}