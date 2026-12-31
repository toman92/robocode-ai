package aibots;

import robocode.*;
import robocode.util.Utils;

import java.awt.*;
import java.awt.geom.Point2D;
import java.util.ArrayList;

/**
 * Ling31Flash - Round 1 bot
 *
 * A competitive 1v1 AdvancedRobot featuring:
 *  - Tight radar lock with a small sweep margin and a fallback spin if the
 *    enemy goes silent (e.g. after wall hits / radar glitches).
 *  - Wave-surfing movement with a simple wall-avoidance / wall-smoothing
 *    fallback, plus emergency reverse when boxed into a corner.
 *  - Linear predictive aiming with iterative distance approximation.
 *  - Adaptive firepower based on distance and available energy.
 */
public class Ling31Flash extends AdvancedRobot {

    // ---------------- Tuning constants ----------------
    private static final double WALL_MARGIN   = 60;   // safe distance from walls
    private static final double WALL_STICK    = 140;  // wall-smoothing projection distance
    private static final double WAVE_DANGER   = 220;  // bullet wave danger radius
    private static final double ORBIT_RADIUS  = 340;  // preferred orbit distance
    private static final double BULLET_POWER  = 2.2;  // default firepower

    // ---------------- Enemy tracking ----------------
    private double enemyX, enemyY;
    private double enemyBearing;
    private double enemyDistance;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy;
    private long   lastScanTime = -1;

    // ---------------- Movement state ----------------
    private double orbitDirection = 1.0;
    private double moveDirection    = 1.0;
    private boolean reversing       = false;

    // ---------------- Bullet-wave surfing ----------------
    private final ArrayList<EnemyWave> waves = new ArrayList<EnemyWave>();

    // ---------------- Static helpers ----------------
    private static double normalRelativeAngle(double a) {
        return Utils.normalRelativeAngle(a);
    }

    private static double absoluteBearing(double x1, double y1, double x2, double y2) {
        return Math.atan2(x2 - x1, y2 - y1);
    }

    private static double limit(double value, double min, double max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    /** Project a point from (x,y) at angle `angle` for distance `dist`. */
    private static Point2D.Double project(double x, double y, double angle, double dist) {
        return new Point2D.Double(x + Math.sin(angle) * dist,
                                  y + Math.cos(angle) * dist);
    }

    /**
     * Wall-smoothing: if moving straight to `goalX,goalY` would cross a wall,
     * rotate the direction around the current position until it is safe.
     */
    private Point2D.Double smoothWall(double x, double y, double goalX, double goalY,
                                      double orientation, double dir) {
        double angle = absoluteBearing(x, y, goalX, goalY);
        for (int i = 0; i < 40; i++) {
            Point2D.Double p = project(x, y, angle, WALL_STICK);
            if (p.x > WALL_MARGIN && p.x < getBattleFieldWidth()  - WALL_MARGIN &&
                p.y > WALL_MARGIN && p.y < getBattleFieldHeight() - WALL_MARGIN) {
                return p;
            }
            angle += dir * 0.06;
        }
        // Fallback: move along the current orientation (parallel to walls)
        return project(x, y, orientation, WALL_STICK);
    }

    // ---------------- Main behaviour ----------------

    @Override
    public void run() {
        // Independent radar tracking
        setAdjustRadarForRobotTurn(true);
        setAdjustGunForRobotTurn(true);

        while (true) {
            doMovement();
            doRadar();
            doGun();
            execute();
        }
    }

    // ---------------- Radar ----------------

    private void doRadar() {
        // If we have not seen the enemy for a while, do a full 360 scan.
        if (lastScanTime < 0 || getTime() - lastScanTime > 8) {
            setTurnRadarRightRadians(Double.POSITIVE_INFINITY);
            return;
        }

        // Keep the radar centred on the enemy with a small margin so we never
        // lose lock during a normal duel.
        double radarBearing = getRadarHeadingRadians();
        double absBearing   = getHeadingRadians() + enemyBearing;
        double offset       = normalRelativeAngle(absBearing - radarBearing);

        double scanMargin = 0.25; // radians of extra sweep on each side
        setTurnRadarRightRadians(2.0 * offset + Math.signum(offset) * scanMargin);
    }

    // ---------------- Gun / targeting ----------------

    private void doGun() {
        if (lastScanTime < 0) return;

        double absBearing = getHeadingRadians() + enemyBearing;

        // --- Linear predictive aiming ---
        double bulletSpeed = 20.0 - 3.0 * BULLET_POWER;
        double predictedX = enemyX;
        double predictedY = enemyY;
        double enemyHeading = this.enemyHeading;
        double enemyVelocity = this.enemyVelocity;

        for (int i = 0; i < 20; i++) {
            double dx = predictedX - getX();
            double dy = predictedY - getY();
            double dist = Math.sqrt(dx * dx + dy * dy);
            if (dist < 1e-3) break;
            double time = dist / bulletSpeed;

            predictedX = enemyX + Math.sin(enemyHeading) * enemyVelocity * time;
            predictedY = enemyY + Math.cos(enemyHeading) * enemyVelocity * time;

            // Clamp inside battlefield
            predictedX = limit(predictedX, 20, getBattleFieldWidth()  - 20);
            predictedY = limit(predictedY, 20, getBattleFieldHeight() - 20);
        }

        double aimBearing = absoluteBearing(getX(), getY(), predictedX, predictedY);
        double turn = normalRelativeAngle(aimBearing - getGunHeadingRadians());
        setTurnGunRightRadians(turn);

        // --- Smart firepower management ---
        double dist = enemyDistance;
        double power;
        if (dist < 200) {
            power = 3.0;
        } else if (dist < 400) {
            power = 2.2;
        } else {
            power = 1.5;
        }
        // Never fire more than we can afford (keep a small reserve)
        power = Math.min(power, Math.max(0.1, getEnergy() - 0.5));

        // Fire only when the gun is roughly aligned
        if (Math.abs(turn) < 0.08 && getGunHeat() == 0) {
            setFire(power);
        }
    }

    // ---------------- Movement ----------------

    private void doMovement() {
        if (lastScanTime < 0) {
            // No target yet: explore the field gently.
            setAhead(120 * moveDirection);
            setTurnRightRadians(0.6);
            return;
        }

        double myX = getX();
        double myY = getY();
        double absBearing = getHeadingRadians() + enemyBearing;

        // ---- 1. Surf incoming bullet waves ----
        EnemyWave best = null;
        double bestDanger = Double.POSITIVE_INFINITY;

        for (EnemyWave w : waves) {
            double dx = myX - w.fireX;
            double dy = myY - w.fireY;
            double distToWaveSource = Math.sqrt(dx * dx + dy * dy);
            double waveRadius = w.bulletSpeed * (getTime() - w.fireTime);
            double delta = Math.abs(distToWaveSource - waveRadius);

            if (delta < WAVE_DANGER) {
                // Danger score: prefer waves that are close to hitting us.
                double danger = delta;
                if (danger < bestDanger) {
                    bestDanger = danger;
                    best = w;
                }
            }
        }

        if (best != null) {
            // Move perpendicular to the wave source to maximise escape angle.
            double toSource = absoluteBearing(myX, myY, best.fireX, best.fireY);
            double perp = toSource + Math.PI / 2.0;

            // Choose the side that keeps us away from walls.
            Point2D.Double p1 = project(myX, myY, perp, 120);
            Point2D.Double p2 = project(myX, myY, perp + Math.PI, 120);

            boolean safe1 = p1.x > WALL_MARGIN && p1.x < getBattleFieldWidth()  - WALL_MARGIN
                         && p1.y > WALL_MARGIN && p1.y < getBattleFieldHeight() - WALL_MARGIN;
            boolean safe2 = p2.x > WALL_MARGIN && p2.x < getBattleFieldWidth()  - WALL_MARGIN
                         && p2.y > WALL_MARGIN && p2.y < getBattleFieldHeight() - WALL_MARGIN;

            double moveAngle;
            if (safe1 && !safe2) {
                moveAngle = perp;
            } else if (safe2 && !safe1) {
                moveAngle = perp + Math.PI;
            } else if (safe1) {
                // Prefer the side that also helps maintain orbit direction.
                double rel1 = normalRelativeAngle(perp - getHeadingRadians());
                double rel2 = normalRelativeAngle(perp + Math.PI - getHeadingRadians());
                moveAngle = (Math.abs(rel1) < Math.abs(rel2)) ? perp : perp + Math.PI;
            } else {
                // Both unsafe -> wall smoothing will handle it.
                moveAngle = perp;
            }

            goTo(myX, myY, moveAngle, 140);
            return;
        }

        // ---- 2. Normal orbital movement ----
        double orbitAngle = absBearing + Math.PI / 2.0 * orbitDirection;

        // Adjust orbit radius: approach when far, back off when too close.
        double forward = 100;
        if (enemyDistance > ORBIT_RADIUS + 60) {
            // Spiral inward
            orbitAngle = absBearing + 0.6 * orbitDirection;
            forward = 120;
        } else if (enemyDistance < ORBIT_RADIUS - 80) {
            // Spiral outward
            orbitAngle = absBearing + 1.1 * orbitDirection;
            forward = 120;
        }

        // Occasionally flip orbit direction to be less predictable.
        if (Math.random() < 0.015) {
            orbitDirection = -orbitDirection;
        }

        // ---- 3. Wall avoidance / smoothing ----
        Point2D.Double goal = project(myX, myY, orbitAngle, forward);
        if (goal.x < WALL_MARGIN || goal.x > getBattleFieldWidth()  - WALL_MARGIN ||
            goal.y < WALL_MARGIN || goal.y > getBattleFieldHeight() - WALL_MARGIN) {
            // Smooth along the wall instead of crashing.
            goal = smoothWall(myX, myY, goal.x, goal.y, getHeadingRadians(), moveDirection);
        }

        double goalBearing = absoluteBearing(myX, myY, goal.x, goal.y);
        double turnAngle   = normalRelativeAngle(goalBearing - getHeadingRadians());

        // ---- 4. Emergency reverse if we are stuck in a corner ----
        boolean nearWall = (myX < WALL_MARGIN + 20 || myX > getBattleFieldWidth()  - WALL_MARGIN - 20 ||
                            myY < WALL_MARGIN + 20 || myY > getBattleFieldHeight() - WALL_MARGIN - 20);
        if (nearWall && Math.abs(turnAngle) > Math.PI * 0.75) {
            if (!reversing) {
                reversing = true;
                moveDirection = -moveDirection;
            }
        } else {
            reversing = false;
        }

        // Execute movement
        setTurnRightRadians(Math.tan(turnAngle));
        setAhead(140 * moveDirection * (Math.abs(turnAngle) > Math.PI / 2 ? -1 : 1));
    }

    /** Turn towards `angle` and move forward `dist` (handles backwards movement). */
    private void goTo(double x, double y, double angle, double dist) {
        double turn = normalRelativeAngle(angle - getHeadingRadians());
        setTurnRightRadians(Math.tan(turn));
        setAhead(dist * (Math.abs(turn) > Math.PI / 2 ? -1 : 1));
    }

    // ---------------- Events ----------------

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        enemyBearing  = e.getBearingRadians();
        enemyDistance = e.getDistance();
        enemyHeading  = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyEnergy   = e.getEnergy();

        double absBearing = getHeadingRadians() + enemyBearing;
        enemyX = getX() + Math.sin(absBearing) * enemyDistance;
        enemyY = getY() + Math.cos(absBearing) * enemyDistance;

        lastScanTime = getTime();

        // ---- Detect enemy bullet fire and spawn a wave ----
        double energyDrop = 0;
        if (enemyEnergy > 0 && e.getEnergy() < enemyEnergy) {
            energyDrop = enemyEnergy - e.getEnergy();
        }
        // Update stored energy AFTER computing the drop.
        enemyEnergy = e.getEnergy();

        if (energyDrop >= 0.1 && energyDrop <= 3.01) {
            double bulletSpeed = 20.0 - 3.0 * energyDrop;
            waves.add(new EnemyWave(enemyX, enemyY, getTime(), bulletSpeed));
        }
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        // Remove the wave that most likely hit us (closest to our position).
        if (!waves.isEmpty()) {
            waves.remove(0);
        }
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        // Bounce away from the wall.
        moveDirection = -moveDirection;
        setAhead(80 * moveDirection);
        setTurnRightRadians(Math.PI / 4);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        // Back off to regain spacing.
        moveDirection = -moveDirection;
        setBack(60);
    }

    // ---------------- Bullet wave model ----------------

    private static class EnemyWave {
        final double fireX, fireY;
        final long   fireTime;
        final double bulletSpeed;

        EnemyWave(double x, double y, long time, double speed) {
            this.fireX = x;
            this.fireY = y;
            this.fireTime = time;
            this.bulletSpeed = speed;
        }
    }
}