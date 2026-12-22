package com.github.lunatrius.schematica.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** Moves every vertex by a fixed distance. */
record OffsetVertexConsumer(VertexConsumer target, float dx, float dy, float dz) implements VertexConsumer {
    @Override
    public VertexConsumer addVertex(final float x, final float y, final float z) {
        this.target.addVertex(x + this.dx, y + this.dy, z + this.dz);
        return this;
    }

    @Override
    public VertexConsumer setColor(final int red, final int green, final int blue, final int alpha) {
        this.target.setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setUv(final float u, final float v) {
        this.target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(final int u, final int v) {
        this.target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(final int u, final int v) {
        this.target.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(final float x, final float y, final float z) {
        this.target.setNormal(x, y, z);
        return this;
    }
}
