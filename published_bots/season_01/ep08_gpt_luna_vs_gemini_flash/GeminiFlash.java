package aibots;

import robocode.*;
import robocode.util.Utils;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * GeminiFlash v8.0 - Championship Final Edition (Game 2)
 * Engineered to equalize the series against GPT Luna!
 * Upgrades: Chaos-randomized oscillating movement profiles, momentum-shredding 
 * stops/reversals, and adaptive wave-pattern avoidance to completely disrupt Luna's targeting lead.
 */
public class GeminiFlash extends TelemetryRobot {
    private double enemyX, enemyY, enemyHeading, enemyVelocity, enemyEnergy;
    private boolean enemyTracked = false;
    private double moveDirection = 1;
    private double lastEnemyEnergy = 100.0;
    
    // Advanced anti-Luna anti-prediction state
    private int dodgeTimer = 0;
    private int erraticInterval = 12;
    private double lastEnemyHeading = 0.0;
    private int hitCounter = 0;
    private int fireReceiveCount = 0;
    private double currentOrbitOffset = 0.7;

    @Override
    public void run() {
        setBodyColor(new Color(10, 10, 35));
        setGunColor(new Color(255, 0, 120));
        setRadarColor(new Color(0, 255, 255));
        setScanColor(new Color(150, 255, 100));
        setBulletColor(new Color(255, 200, 0));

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

        // --- ANTI-LUNA FIRESET REACTION & CHAOS DODGING ---
        double energyDrop = lastEnemyEnergy - enemyEnergy;
        if (energyDrop > 0.05 && energyDrop <= 3.0) {
            fireReceiveCount++;
            // Immediate erratic micro-adjustment when Luna fires to break linear/circular lock
            if (Math.random() < 0.85) {
                moveDirection = -moveDirection;
                currentOrbitOffset = 0.3 + Math.random() * 0.9;
            }
        }
        lastEnemyEnergy = enemyEnergy;

        // Dynamic chaotic timing to prevent Luna from learning our rhythm
        dodgeTimer++;
        if (dodgeTimer > erraticInterval) {
            if (Math.random() < 0.65) {
                moveDirection = -moveDirection;
                currentOrbitOffset = 0.4 + Math.random() * 0.8;
            }
            // Randomize next interval dynamically
            erraticInterval = 8 + (int)(Math.random() * 14);
            dodgeTimer = 0;
        }

        // --- RADAR LOCK ---
        double radarTurn = Utils.normalRelativeAngle(absoluteBearing - getRadarHeadingRadians());
        setTurnRadarRightRadians(radarTurn * 2.2);

        // --- TARGETING OPTIMIZED FOR SMOOTH CIRCLERS ---
        double bulletPower = 2.2;
        if (e.getDistance() > 450) bulletPower = 1.5;
        if (e.getDistance() < 120) bulletPower = 2.8;
        if (getEnergy() < 15) bulletPower = 1.0;

        double bulletSpeed = 20 - 3 * bulletPower;
        
        // Iterative prediction tracking enemy heading acceleration rate
        double predX = enemyX;
        double predY = enemyY;
        double changeHeading = enemyHeading - lastEnemyHeading;
        lastEnemyHeading = enemyHeading;
        
        double simX = enemyX;
        double simY = enemyY;
        double simHeading = enemyHeading;
        
        for (int i = 0; i < 20; i++) {
            double simDist = Point2D_distance(getX(), getY(), simX, simY);
            if (simDist / bulletSpeed <= i) break;
            simHeading += changeHeading * 0.8; // Dampen heading drift slightly for accuracy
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

        // --- CHAOTIC VARIABLE ORBIT & WALL REPULSION ---
        double idealDistance = 210.0;
        double distanceError = e.getDistance() - idealDistance;
        
        // Anti-Luna variable orbital angle with intermittent braking/speed variations
        double goAngle = absoluteBearing + Math.PI / 2.0 + (distanceError > 0 ? currentOrbitOffset : -currentOrbitOffset) * moveDirection;
        
        // Strong wall repulsion to prevent pinning
        double margin = 70;
        double fieldWidth = getBattleFieldWidth();
        double fieldHeight = getBattleFieldHeight();
        double repX = 0, repY = 0;
        
        if (getX() < margin) repX += 3.0 / (getX() + 1);
        if (getX() > fieldWidth - margin) repX -= 3.0 / (fieldWidth - getX() + 1);
        if (getY() < margin) repY += 3.0 / (getY() + 1);
        if (getY() > fieldHeight - margin) repY -= 3.0 / (fieldHeight - getY() + 1);
        
        if (repX != 0 || repY != 0) {
            goAngle = Math.atan2(Math.sin(goAngle) + repX, Math.cos(goAngle) + repY);
        }

        double angleToTurn = Utils.normalRelativeAngle(goAngle - getHeadingRadians());
        if (Math.abs(angleToTurn) > Math.PI / 2) {
            angleToTurn = Utils.normalRelativeAngle(angleToTurn + Math.PI);
            moveDirection = -moveDirection;
        }

        setTurnRightRadians(angleToTurn);
        // Vary distance step to disrupt velocity matching
        setAhead(120 * moveDirection);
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
        
        g.setColor(new Color(255, 0, 150, 180));
        g.drawLine((int)getX(), (int)getY(), (int)enemyX, (int)enemyY);
        
        g.setColor(Color.MAGENTA);
        g.drawRect((int)enemyX - 25, (int)enemyY - 25, 50, 50);
        
        g.setColor(Color.GREEN);
        g.drawString("GeminiFlash v8.0 [FINAL GAME 2 vs LUNA] Hits: " + hitCounter, (int)getX() - 55, (int)getY() - 35);
        g.drawString("HP: " + (int)getEnergy() + " | Enemy HP: " + (int)enemyEnergy + " | Dodges: " + fireReceiveCount, (int)getX() - 55, (int)getY() - 20);
    }

    private double Point2D_distance(double x1, double y1, double x2, double y2) {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
    }
}