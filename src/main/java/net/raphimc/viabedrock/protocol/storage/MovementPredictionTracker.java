/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package net.raphimc.viabedrock.protocol.storage;

import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.api.util.MathUtil;

import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Keeps the positions sent in PlayerAuthInput packets so Bedrock corrections can be
 * replayed at their original tick instead of snapping the current Java prediction back
 * to a historical position.
 */
public final class MovementPredictionTracker {

    private static final float CORRECTION_EPSILON = 0.0001F;
    private static final int CLIMB_EXIT_TICKS = 6;
    private static final int EXTERNAL_MOTION_RECONCILE_TICKS = 8;

    private final NavigableMap<Long, Snapshot> snapshots = new TreeMap<>();

    private long lastPositionSyncTick = -1;
    private long lastCorrectionTick = -1;
    private long lastTakeoffTick = -1;
    private long lastClimbingTick = -1;
    private long pendingExternalMotionTick = -1;
    private long lastDryMotionTick = -1;
    private long lastWaterContactTick = -1;
    private long waterMotionArrivalTick = -1;

    public void reset(final long tick) {
        this.snapshots.clear();
        this.lastPositionSyncTick = tick;
        this.lastCorrectionTick = -1;
        this.lastTakeoffTick = -1;
        this.lastClimbingTick = -1;
        this.pendingExternalMotionTick = -1;
        this.lastDryMotionTick = -1;
        this.lastWaterContactTick = -1;
        this.waterMotionArrivalTick = -1;
    }

    public boolean acceptsCorrection(final long tick, final long currentTick, final int rewindHistorySize) {
        return tick > this.lastPositionSyncTick && tick >= this.lastCorrectionTick
            && tick <= currentTick && tick >= currentTick - rewindHistorySize;
    }

    public void noteExternalMotion(final long serverTick, final long currentTick) {
        this.noteExternalMotion(serverTick, currentTick, false);
    }

    public void noteExternalMotion(final long serverTick, final long currentTick, final boolean waterContact) {
        if (serverTick > this.pendingExternalMotionTick && serverTick > 0L && serverTick <= currentTick && currentTick - serverTick <= EXTERNAL_MOTION_RECONCILE_TICKS) {
            this.pendingExternalMotionTick = serverTick;
            this.waterMotionArrivalTick = waterContact ? currentTick : -1L;
            this.lastDryMotionTick = waterContact ? -1L : serverTick;
        }
    }

    public boolean takeExternalMotionCorrection(final long correctionTick, final long currentTick) {
        if (this.pendingExternalMotionTick < 0L || correctionTick <= this.pendingExternalMotionTick
            || currentTick - this.pendingExternalMotionTick > EXTERNAL_MOTION_RECONCILE_TICKS) {
            return false;
        }
        this.pendingExternalMotionTick = -1L;
        return true;
    }

    public void recordWaterContact(final long tick) {
        this.lastWaterContactTick = tick;
    }

    public boolean recentlyInWater(final long tick) {
        // The impulse can arrive while Java is already bobbing above the surface.
        return this.lastWaterContactTick >= 0 && tick >= this.lastWaterContactTick && tick - this.lastWaterContactTick <= 3;
    }

    public void recordClimbing(final long tick) {
        this.lastClimbingTick = Math.max(this.lastClimbingTick, tick);
    }

    public void recordTakeoff(final long tick) {
        this.lastTakeoffTick = tick;
    }

    public Position3f movementSinceLastSnapshot(final Position3f position) {
        final var previous = this.snapshots.lastEntry();
        return previous == null ? Position3f.ZERO : position.subtract(previous.getValue().position());
    }

    public void record(final long tick, final Position3f position, final Position3f movement, final boolean onGround,
                       final boolean horizontalCollision, final boolean continuousVerticalMovement,
                       final int rewindHistorySize) {
        this.record(tick, position, movement, onGround, horizontalCollision, continuousVerticalMovement, rewindHistorySize, null, null);
    }

    public void record(final long tick, final Position3f position, final Position3f movement, final boolean onGround,
                       final boolean horizontalCollision, final boolean continuousVerticalMovement,
                       final int rewindHistorySize, final Position3f glideVelocity) {
        this.record(tick, position, movement, onGround, horizontalCollision, continuousVerticalMovement, rewindHistorySize, null, glideVelocity);
    }

    // The position rewind alone leaves the pre-correction speed in place for the
    // rest of a glide. Replay velocity only within one uninterrupted airborne span.
    public Position3f replayGlideVelocity(final long tick, final Position3f authoritative) {
        final Snapshot corrected = this.snapshots.get(tick);
        if (corrected == null || corrected.glideVelocity() == null) {
            return null;
        }
        final var flight = this.snapshots.tailMap(tick, true);
        long expected = tick;
        for (final var entry : flight.entrySet()) {
            final Snapshot snapshot = entry.getValue();
            if (entry.getKey() != expected++ || snapshot.glideVelocity() == null || snapshot.onGround()
                || snapshot.horizontalCollision() || snapshot.continuousVerticalMovement()) {
                return null;
            }
        }
        final Position3f delta = authoritative.subtract(corrected.glideVelocity());
        flight.replaceAll((snapshotTick, snapshot) -> snapshot.withGlideVelocity(snapshotTick == tick ? authoritative
            : reconcileGlide(snapshot.glideVelocity(), corrected.glideVelocity(), delta)));
        return flight.lastEntry().getValue().glideVelocity();
    }

    private static Position3f reconcileGlide(final Position3f latest, final Position3f predicted, final Position3f delta) {
        final Position3f later = latest.subtract(predicted);
        final float squared = delta.x() * delta.x() + delta.y() * delta.y() + delta.z() * delta.z();
        if (squared == 0F) {
            return latest;
        }
        // A rocket can attach locally before its earlier correction arrives.
        // Subtract the part already gained along the impulse, keeping later steering.
        final float overlap = later.x() * delta.x() + later.y() * delta.y() + later.z() * delta.z();
        final float missing = 1F - MathUtil.clamp(overlap / squared, 0F, 1F);
        return latest.add(delta.x() * missing, delta.y() * missing, delta.z() * missing);
    }

    public void expireVehiclePredictions(final long currentTick, final int rewindHistorySize) {
        // Horse movement is sparse. Count elapsed ticks, including idle ones, rather than packets.
        final long oldest = currentTick - rewindHistorySize;
        while (!this.snapshots.isEmpty() && this.snapshots.firstKey() < oldest) {
            this.snapshots.pollFirstEntry();
        }
    }

    public Correction replayHorse(final long tick, final Position3f position, final boolean onGround,
                                  final Position3f currentPosition, final boolean currentOnGround) {
        final Snapshot corrected = this.snapshots.get(tick);
        if (tick <= this.lastCorrectionTick || corrected == null || corrected.vehicleMotion() == null) {
            return null;
        }

        // A stopped horse can have newer rider input. Apply the offset to later positions
        // without interpreting zero velocity at the corrected tick as a blocked player axis.
        this.lastCorrectionTick = tick;
        final Position3f delta = position.subtract(corrected.position());
        this.snapshots.tailMap(tick, true).replaceAll((snapshotTick, snapshot) -> new Snapshot(
            snapshotTick == tick ? position : snapshot.position().add(delta), snapshot.movement(),
            snapshotTick == tick ? onGround : snapshot.onGround(), snapshot.horizontalCollision(),
            snapshot.continuousVerticalMovement(), snapshot.correctedX(), snapshot.correctedZ(), snapshot.vehicleMotion(), snapshot.glideVelocity()));
        final boolean latest = this.snapshots.lastKey() == tick && currentPosition.equals(corrected.position());
        return new Correction(latest ? position : currentPosition.add(delta), latest ? onGround : currentOnGround,
            true, false, false, false);
    }

    public void recordVehicle(final long tick, final Position3f position, final Position3f movement, final boolean onGround,
                              final int rewindHistorySize, final VehicleMotion motion) {
        this.record(tick, position, movement, onGround, false, false, rewindHistorySize, motion, null);
    }

    private void record(final long tick, final Position3f position, final Position3f movement, final boolean onGround,
                        final boolean horizontalCollision, final boolean continuousVerticalMovement,
                        final int rewindHistorySize, final VehicleMotion motion, final Position3f glideVelocity) {
        final var previous = this.snapshots.lowerEntry(tick);
        if (previous != null && previous.getValue().onGround() && !onGround && movement.y() > CORRECTION_EPSILON) {
            this.lastTakeoffTick = tick;
        }
        this.snapshots.put(tick, new Snapshot(
            position, movement, onGround, horizontalCollision, continuousVerticalMovement, false, false, motion, glideVelocity
        ));

        // A rewind size of N permits the current tick and N earlier ticks.
        final int retainedSnapshots = Math.max(1, rewindHistorySize + 1);
        while (this.snapshots.size() > retainedSnapshots) {
            this.snapshots.pollFirstEntry();
        }
    }

    // A delayed fall can be replayed through the very floor on which the host stopped.
    // Some corrections omit the ground bit. Require an exact block-top height, a
    // downward replay and the same column; the caller also verifies solid support.
    public static boolean replaysThroughFloor(final Position3f current, final Position3f replayed,
                                               final Position3f host, final float eyeOffset) {
        final float feet = host.y() - eyeOffset;
        return Math.abs(feet - Math.round(feet)) < 0.001F
            && current.y() < host.y() - 0.5F && replayed.y() < host.y() - 0.05F
            && MathUtil.floor(host.x()) == MathUtil.floor(replayed.x())
            && MathUtil.floor(host.z()) == MathUtil.floor(replayed.z());
    }

    public static boolean isBelowAuthoritativeGround(final Position3f current, final Position3f replayed,
                                                      final Position3f authoritative) {
        final float dx = replayed.x() - authoritative.x();
        final float dz = replayed.z() - authoritative.z();
        return dx * dx + dz * dz <= 1F
            && (authoritative.y() - current.y() > 0.5F || replayed.y() < authoritative.y() - 0.05F);
    }

    /**
     * Replays a correction by applying its delta at the referenced tick to later predictions.
     */
    public Correction replay(final long tick, final Position3f authoritativePosition, final Position3f authoritativeVelocity,
                             final boolean authoritativeOnGround, final long currentTick, final Position3f currentPosition,
                             final boolean currentOnGround, final boolean currentHorizontalCollision, final boolean verticalStabilizationInput,
                             final boolean currentContinuousVerticalMovement) {
        if (tick < this.lastCorrectionTick) {
            return new Correction(currentPosition, currentOnGround, false, false, false, false);
        }
        final Snapshot correctedSnapshot = this.snapshots.get(tick);
        if (tick <= currentTick) {
            this.lastCorrectionTick = tick;
        }
        if (correctedSnapshot == null || tick > currentTick) {
            return new Correction(authoritativePosition, authoritativeOnGround, false, false, false, false);
        }

        final boolean historical = tick < currentTick;
        final Position3f correctionDelta = authoritativePosition.subtract(correctedSnapshot.position());
        final Position3f laterMovement = currentPosition.subtract(correctedSnapshot.position());
        final boolean collisionReplay = correctedSnapshot.horizontalCollision() || currentHorizontalCollision;

        // On a shape Java predicts differently (such as a door edge or pane), Bedrock can stop a
        // player before Java reports any collision. A zero server velocity and an offset
        // opposing the movement sent for that tick identify the rejected axis.
        final boolean blockedX = rejectedMovement(correctedSnapshot.movement().x(),
            correctionDelta.x(), authoritativeVelocity.x(), laterMovement.x());
        final boolean blockedZ = rejectedMovement(correctedSnapshot.movement().z(),
            correctionDelta.z(), authoritativeVelocity.z(), laterMovement.z());
        // The horizontal collision flag has no axis. Server velocity distinguishes
        // a blocked axis from movement along the wall at the corrected tick.
        final boolean stoppedX = collisionReplay && Math.abs(authoritativeVelocity.x()) <= CORRECTION_EPSILON;
        final boolean stoppedZ = collisionReplay && Math.abs(authoritativeVelocity.z()) <= CORRECTION_EPSILON;
        final boolean correctedX = stoppedX && Math.abs(correctionDelta.x()) > CORRECTION_EPSILON;
        final boolean correctedZ = stoppedZ && Math.abs(correctionDelta.z()) > CORRECTION_EPSILON;
        // A stopped axis belongs to the lower face. Once grounded above it, apply the
        // host offset to later travel instead of snapping back to that old contact point.
        final boolean clearedLedge = historical && correctedSnapshot.horizontalCollision() && !currentHorizontalCollision
            && currentOnGround && !currentContinuousVerticalMovement && laterMovement.y() > CORRECTION_EPSILON
            && currentPosition.y() > authoritativePosition.y() + CORRECTION_EPSILON;
        final boolean stabilizeX = !(clearedLedge && Math.abs(laterMovement.x()) > CORRECTION_EPSILON)
            && (blockedX || (stoppedX && (correctedSnapshot.correctedX() || correctedX)));
        final boolean stabilizeZ = !(clearedLedge && Math.abs(laterMovement.z()) > CORRECTION_EPSILON)
            && (blockedZ || (stoppedZ && (correctedSnapshot.correctedZ() || correctedZ)));

        final boolean laterVerticalDescent = laterMovement.y() < -CORRECTION_EPSILON;
        final boolean laterNonAscendingPosition = laterMovement.y() <= CORRECTION_EPSILON;
        final boolean continuousVerticalMovement = correctedSnapshot.continuousVerticalMovement()
            || currentContinuousVerticalMovement;
        // A pre-jump correction must not shift a newer takeoff or upward step. An airborne correction
        // must not move a later grounded prediction through its new support (for example a
        // bridge block). Corrections for the current tick always use the server height.
        final boolean newerTakeoff = !currentOnGround && (this.lastTakeoffTick > tick
            || (correctedSnapshot.onGround() && authoritativeOnGround
                && (verticalStabilizationInput || !laterNonAscendingPosition)));
        final boolean movedHorizontally = Math.abs(laterMovement.x()) > CORRECTION_EPSILON
            || Math.abs(laterMovement.z()) > CORRECTION_EPSILON;
        final boolean laterLanding = currentOnGround && (!correctedSnapshot.onGround()
            || (movedHorizontally && !authoritativeOnGround && correctionDelta.y() < -CORRECTION_EPSILON));
        final boolean newerGroundedStep = correctedSnapshot.onGround() && authoritativeOnGround && currentOnGround
            && movedHorizontally && !laterNonAscendingPosition;
        final boolean clearedBeforeTakeoff = historical && newerTakeoff && this.lastTakeoffTick > tick
            && correctedSnapshot.onGround() && correctedSnapshot.horizontalCollision() && !currentHorizontalCollision;
        final boolean preserveX = clearedBeforeTakeoff && stabilizeX;
        final boolean preserveZ = clearedBeforeTakeoff && stabilizeZ;
        // The host can still be ascending the ladder when Java has reached its top.
        // Preserve the newer height briefly while the host is still moving upward.
        final boolean recentlyExitedClimb = this.lastClimbingTick >= 0
            && currentTick - this.lastClimbingTick <= CLIMB_EXIT_TICKS && authoritativeVelocity.y() > CORRECTION_EPSILON;
        // The server has already simulated the hit in the corrected frame. A motion
        // packet received later starts the same displacement again on the Java client.
        final boolean aligned = laterMovement.x() * correctionDelta.x() + laterMovement.z() * correctionDelta.z() > CORRECTION_EPSILON;
        // At the surface the server can stop the ascent while Java is still rising.
        final boolean surfaceStop = authoritativeVelocity.y() == 0F && aligned
            && laterMovement.x() * authoritativeVelocity.x() + laterMovement.z() * authoritativeVelocity.z() > CORRECTION_EPSILON;
        final boolean waterImpulse = historical && this.pendingExternalMotionTick >= 0L
            && tick > this.pendingExternalMotionTick && this.waterMotionArrivalTick >= this.pendingExternalMotionTick
            && currentTick > this.waterMotionArrivalTick
            && (tick <= this.waterMotionArrivalTick || aligned)
            && currentTick - this.pendingExternalMotionTick <= EXTERNAL_MOTION_RECONCILE_TICKS
            && !collisionReplay && !authoritativeOnGround && !currentOnGround
            && (authoritativeVelocity.y() > CORRECTION_EPSILON || surfaceStop) && laterMovement.y() > CORRECTION_EPSILON;
        // The first correction after a dry hit contains the host's entire
        // post-impact state. A newer local step may be the same impulse or
        // even a landing predicted before the hit reached us.
        final boolean dryImpulse = this.pendingExternalMotionTick > 0 && this.waterMotionArrivalTick < 0
            && tick == this.pendingExternalMotionTick + 1 && currentTick == tick + 1
            && !collisionReplay && !continuousVerticalMovement && !authoritativeOnGround
            && (currentOnGround && !correctedSnapshot.onGround() && authoritativePosition.y() > currentPosition.y()
                || !currentOnGround && laterMovement.y() > CORRECTION_EPSILON && matchesAirStep(laterMovement, authoritativeVelocity));
        final boolean stabilizeVertical = historical && !waterImpulse && !dryImpulse && (continuousVerticalMovement || recentlyExitedClimb
            || (laterVerticalDescent && currentOnGround) || laterLanding
            || (laterNonAscendingPosition && verticalStabilizationInput) || newerTakeoff || newerGroundedStep);

        // A late impulse can make the first airborne Java tick correspond to an ascent the
        // host has already simulated. Replaying that same displacement doubles the knockback.
        final boolean delayedTakeoff = currentTick == tick + 1 && this.lastTakeoffTick == currentTick
            && this.pendingExternalMotionTick >= 0 && tick > this.pendingExternalMotionTick
            && currentTick - this.pendingExternalMotionTick <= EXTERNAL_MOTION_RECONCILE_TICKS
            && correctedSnapshot.onGround() && !authoritativeOnGround && !currentOnGround
            && !collisionReplay && !continuousVerticalMovement && authoritativeVelocity.y() > CORRECTION_EPSILON
            && authoritativePosition.y() > currentPosition.y() && laterMovement.y() > CORRECTION_EPSILON;
        // A follow-up may confirm the exact point already reached by a late
        // impulse. It must not add the displacement again after velocity sync.
        final boolean confirmedImpulse = this.lastDryMotionTick >= 0 && tick > this.lastDryMotionTick
            && currentTick - this.lastDryMotionTick <= EXTERNAL_MOTION_RECONCILE_TICKS && currentTick == tick + 1
            && !collisionReplay && !continuousVerticalMovement && currentOnGround == authoritativeOnGround
            && currentPosition.distanceTo(authoritativePosition) <= CORRECTION_EPSILON;
        final boolean overlappingImpulse = delayedTakeoff || dryImpulse || confirmedImpulse;
        final Position3f replayDelta = overlappingImpulse || waterImpulse ? authoritativePosition.subtract(currentPosition) : correctionDelta;

        this.snapshots.tailMap(tick, true).replaceAll((snapshotTick, snapshot) -> {
            final Position3f position = snapshot.position().add(replayDelta);
            final Position3f replayed = snapshotTick == tick ? authoritativePosition : new Position3f(
                preserveX ? snapshot.position().x() : stabilizeX ? authoritativePosition.x() : position.x(),
                stabilizeVertical ? snapshot.position().y() : position.y(),
                preserveZ ? snapshot.position().z() : stabilizeZ ? authoritativePosition.z() : position.z()
            );
            return new Snapshot(replayed, snapshot.movement(),
                snapshotTick == tick ? authoritativeOnGround : snapshot.onGround(),
                snapshot.horizontalCollision(), snapshot.continuousVerticalMovement(),
                snapshot.correctedX() || correctedX, snapshot.correctedZ() || correctedZ, snapshot.vehicleMotion(), snapshot.glideVelocity());
        });

        final Position3f replayedPosition = new Position3f(
            preserveX ? currentPosition.x() : stabilizeX ? authoritativePosition.x() : currentPosition.x() + replayDelta.x(),
            stabilizeVertical ? currentPosition.y() : currentPosition.y() + replayDelta.y(),
            preserveZ ? currentPosition.z() : stabilizeZ ? authoritativePosition.z() : currentPosition.z() + replayDelta.z()
        );

        // An older correction must not overwrite the current collision state. A correction
        // for the current tick, however, carries the authoritative on-ground value for it.
        final boolean replayedOnGround = tick == currentTick || dryImpulse ? authoritativeOnGround : currentOnGround;
        return new Correction(replayedPosition, replayedOnGround, true, stabilizeX && !preserveX,
            stabilizeZ && !preserveZ, stabilizeVertical, waterImpulse);
    }

    public VehicleMotion replayVehicleMotion(final long tick, final VehicleMotion authoritative) {
        final Snapshot corrected = this.snapshots.get(tick);
        if (corrected == null || corrected.vehicleMotion() == null) {
            return authoritative;
        }

        final VehicleMotion historical = corrected.vehicleMotion();
        final Position3f velocityDelta = authoritative.velocity().subtract(historical.velocity());
        final float pitchDelta = authoritative.rotation().x() - historical.rotation().x();
        final float yawDelta = MathUtil.wrapDegrees(authoritative.rotation().y() - historical.rotation().y());
        this.snapshots.tailMap(tick, true).replaceAll((snapshotTick, snapshot) -> {
            final VehicleMotion motion = snapshot.vehicleMotion();
            return snapshot.withVehicleMotion(snapshotTick == tick ? authoritative : new VehicleMotion(
                motion.velocity().add(velocityDelta),
                new Position2f(MathUtil.wrapDegrees(motion.rotation().x() + pitchDelta),
                    MathUtil.wrapDegrees(motion.rotation().y() + yawDelta))));
        });
        return this.snapshots.lastEntry().getValue().vehicleMotion();
    }

    private static boolean matchesAirStep(final Position3f movement, final Position3f velocity) {
        // The first step from solid ground also includes the block's friction.
        if (Math.abs((movement.y() - 0.08F) * 0.98F - velocity.y()) > 0.001F) {
            return false;
        }
        return matchesDrag(movement, velocity, 0.91F) || matchesDrag(movement, velocity, 0.91F * 0.6F);
    }

    private static boolean matchesDrag(final Position3f movement, final Position3f velocity, final float drag) {
        return Math.abs(movement.x() * drag - velocity.x()) <= 0.001F
            && Math.abs(movement.z() * drag - velocity.z()) <= 0.001F;
    }

    private static boolean rejectedMovement(final float movement, final float correction, final float velocity,
                                            final float laterMovement) {
        final float direction = Math.signum(movement);
        return Math.abs(movement) > CORRECTION_EPSILON
            && correction * direction < -CORRECTION_EPSILON
            && laterMovement * direction >= -CORRECTION_EPSILON
            && Math.abs(velocity) <= CORRECTION_EPSILON;
    }

    public record VehicleMotion(Position3f velocity, Position2f rotation) {
    }

    public record Correction(Position3f position, boolean onGround, boolean replayed, boolean stopX, boolean stopZ,
                             boolean preserveVertical, boolean waterImpulse) {

        public Correction(final Position3f position, final boolean onGround, final boolean replayed,
                          final boolean stopX, final boolean stopZ, final boolean preserveVertical) {
            this(position, onGround, replayed, stopX, stopZ, preserveVertical, false);
        }

        /**
         * A sub-pixel horizontal adjustment can arrive between simulation and rendering.
         * Send its offset rather than teleporting the client to the previous tick's coordinates.
         */
        public boolean isMinorHorizontalAdjustment(final Position3f current, final boolean grounded) {
            if (!this.replayed || this.stopX || this.stopZ || this.onGround != grounded
                || Math.abs(this.position.y() - current.y()) > CORRECTION_EPSILON) {
                return false;
            }
            final float dx = this.position.x() - current.x();
            final float dz = this.position.z() - current.z();
            return dx * dx + dz * dz <= 1F / 256F; // One sixteenth of a block.
        }

        public boolean changesClientMovement(final Position3f currentPosition, final boolean currentOnGround) {
            return this.stopX || this.stopZ || this.onGround != currentOnGround
                || this.position.distanceTo(currentPosition) > CORRECTION_EPSILON;
        }
    }

    private record Snapshot(Position3f position, Position3f movement, boolean onGround, boolean horizontalCollision,
                            boolean continuousVerticalMovement, boolean correctedX, boolean correctedZ,
                            VehicleMotion vehicleMotion, Position3f glideVelocity) {

        private Snapshot withGlideVelocity(final Position3f velocity) {
            return new Snapshot(this.position, this.movement, this.onGround, this.horizontalCollision,
                this.continuousVerticalMovement, this.correctedX, this.correctedZ, this.vehicleMotion, velocity);
        }

        private Snapshot withVehicleMotion(final VehicleMotion motion) {
            return new Snapshot(this.position, this.movement, this.onGround, this.horizontalCollision,
                this.continuousVerticalMovement, this.correctedX, this.correctedZ, motion, this.glideVelocity);
        }
    }

}
