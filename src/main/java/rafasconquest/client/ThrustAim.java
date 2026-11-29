package rafasconquest.client;

import org.joml.Vector3d;

/**
 * The make-believe physics behind a ship's thrusters (HighFleet's look, no real forces): the push a ship would need to
 * move as it does, and how each nozzle would gimbal and throttle to give it. Units of the push: gravity's, so a ship
 * hovering needs (0, 1, 0). Exhaust directions are unit vectors; a nozzle pushes the ship the other way.
 */
final class ThrustAim {
    /** Gravity the thrusters hold the ship up against, blocks/s²: an acceleration of this tilts the push by 45°. */
    static final double G = 10;
    /** Drag a block/s of speed costs, blocks/s²: a cruising ship's pillars lean back though it no longer speeds up. */
    static final double DRAG = 0.15;
    /** How much a turn's angular acceleration and its rate (rad/s², rad/s) set its corner thrusters against each other. */
    static final double TURN_ACCEL = 1.5, TURN_RATE = 1.0;
    /** A nozzle gimbals no further than this off its mount. */
    static final double MAX_GIMBAL = Math.toRadians(35);
    /** Throttle a full gravity's push along a nozzle asks of it: hovering bottom thrusters burn at this. */
    static final double HOVER = 0.7;

    private ThrustAim() {
    }

    /**
     * The push (in gravities) a ship needs at a nozzle {@code arm} blocks from its middle: to accelerate by {@code accel}
     * against drag at {@code velocity}, held up, and turning about the up axis at {@code yawRate} speeding by {@code yawAccel}.
     */
    static Vector3d push(Vector3d accel, Vector3d velocity, double yawRate, double yawAccel, Vector3d arm, Vector3d out) {
        double spin = TURN_ACCEL * yawAccel + TURN_RATE * yawRate;
        // The turn's push at the arm: (0, spin, 0) × arm, flat.
        out.set(spin * arm.z, 0, -spin * arm.x);
        return out.add(accel.x + DRAG * velocity.x, accel.y + DRAG * velocity.y, accel.z + DRAG * velocity.z).div(G).add(0, 1, 0);
    }

    /**
     * Where a nozzle mounted to blow along {@code rest} aims its exhaust to give {@code push}: straight against it if it
     * can, else as near as its gimbal goes; at rest when the push isn't its way at all.
     */
    static Vector3d aim(Vector3d rest, Vector3d push, Vector3d out) {
        double length = push.length();
        if (length < 1e-9) {
            return out.set(rest);
        }
        Vector3d want = new Vector3d(push).div(-length);
        double cos = rest.dot(want);
        if (cos <= 0) {
            return out.set(rest);
        }
        double angle = Math.acos(Math.min(1, cos));
        if (angle <= MAX_GIMBAL) {
            return out.set(want);
        }
        // Turn rest toward want by MAX_GIMBAL, in the plane they share.
        Vector3d side = new Vector3d(want).sub(new Vector3d(rest).mul(cos)).normalize();
        return out.set(rest).mul(Math.cos(MAX_GIMBAL)).add(side.mul(Math.sin(MAX_GIMBAL)));
    }

    /** How hard (0 to 1) a nozzle mounted to blow along {@code rest} burns for {@code push}. */
    static double throttle(Vector3d rest, Vector3d push) {
        return Math.max(0, Math.min(1, -rest.dot(push) * HOVER));
    }

    /**
     * The push {@code push} as a nozzle blowing along {@code rest} answers it, changed in place: one blowing upward (on
     * a ship's top) can't help hold the ship up, so it answers only the rest, and fires as the ship is driven down
     * faster than it would fall (the user's, 2026-11-29); any other answers all of it.
     */
    static Vector3d forNozzle(Vector3d rest, Vector3d push) {
        return rest.y > 1e-6 ? push.sub(0, 1, 0) : push;
    }

    /**
     * Thruster blocks ({x y z, facing's steps x y z, anything}) side by side and blowing the same way, grouped: each grid
     * the indices of its blocks. Side by side is across the way they blow, in the same layer, sharing a face.
     */
    static java.util.List<int[]> grids(java.util.List<int[]> blocks) {
        java.util.Map<java.util.List<Integer>, Integer> at = new java.util.HashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            int[] b = blocks.get(i);
            at.put(java.util.List.of(b[0], b[1], b[2], b[3], b[4], b[5]), i);
        }
        int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        boolean[] taken = new boolean[blocks.size()];
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int first = 0; first < blocks.size(); first++) {
            if (taken[first]) {
                continue;
            }
            taken[first] = true;
            java.util.List<Integer> grid = new java.util.ArrayList<>(java.util.List.of(first));
            for (int k = 0; k < grid.size(); k++) {
                int[] b = blocks.get(grid.get(k));
                for (int[] d : sides) {
                    if (d[0] * b[3] + d[1] * b[4] + d[2] * b[5] != 0) {
                        continue; // along the way it blows: behind or before it, not beside
                    }
                    Integer next = at.get(java.util.List.of(b[0] + d[0], b[1] + d[1], b[2] + d[2], b[3], b[4], b[5]));
                    if (next != null && !taken[next]) {
                        taken[next] = true;
                        grid.add(next);
                    }
                }
            }
            out.add(grid.stream().mapToInt(Integer::intValue).toArray());
        }
        return out;
    }
}
