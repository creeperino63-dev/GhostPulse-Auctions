package ghostpulse;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.phys.Vec3;
import java.math.BigDecimal;
import java.util.*;

public final class Auction {
    public record Bid(String name, BigDecimal total) {}
    static ItemStack item = ItemStack.EMPTY;
    static boolean running;
    static String banner = "";
    static long endNanos, bannerStart;
    static int celebrationTicks;
    private static int lastSecond;
    private static final Map<String, Bid> bids = new LinkedHashMap<>();

    static boolean busy() { return running || celebrationTicks > 0; }

    static void start(ItemStack stack, int seconds) {
        if (busy()) return;
        item = stack.copy();
        bids.clear();
        banner = "";
        lastSecond = 11;
        endNanos = System.nanoTime() + seconds * 1_000_000_000L;
        running = true;
    }

    static void cancel() { running = false; celebrationTicks = 0; banner = ""; bids.clear(); }

    static void pay(PaymentParser.Payment p) {
        if (!running || System.nanoTime() >= endNanos) return;
        bids.merge(p.name().toLowerCase(Locale.ROOT), new Bid(p.name(), p.amount()),
                (a, b) -> new Bid(a.name(), a.total().add(b.total())));
        // One sound per accepted payment; distinct from the countdown pling and winner boom.
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f));
    }

    static List<Bid> ranking() {
        return bids.values().stream().sorted(Comparator.comparing(Bid::total).reversed()).toList();
    }

    static int secondsLeft() { return (int) Math.max(0, Math.ceil((endNanos - System.nanoTime()) / 1e9)); }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (running) {
            int s = secondsLeft();
            if (s > 0 && s <= 10 && s < lastSecond) {
                lastSecond = s;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), s <= 3 ? 1.8f : 1.2f));
            }
            if (s == 0) finish(mc);
        } else if (celebrationTicks > 0) {
            if (celebrationTicks % 12 == 0 && ranking().size() > 0 && !banner.startsWith("TIE")) firework(mc);
            celebrationTicks--;
        }
    }

    private static void finish(Minecraft mc) {
        running = false;
        bannerStart = System.nanoTime();
        celebrationTicks = 160;
        List<Bid> top = ranking();
        if (top.isEmpty()) { banner = "NO BIDS – AUCTION ENDED"; return; }
        Bid best = top.get(0);
        if (top.size() > 1 && top.get(1).total().compareTo(best.total()) == 0) {
            banner = "TIE at " + PaymentParser.format(best.total()) + ": " + String.join(", ",
                    top.stream().filter(b -> b.total().compareTo(best.total()) == 0).map(Bid::name).toList());
            return;
        }
        banner = best.name().toUpperCase(Locale.ROOT) + " JUST WON A " + item.getHoverName().getString().toUpperCase(Locale.ROOT)
                + " FOR " + PaymentParser.format(best.total()) + "!";
        Vec3 at = front(mc);
        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 0, 0, 0);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE.value(), 0.8f));
    }

    private static Vec3 front(Minecraft mc) {
        return mc.player.getEyePosition().add(mc.player.getViewVector(1f).scale(3));
    }

    private static void firework(Minecraft mc) {
        var random = mc.level.random;
        Vec3 at = front(mc).add(random.nextDouble() * 3 - 1.5, random.nextDouble() * 1.5, random.nextDouble() * 3 - 1.5);
        mc.level.createFireworks(at.x, at.y, at.z, 0, 0, 0, List.of(new FireworkExplosion(
                FireworkExplosion.Shape.SMALL_BALL, IntList.of(0xFFD700, 0x8A5CFF, 0x35E0FF), IntList.of(), true, true)));
    }
}
