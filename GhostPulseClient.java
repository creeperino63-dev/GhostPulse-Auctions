package ghostpulse;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

public final class GhostPulseClient implements ClientModInitializer {
    private static final float DIST = 0.3f; // very close, so walls rarely hide the item
    private static final java.util.Map<String, Float> ROW_Y = new java.util.HashMap<>();
    private static long lastFrame;
    @Override
    public void onInitializeClient() {
        PaymentParser.load();
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("ghostpulse", "main"));
        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.ghostpulse.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_HOME, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (open.consumeClick()) if (mc.screen == null && mc.level != null) mc.setScreen(new AuctionScreen());
            Auction.tick(mc);
        });
        // GAME = server messages only; signed player chat is deliberately ignored.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            var payment = PaymentParser.parse(ChatFormatting.stripFormatting(message.getString()));
            if (payment != null) Auction.pay(payment);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> Auction.cancel());
        WorldRenderEvents.BEFORE_ENTITIES.register(GhostPulseClient::renderItem);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("ghostpulse", "hud"), (g, delta) -> hud(g));
    }

    private static void renderItem(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (!Auction.busy() || mc.level == null) return;
        var state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, Auction.item, ItemDisplayContext.FIXED, mc.level, null, 0);
        var camera = context.worldState().cameraRenderState;
        // Fixed spot in camera space above the crosshair; scaled by FOV so it keeps its screen position and size.
        float tan = (float) Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        float zoom = tan / 0.7f;
        Vector3f offset = new Vector3f(0, 0.26f * DIST * tan, -DIST).rotate(camera.orientation);
        var pose = context.matrices();
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(camera.orientation); // line the item up with the screen
        pose.mulPose(Axis.XP.rotationDegrees(20)); // tilt so the top is visible
        pose.mulPose(Axis.YP.rotationDegrees((System.currentTimeMillis() % 6000) * 0.06f)); // one turn per 6 s
        float size = 0.9f * zoom * DIST / 3f;
        pose.scale(size, size, size);
        state.submit(pose, context.commandQueue(), 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    private static void centered(GuiGraphics g, String text, int x, int y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.drawCenteredString(Minecraft.getInstance().font, text, 0, 0, color);
        g.pose().popMatrix();
    }

    private static void hud(GuiGraphics g) {
        if (!Auction.busy()) return;
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight();
        if (Auction.running) {
            int s = Auction.secondsLeft();
            float pulse = s <= 10 ? 3.2f + 0.3f * (float) Math.abs(Math.sin(System.currentTimeMillis() / 160.0)) : 2f;
            centered(g, String.format("%d:%02d", s / 60, s % 60), w / 2, Math.max(2, (int) (h * 0.26f - 9 * pulse)), pulse, s <= 10 ? 0xFFFF3B3B : 0xFFFFFFFF);
        }
        var ranking = Auction.ranking();
        int rows = Math.min(ranking.size(), 3), x = Math.min(w - 146, w / 2 + (int) (h * 0.14f)), top = (int) (h * 0.28f);
        long now = System.nanoTime();
        float blend = 1f - (float) Math.exp(-Math.min(0.1f, (now - lastFrame) / 1e9f) * 14);
        lastFrame = now;
        if (rows == 0) ROW_Y.clear();
        g.fill(x, top, x + 140, top + 20 + Math.max(rows, 1) * 11, 0xC0101018);
        g.fill(x, top, x + 140, top + 2, 0xFF8A5CFF);
        g.drawString(font, "TOP 3", x + 6, top + 6, 0xFFB99CFF);
        if (rows == 0) g.drawString(font, "Waiting for bids…", x + 6, top + 18, 0xFFAAAAAA);
        for (int i = 0; i < rows; i++) {
            var bid = ranking.get(i);
            String total = PaymentParser.format(bid.total());
            float target = top + 18 + i * 11;
            float current = ROW_Y.getOrDefault(bid.name(), target + 11);
            current += (target - current) * blend;
            ROW_Y.put(bid.name(), current);
            int y = Math.round(current), color = i == 0 ? 0xFFFFD700 : 0xFFFFFFFF;
            g.drawString(font, font.plainSubstrByWidth((i + 1) + ". " + bid.name(), 138 - font.width(total) - 6), x + 6, y, color);
            g.drawString(font, total, x + 134 - font.width(total), y, color);
        }
        if (!Auction.running && !Auction.banner.isEmpty()) {
            float in = Math.min(1f, (System.nanoTime() - Auction.bannerStart) / 4e8f);
            float scale = Math.min(2f, (w - 20f) / Math.max(1, font.width(Auction.banner))) * (0.6f + 0.4f * in);
            int y = h * 2 / 3;
            g.fill(0, y - 14, w, y + 48, 0xD0101018);
            g.fill(0, y - 14, w, y - 12, 0xFFFFD700);
            centered(g, Auction.banner, w / 2, y, scale, 0xFFFFD700);
            g.renderItem(Auction.item, w / 2 - 8, y + 24);
        }
    }
}
