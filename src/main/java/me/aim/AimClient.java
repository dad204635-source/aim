package me.aim;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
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
    private int tick;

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
            update(client);
        });
    }

    private void update(Minecraft client) {
        target = null;
        LocalPlayer player = client.player;
        Config config = Config.INSTANCE;
        if (player == null || client.level == null || !config.enabled || client.isPaused()) return;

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
        if (speed > 0) simulate(client, player, speed, arrow);
    }

    private boolean isEnabledThrowable(ItemStack item) {
        Config c = Config.INSTANCE;
        if (item.is(Items.ENDER_PEARL)) return c.pearl;
        if (item.is(Items.SNOWBALL)) return c.snowball;
        return c.egg && (item.is(Items.EGG) || item.is(Items.BLUE_EGG) || item.is(Items.BROWN_EGG));
    }

    private void simulate(Minecraft client, LocalPlayer player, double speed, boolean arrow) {
        Vec3 pos = player.getEyePosition().subtract(0, 0.1, 0);
        Vec3 move = player.position().subtract(player.xo, player.yo, player.zo);
        if (player.onGround()) move = new Vec3(move.x, 0, move.z);
        Vec3 vel = player.getViewVector(1f).scale(speed).add(move);

        List<Vec3> points = new ArrayList<>();
        double travelled = 0, nextDot = 1.5;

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

            double length = pos.distanceTo(end);
            while (nextDot <= travelled + length && length > 0) {
                points.add(pos.lerp(end, (nextDot - travelled) / length));
                nextDot += 0.5;
            }
            travelled += length;

            if (hitBlock || entityHit != null) {
                points.add(end);
                break;
            }
            pos = end;
            if (arrow) vel = vel.scale(drag).add(0, -0.05, 0);
            if (pos.y < client.level.getMinY() - 16) break;
        }

        if (++tick % 2 == 0) {
            DustParticleOptions dust = new DustParticleOptions(target == null ? 0xFFFFFF : 0xFF3333, 0.6f);
            for (Vec3 p : points) client.level.addParticle(dust, p.x, p.y, p.z, 0, 0, 0);
        }
        if (target != null && Config.INSTANCE.message) {
            player.displayClientMessage(Component.literal("§a✔ Попадание: ").append(target.getName()), true);
        }
    }
}
