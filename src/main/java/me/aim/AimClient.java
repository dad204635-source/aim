package me.aim;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AimClient implements ClientModInitializer {
    /** Цель, в которую сейчас попадёт снаряд */
    public static Entity target;
    /** Точки полёта для текущего кадра */
    private List<Vec3> path = new ArrayList<>();
    private boolean landed;

    @Override
    public void onInitializeClient() {
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.aimtrajectory.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) {
                Config.INSTANCE.enabled = !Config.INSTANCE.enabled;
                Config.INSTANCE.save();
                if (client.player != null) {
                    client.player.displayClientMessage(Component.literal(
                            "Траектория: " + (Config.INSTANCE.enabled ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
            if (target != null && Config.INSTANCE.message && client.player != null) {
                client.player.displayClientMessage(
                        Component.literal("§a✔ Попадание: ").append(target.getName()), true);
            }
        });

        WorldRenderEvents.BEFORE_TRANSLUCENT.register(this::renderWorld);
        HudElementRegistry.addLast(ResourceLocation.fromNamespaceAndPath("aimtrajectory", "side_view"),
                (graphics, delta) -> renderSideView(graphics));
    }

    private void update(Minecraft client) {
        target = null;
        path = new ArrayList<>();
        landed = false;
        LocalPlayer player = client.player;
        Config config = Config.INSTANCE;
        if (player == null || client.level == null || !config.enabled) return;
        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        double speed = 0;
        boolean arrow = false;
        if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
            float t = player.getTicksUsingItem() / 20f;
            float power = Math.min((t * t + 2 * t) / 3f, 1f);
            if (config.bow && power >= 0.1f) {
                speed = power * 3;
                arrow = true;
            }
        } else {
            for (InteractionHand hand : InteractionHand.values()) {
                if (isEnabledThrowable(player.getItemInHand(hand))) speed = 1.5;
            }
        }
        if (speed > 0) simulate(client, player, speed, arrow, partial);
    }

    private boolean isEnabledThrowable(ItemStack item) {
        Config c = Config.INSTANCE;
        if (item.is(Items.ENDER_PEARL)) return c.pearl;
        if (item.is(Items.SNOWBALL)) return c.snowball;
        return c.egg && (item.is(Items.EGG) || item.is(Items.BLUE_EGG) || item.is(Items.BROWN_EGG));
    }

    private void simulate(Minecraft client, LocalPlayer player, double speed, boolean arrow, float partial) {
        Vec3 pos = player.getEyePosition(partial).subtract(0, 0.1, 0);
        Vec3 move = player.position().subtract(player.xo, player.yo, player.zo);
        if (player.onGround()) move = new Vec3(move.x, 0, move.z);
        Vec3 vel = player.getViewVector(partial).scale(speed).add(move);

        path.add(pos);

        for (int t = 1; t <= 200 && target == null; t++) {
            boolean water = client.level.getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER);
            double drag = water ? (arrow ? 0.6 : 0.8) : 0.99;
            if (!arrow) vel = vel.add(0, -0.03, 0).scale(drag);

            Vec3 end = pos.add(vel);
            HitResult block = client.level.clip(new ClipContext(
                    pos, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            boolean hitBlock = block.getType() != HitResult.Type.MISS;
            if (hitBlock) end = block.getLocation();

            double margin = Math.max(0, Math.min(0.3, (t - 2) / 20.0));
            double best = Double.MAX_VALUE;
            Vec3 entityHit = null;
            for (Entity e : client.level.getEntities(player, new AABB(pos, end).inflate(1),
                    e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()
                            && !e.isInvisible() && !(e instanceof ArmorStand a && a.isMarker()))) {
                AABB box = e.getBoundingBox().inflate(margin);
                Optional<Vec3> clip = box.contains(pos) ? Optional.of(pos) : box.clip(pos, end);
                if (clip.isPresent() && pos.distanceTo(clip.get()) < best) {
                    best = pos.distanceTo(clip.get());
                    entityHit = clip.get();
                    target = e;
                }
            }
            if (entityHit != null) end = entityHit;

            path.add(end);
            if (hitBlock || entityHit != null) {
                landed = true;
                break;
            }
            pos = end;
            if (arrow) vel = vel.scale(drag).add(0, -0.05, 0);
            if (pos.y < client.level.getMinY() - 16) break;
        }
    }

    /** Линия полёта в мире. Вызывается каждый кадр. */
    private void renderWorld(WorldRenderContext context) {
        Minecraft client = Minecraft.getInstance();
        update(client);
        if (path.size() < 2) return;

        Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
        PoseStack matrices = context.matrices();
        matrices.pushPose();
        matrices.translate(-camera.x, -camera.y, -camera.z);
        PoseStack.Pose pose = matrices.last();
        VertexConsumer lines = context.consumers().getBuffer(RenderType.lines());
        int color = target == null ? 0xFFFFFFFF : 0xFFFF3333;

        for (int i = 1; i < path.size(); i++) {
            line(lines, pose, path.get(i - 1), path.get(i), color);
        }
        if (landed) {
            Vec3 hit = path.get(path.size() - 1);
            line(lines, pose, hit.add(-0.3, 0, 0), hit.add(0.3, 0, 0), color);
            line(lines, pose, hit.add(0, -0.3, 0), hit.add(0, 0.3, 0), color);
            line(lines, pose, hit.add(0, 0, -0.3), hit.add(0, 0, 0.3), color);
        }
        matrices.popPose();
    }

    private static void line(VertexConsumer lines, PoseStack.Pose pose, Vec3 a, Vec3 b, int color) {
        Vec3 n = b.subtract(a).normalize();
        for (Vec3 p : new Vec3[] {a, b}) {
            lines.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                    .setColor(color)
                    .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
        }
    }

    /** Окошко с разрезом местности сбоку: кто стреляет слева, снаряд летит вправо */
    private void renderSideView(GuiGraphics g) {
        Minecraft client = Minecraft.getInstance();
        if (!Config.INSTANCE.sideView || client.options.hideGui || client.level == null || path.size() < 2) return;

        int w = 160, h = 90;
        int left = g.guiWidth() - w - 6, top = 6;
        Vec3 start = path.get(0);
        Vec3 end = path.get(path.size() - 1);
        Vec3 flat = new Vec3(end.x - start.x, 0, end.z - start.z);
        double distance = flat.length();
        if (distance < 0.01) return;
        Vec3 dir = flat.scale(1 / distance);

        double minY = start.y - 2, maxY = start.y + 1;
        for (Vec3 p : path) {
            minY = Math.min(minY, p.y - 1);
            maxY = Math.max(maxY, p.y + 1);
        }
        double scale = Math.min((w - 8) / (distance + 2), (h - 16) / (maxY - minY));
        int originX = left + 4, bottom = top + h - 2;

        g.fill(left, top, left + w, top + h, 0xB0000000);

        // блоки в вертикальной плоскости полёта
        for (int x = originX; x < left + w - 2; x += 2) {
            double d = (x - originX) / scale;
            for (int y = bottom - 2; y > top + 12; y -= 2) {
                double height = minY + (bottom - y) / scale;
                BlockPos block = BlockPos.containing(start.x + dir.x * d, height, start.z + dir.z * d);
                if (!client.level.getBlockState(block).getCollisionShape(client.level, block).isEmpty()) {
                    g.fill(x, y, x + 2, y + 2, 0xFF6B6B6B);
                }
            }
        }

        if (target != null) {
            AABB box = target.getBoundingBox();
            Vec3 c = box.getCenter();
            double d = (c.x - start.x) * dir.x + (c.z - start.z) * dir.z;
            int x = originX + (int) (d * scale);
            int half = Math.max(1, (int) (box.getXsize() * scale / 2));
            g.fill(x - half, bottom - (int) ((box.maxY - minY) * scale),
                    x + half, bottom - (int) ((box.minY - minY) * scale), 0xFFFF5555);
        }

        int color = target == null ? 0xFFFFFFFF : 0xFFFFFF55;
        for (int i = 1; i < path.size(); i++) {
            Vec3 a = path.get(i - 1), b = path.get(i);
            int steps = 1 + (int) (a.distanceTo(b) * scale);
            for (int s = 0; s <= steps; s++) {
                Vec3 p = a.lerp(b, (double) s / steps);
                double d = (p.x - start.x) * dir.x + (p.z - start.z) * dir.z;
                int x = originX + (int) (d * scale);
                int y = bottom - (int) ((p.y - minY) * scale);
                g.fill(x, y, x + 1, y + 1, color);
            }
        }

        g.drawString(client.font, String.format("Дальность %.1f, высота %+.1f", distance, end.y - start.y),
                left + 4, top + 3, 0xFFFFFFFF);
    }
}
