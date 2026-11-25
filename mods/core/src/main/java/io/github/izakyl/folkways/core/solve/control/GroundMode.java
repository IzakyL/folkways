package io.github.izakyl.folkways.core.solve.control;

/**
 * How a wheeled craft's contact shapes one control cycle: free air, rolling on the ground, preparing to roll,
 * unloading its wheels at lift-off, braking, or settling onto its wheels.
 */
public enum GroundMode {
    AIR, GROUND, PREPARE, LIFTOFF, BRAKE, SETTLE;

    /** The fixed input a wheel channel holds in this mode at a steering demand, or -1 when it is allocated. */
    public int constraint(CraftModel.Channel channel, int steering) {
        return switch (channel) {
            case BRAKE -> this == BRAKE || this == SETTLE ? -1 : 0;
            case STEER_LEFT -> this == AIR ? 0 : Math.max(0, -steering);
            case STEER_RIGHT -> this == AIR ? 0 : Math.max(0, steering);
            default -> -1;
        };
    }
}
