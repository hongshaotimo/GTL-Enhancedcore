package com.gtl.enhancedcore.client.builder;

import com.gtl.enhancedcore.integration.terminal.LampPlacement;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

import static org.lwjgl.opengl.GL15.*;

/** Immutable atlas vertices shared by every flying copy of a state. No entity or block-entity renderer per slot. */
final class BuilderBlockMesh {
    final int buffer, solid, glass, farFirst, farSolid, farGlass;
    private static final Direction[] FACES = Direction.values();

    BuilderBlockMesh(BlockState state) {
        var mc = Minecraft.getInstance();
        var baked = mc.getBlockRenderer().getBlockModel(state);
        var random = RandomSource.create(42L);
        var opaque = new FloatArrayList();
        var translucent = new FloatArrayList();
        var faces = new BakedQuad[6];
        boolean glassMaterial = false;
        if (state.getRenderShape() == RenderShape.MODEL) {
            for (var layer : baked.getRenderTypes(state, random, ModelData.EMPTY)) {
                boolean glassLayer = layer == RenderType.translucent() || layer == RenderType.tripwire();
                glassMaterial |= glassLayer;
                var sink = glassLayer ? translucent : opaque;
                append(baked, state, state, ItemStack.EMPTY, layer, random, sink, faces);
            }
        }
        var particle = baked.getParticleIcon(ModelData.EMPTY);
        if (opaque.isEmpty() && translucent.isEmpty()) {
            // LDLib's world-dependent GT lamp model has neither faces nor an icon outside a
            // block render context. Use the *same block's* baked item model (with its lamp state).
            var stack = LampPlacement.returnedStack(state);
            if (!stack.isEmpty()) {
                var item = mc.getItemRenderer().getModel(stack, mc.level, null, 42);
                if (item != mc.getModelManager().getMissingModel()) {
                    for (var pass : item.getRenderPasses(stack, false))
                        append(pass, null, state, stack, null, random, glassMaterial ? translucent : opaque, faces);
                    if (missing(particle)) particle = item.getParticleIcon(ModelData.EMPTY);
                }
            }
        }
        boolean empty = opaque.isEmpty() && translucent.isEmpty();
        if (empty) shell(glassMaterial ? translucent : opaque, state, faces, particle);
        solid = opaque.size() / BuilderInstances.STRIDE;
        glass = translucent.size() / BuilderInstances.STRIDE;
        opaque.addAll(translucent);
        farFirst = solid + glass;
        // Keep cutouts, panes, frames and custom silhouettes. Only elaborate opaque complete cubes
        // use a six-face version at range; the slot count, atlas faces and world axes stay unchanged.
        if (!empty && glass == 0 && solid > 96 && state.isCollisionShapeFullBlock(mc.level, net.minecraft.core.BlockPos.ZERO)) {
            shell(opaque, state, faces, particle);
            farSolid = 24; farGlass = 0;
        } else { farSolid = solid; farGlass = glass; }
        buffer = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, opaque.toFloatArray(), GL_STATIC_DRAW);
    }

    int first(boolean far) { return far && farSolid != solid ? farFirst : 0; }
    void close() { glDeleteBuffers(buffer); }
    private static float bits(int n) { return Float.intBitsToFloat(n); }

    private static boolean missing(TextureAtlasSprite sprite) {
        return sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation());
    }

    private static void append(BakedModel model, BlockState query, BlockState state, ItemStack stack, RenderType layer,
                               RandomSource random, FloatArrayList sink, BakedQuad[] faces) {
        var mc = Minecraft.getInstance();
        for (int side = 0; side <= 6; side++) {
            random.setSeed(42L);
            for (var quad : model.getQuads(query, side == 6 ? null : FACES[side], random, ModelData.EMPTY, layer)) {
                if (missing(quad.getSprite())) continue;
                int tint = !quad.isTinted() ? -1 : stack.isEmpty()
                        ? mc.getBlockColors().getColor(state, null, null, quad.getTintIndex())
                        : mc.getItemColors().getColor(stack, quad.getTintIndex());
                var face = quad.getDirection();
                if (faces[face.ordinal()] == null) faces[face.ordinal()] = quad;
                var data = quad.getVertices();
                int stride = data.length / 4;
                float shade = mc.level.getShade(face, quad.isShade());
                for (int i = 0; i < 4; i++) {
                    int v = i * stride, color = data[v + 3];
                    vertex(sink, bits(data[v]) - .5f, bits(data[v+1]) - .5f, bits(data[v+2]) - .5f,
                            (color & 255) * ((tint >> 16) & 255) * (shade / 65025f),
                            ((color >>> 8) & 255) * ((tint >> 8) & 255) * (shade / 65025f),
                            ((color >>> 16) & 255) * (tint & 255) * (shade / 65025f), (color >>> 24) / 255f,
                            bits(data[v+4]), bits(data[v+5]));
                }
            }
        }
    }

    private static void vertex(FloatArrayList out, float x, float y, float z, float r, float g, float b,
                               float a, float u, float v) {
        out.add(x); out.add(y); out.add(z); out.add(r); out.add(g); out.add(b); out.add(a); out.add(u); out.add(v);
    }

    private static void shell(FloatArrayList out, BlockState state, BakedQuad[] faces, TextureAtlasSprite particle) {
        var mc = Minecraft.getInstance();
        for (Direction d : FACES) {
            var q = faces[d.ordinal()];
            var sprite = q == null ? particle : q.getSprite();
            int rgb = q != null && q.isTinted() ? mc.getBlockColors().getColor(state, null, null, q.getTintIndex()) : -1;
            float s = mc.level.getShade(d, true) / 255f;
            int nx = d.getStepX(), ny = d.getStepY(), nz = d.getStepZ();
            // Right and up span this face with outward winding. The inset stays inside its atlas sprite at every mip.
            int rx = nz != 0 ? nz : ny != 0 ? 1 : 0, rz = -nx;
            int ux = ny * rz, uy = nz * rx - nx * rz, uz = -ny * rx;
            for (int i = 0; i < 4; i++) {
                int x = (i == 1 || i == 2) ? 1 : -1, y = i >= 2 ? 1 : -1;
                vertex(out, (nx + rx*x + ux*y)*.5f, (ny + uy*y)*.5f, (nz + rz*x + uz*y)*.5f,
                        ((rgb >> 16) & 255)*s, ((rgb >> 8) & 255)*s, (rgb & 255)*s, 1,
                        sprite.getU(x < 0 ? .05 : 15.95), sprite.getV(y > 0 ? .05 : 15.95));
            }
        }
    }
}
