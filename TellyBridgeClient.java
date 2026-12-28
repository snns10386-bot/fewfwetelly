package com.example.tellybridge;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class TellyBridgeClient implements ClientModInitializer {
    private static final float TURN_SPEED = 60f;
    private static final int TURN_AROUND_TICK = 2;
    private static final int TURN_FORWARD_TICK = 9;
    private static final double REACH = 4.5;

    private KeyMapping toggle;
    private boolean running;
    private Direction dir;
    private BlockPos next;
    private int airTicks;

    @Override
    public void onInitializeClient() {
        toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "Toggle Telly Bridge", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F, KeyMapping.Category.MISC));
        ClientTickEvents.START_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            running = false;
            return;
        }
        while (toggle.consumeClick()) {
            if (running) stop(mc, "Stopped");
            else start(mc);
        }
        if (!running) return;

        if (mc.gui.screen() != null) { stop(mc, "Stopped: menu opened"); return; }
        if (!mc.player.isAlive() || mc.player.getY() < next.getY() - 1) { stop(mc, "Stopped: fell"); return; }
        if (!holdBlock(mc)) { stop(mc, "Stopped: out of blocks"); return; }

        airTicks = mc.player.onGround() ? 0 : airTicks + 1;
        boolean turn = airTicks >= TURN_AROUND_TICK && airTicks < TURN_FORWARD_TICK;

        float yaw = dir.toYRot();
        float diff = Mth.wrapDegrees(yaw + (turn ? 180f : 0f) - mc.player.getYRot());
        mc.player.setYRot(mc.player.getYRot() + Mth.clamp(diff, -TURN_SPEED, TURN_SPEED));
        if (turn) place(mc);
        else mc.player.setXRot(20f);

        boolean facingBack = Math.abs(Mth.wrapDegrees(mc.player.getYRot() - yaw)) > 90f;
        mc.options.keyUp.setDown(!facingBack);
        mc.options.keyDown.setDown(facingBack);
        mc.options.keySprint.setDown(true);
        mc.options.keyJump.setDown(true);
        if (!facingBack) mc.player.setSprinting(true);
    }

    private void start(Minecraft mc) {
        if (!mc.player.onGround() || !holdBlock(mc)) {
            say(mc, "Stand on a block with blocks in your hotbar");
            return;
        }
        dir = mc.player.getDirection();
        BlockPos under = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.5, mc.player.getZ());
        if (isEmpty(mc, under)) under = under.relative(dir.getOpposite());
        if (isEmpty(mc, under)) { say(mc, "No block under you"); return; }
        next = under.relative(dir);
        airTicks = 0;
        running = true;
        say(mc, "Started");
    }

    private void stop(Minecraft mc, String why) {
        running = false;
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.player.setYRot(dir.toYRot());
        say(mc, why);
    }

    private void place(Minecraft mc) {
        for (int i = 0; i < 16 && !isEmpty(mc, next); i++) next = next.relative(dir);
        BlockPos support = next.relative(dir.getOpposite());
        if (isEmpty(mc, support)) return;

        Vec3 hit = Vec3.atCenterOf(support).add(dir.getStepX() * 0.5, 0, dir.getStepZ() * 0.5);
        Vec3 d = hit.subtract(mc.player.getEyePosition());
        boolean pastFace = d.x * dir.getStepX() + d.z * dir.getStepZ() < 0;
        if (!pastFace || d.length() > REACH) return;

        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))));
        BlockHitResult result = new BlockHitResult(hit, dir, support, false);
        if (mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, result).consumesAction()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
            next = next.relative(dir);
        }
    }

    private boolean holdBlock(Minecraft mc) {
        if (isBlock(mc, mc.player.getMainHandItem())) return true;
        for (int i = 0; i < 9; i++) {
            if (isBlock(mc, mc.player.getInventory().getItem(i))) {
                mc.player.getInventory().setSelectedSlot(i);
                return true;
            }
        }
        return false;
    }

    private boolean isBlock(Minecraft mc, ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && item.getBlock().defaultBlockState().isCollisionShapeFullBlock(mc.level, BlockPos.ZERO);
    }

    private boolean isEmpty(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockState(pos).canBeReplaced();
    }

    private void say(Minecraft mc, String msg) {
        mc.player.sendOverlayMessage(Component.literal("[Telly] " + msg));
    }
}
