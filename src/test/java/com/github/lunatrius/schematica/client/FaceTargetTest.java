package com.github.lunatrius.schematica.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FaceTargetTest {
    private static final AABB BOX = new AABB(10, 20, 30, 15, 24, 37);

    private static FaceTarget look(final AABB box, final Vec3 eye, final Vec3 at) {
        return FaceTarget.find(box, eye, at.subtract(eye), 200);
    }

    private static Vec3 middle(final AABB box, final Direction face) {
        final Vec3 half = new Vec3(box.getXsize() / 2, box.getYsize() / 2, box.getZsize() / 2);
        return box.getCenter().add(half.multiply(face.getStepX(), face.getStepY(), face.getStepZ()));
    }

    private static Vec3 step(final Direction face, final double amount) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()).scale(amount);
    }

    @Test
    void everyFaceIsPushedAwayFromOutsideAndInside() {
        for (final AABB box : new AABB[] { BOX, new AABB(3, 4, 5, 4, 5, 6), new AABB(-150, -64, -150, 150, 200, 150) }) {
            for (final Direction face : Direction.values()) {
                final Vec3 at = middle(box, face);
                for (final double distance : new double[] { 0.01, 3, 150 }) {
                    final FaceTarget outside = look(box, at.add(step(face, distance)), at);
                    assertEquals(face.getOpposite(), outside.away());
                    assertEquals(distance, outside.distance(), 1.0E-6);
                }
                assertEquals(face, look(box, box.getCenter(), at).away());
            }
        }
    }

    @Test
    void theFaceCountsAndNotTheMainDirectionOfTheView() {
        // Mostly to the south, but onto the top.
        assertEquals(Direction.DOWN, look(BOX, new Vec3(12, 26, 10), new Vec3(12, 24, 31)).away());
        // Mostly down, but onto the north side.
        assertEquals(Direction.SOUTH, look(BOX, new Vec3(12, 60, 28), new Vec3(12, 21, 30)).away());
    }

    @Test
    void missesTheBox() {
        assertNull(look(BOX, new Vec3(12, 30, 33), new Vec3(12, 40, 33)));
        assertNull(look(BOX, new Vec3(0, 24.01, 33), new Vec3(5, 24.01, 33)));
        assertNull(look(BOX, new Vec3(12, 230, 33), new Vec3(12, 24, 33)));
        // Standing on the top and looking up.
        assertNull(look(BOX, new Vec3(12, 24, 33), new Vec3(12, 30, 33)));
    }

    @Test
    void edgesAndCornersGiveOneOfTheirFaces() {
        final Vec3 corner = new Vec3(15, 24, 37);
        final FaceTarget target = look(BOX, corner.add(4, 4, 4), corner.add(-1.0E-6, -1.0E-6, -1.0E-6));
        assertNotNull(target);
        assertEquals(Direction.AxisDirection.NEGATIVE, target.away().getAxisDirection());
        // Just beside an edge, on either side.
        assertEquals(Direction.DOWN, look(BOX, new Vec3(12, 28, 26), new Vec3(12, 24, 30.01)).away());
        assertEquals(Direction.SOUTH, look(BOX, new Vec3(12, 28, 26), new Vec3(12, 23.99, 30)).away());
    }

    /** From outside, the game's own ray through a box has to agree. */
    @Test
    void agreesWithTheGame() {
        final Random random = new Random(1);
        int hits = 0;
        for (int i = 0; i < 20_000; i++) {
            final Vec3 eye = new Vec3(random.nextDouble() * 40 - 8, random.nextDouble() * 40, random.nextDouble() * 40 + 14);
            final Vec3 view = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
            if (BOX.contains(eye)) {
                continue;
            }
            final var expected = AABB.clip(List.of(BOX), eye, eye.add(view.scale(200)), BlockPos.ZERO);
            final FaceTarget actual = FaceTarget.find(BOX, eye, view, 200);
            assertEquals(expected == null, actual == null);
            if (actual != null) {
                hits++;
                assertEquals(expected.getDirection().getOpposite(), actual.away());
                assertEquals(expected.getLocation().distanceTo(eye), actual.distance(), 1.0E-6);
            }
        }
        assertTrue(hits > 100);
    }
}
