package ghostpulse;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.*;

public final class AuctionScreen extends Screen {
    private record Entry(ItemStack stack, String name, String search) {}
    private static final int[] TIMES = {30, 45, 60};
    private static final List<Entry> all = new ArrayList<>();
    private static Object cacheLevel;
    private static ItemStack selected = ItemStack.EMPTY;
    private static int seconds = 30;
    private final Map<String, Float> hover = new HashMap<>();
    private List<Entry> shown = List.of();
    private EditBox search;
    private int left, scroll, rows;
    private long openedAt, closingAt, lastFrame;
    private float scale = 1, alpha, blend;

    AuctionScreen() { super(Component.literal("GhostPulse_ Auctions")); }

    @Override
    protected void init() {
        left = width / 2 - 130;
        rows = Math.max(1, (height - 120) / 20);
        loadItems();
        String old = search == null ? "" : search.getValue();
        search = new EditBox(font, left + 6, 31, 248, 12, Component.literal("Search"));
        search.setBordered(false);
        search.setValue(old);
        search.setResponder(this::filter);
        addWidget(search); // drawn by hand so it scales and fades with the panel
        setInitialFocus(search);
        filter(old);
    }

    private void loadItems() {
        if (cacheLevel == minecraft.level) return; // built once per world, so reopening does not hitch
        cacheLevel = minecraft.level;
        all.clear();
        var level = minecraft.level;
        // The creative search tab supplies variants (potions, enchanted books); the registry fills any gaps.
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        List<ItemStack> stacks = new ArrayList<>(CreativeModeTabs.searchTab().getDisplayItems());
        Set<Item> seen = new HashSet<>();
        stacks.forEach(s -> seen.add(s.getItem()));
        BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR && !seen.contains(i)).forEach(i -> stacks.add(new ItemStack(i)));
        for (ItemStack stack : stacks) {
            String name = stack.getHoverName().getString();
            var books = stack.get(DataComponents.STORED_ENCHANTMENTS);
            if (books != null) for (var e : books.entrySet())
                name += " (" + Enchantment.getFullname(e.getKey(), e.getIntValue()).getString() + ")";
            ItemStack copy = stack.copy();
            if (books != null) copy.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            all.add(new Entry(copy, name, (name + " " + id).toLowerCase(Locale.ROOT)));
        }
    }

    private void filter(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        shown = all.stream().filter(e -> e.search().contains(q)).toList();
        scroll = 0;
    }

    private static float clamp(float t) { return Math.max(0, Math.min(1, t)); }
    private static float outCubic(float t) { return 1 - (1 - t) * (1 - t) * (1 - t); }
    private static float outBack(float t) { float u = t - 1; return 1 + 2.7f * u * u * u + 1.7f * u * u; }

    private static int fade(int argb, float a) { return ((int) ((argb >>> 24) * clamp(a)) << 24) | (argb & 0xFFFFFF); }

    // Mouse position mapped back into the scaled panel.
    private double local(double v, int size) { return size / 2.0 + (v - size / 2.0) / scale; }

    private boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private float ease(String key, boolean on) {
        float v = hover.getOrDefault(key, 0f);
        v += ((on ? 1 : 0) - v) * blend;
        hover.put(key, v);
        return v;
    }

    private void box(GuiGraphics g, int x, int y, int w, int h, float glow, int color, float a) {
        if (glow > 0.01f) {
            g.fill(x - 2, y - 2, x + w + 2, y + h + 2, fade(0x408A5CFF, a * glow));
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, fade(0x808A5CFF, a * glow));
        }
        g.fill(x, y, x + w, y + h, fade(color, a));
    }

    private void button(GuiGraphics g, double mx, double my, int x, int y, int w, String text, boolean active, float a) {
        float glow = ease(text, over(mx, my, x, y, w, 18));
        int lift = Math.round(glow * 2), slide = Math.round((1 - a) * 12);
        box(g, x, y - lift + slide, w, 18, glow, active ? 0xFF8A5CFF : 0xFF26263A, a);
        if (a > 0.05f) g.drawCenteredString(font, text, x + w / 2, y + 5 - lift + slide, fade(0xFFFFFFFF, a));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        if (openedAt == 0) openedAt = lastFrame = now;
        blend = 1 - (float) Math.exp(-Math.min(0.1f, (now - lastFrame) / 1e9f) * 18);
        lastFrame = now;
        float in = clamp((now - openedAt) / 3.2e8f);
        float out = closingAt == 0 ? 0 : clamp((now - closingAt) / 1.8e8f);
        float inCubic = out * out * out;
        alpha = outCubic(in) * (1 - inCubic);
        scale = (0.75f + 0.25f * outBack(in)) * (1 - 0.25f * inCubic);
        if (closingAt == 0) renderBlurredBackground(g);
        g.fill(0, 0, width, height, fade(0xA0000000, alpha));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        double mx = local(mouseX, width), my = local(mouseY, height);
        float pulse = 0.5f - 0.5f * (float) Math.cos(System.nanoTime() / 6e8); // sine ease in and out
        g.pose().pushMatrix();
        g.pose().translate(width / 2f, height / 2f);
        g.pose().scale(scale, scale);
        g.pose().translate(-width / 2f, -height / 2f);
        box(g, left - 8, 4, 276, height - 8, 0.3f + 0.4f * pulse, 0xF0121219, alpha);
        g.drawCenteredString(font, "GHOSTPULSE_ AUCTION MOD", width / 2, 12, fade(0xFFB99CFF, alpha));
        box(g, left, 25, 260, 18, ease("search", search.isFocused()), 0xFF1D1D2A, alpha);
        search.setTextColor(fade(0xFFFFFFFF, alpha));
        if (alpha > 0.1f) search.render(g, (int) mx, (int) my, delta);
        if (search.getValue().isEmpty()) g.drawString(font, "Search name or minecraft:id", left + 12, 31, fade(0xFF777790, alpha));
        for (int i = 0; i < rows && scroll + i < shown.size(); i++) {
            Entry e = shown.get(scroll + i);
            int y = 48 + i * 20;
            // Staggered entrance for each row.
            float a = alpha * outCubic(clamp((System.nanoTime() - openedAt - i * 2e7f) / 2.5e8f));
            float glow = ease("row" + (scroll + i), over(mx, my, left, y, 260, 19));
            int x = left + Math.round((1 - a) * -20 + glow * 3);
            boolean chosen = ItemStack.isSameItemSameComponents(e.stack(), selected);
            box(g, x, y, 257, 19, glow, chosen ? 0xFF4A3490 : 0xFF1B1B26, a);
            if (a > 0.5f) g.renderItem(e.stack(), x + 3, y + 1); // item icons cannot be alpha faded
            if (a > 0.05f) g.drawString(font, font.plainSubstrByWidth(e.name(), 228), x + 24, y + 6, fade(0xFFFFFFFF, a));
        }
        g.drawString(font, font.plainSubstrByWidth("Selected: " + (selected.isEmpty() ? "none" : selected.getHoverName().getString()), 260),
                left, height - 62, fade(0xFFFFD700, alpha));
        for (int i = 0; i < 3; i++)
            button(g, mx, my, left + i * 88, height - 48, 84, TIMES[i] == 60 ? "1 minute" : TIMES[i] + " seconds", seconds == TIMES[i], alpha);
        button(g, mx, my, left, height - 26, 260, Auction.busy() ? "CANCEL AUCTION" : "START AUCTION", false, alpha);
        g.pose().popMatrix();
        finishClose();
    }

    @Override
    public void onClose() { if (closingAt == 0) closingAt = System.nanoTime(); }

    @Override
    public void tick() { finishClose(); }

    private void finishClose() {
        if (closingAt != 0 && System.nanoTime() - closingAt >= 180_000_000L && minecraft.screen == this) minecraft.setScreen(null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closingAt != 0) return true;
        double mx = local(event.x(), width), my = local(event.y(), height);
        if (event.button() == 0) {
            int row = (int) ((my - 48) / 20);
            if (over(mx, my, left, 48, 260, rows * 20) && scroll + row < shown.size()) {
                selected = shown.get(scroll + row).stack();
                return true;
            }
            for (int i = 0; i < 3; i++)
                if (over(mx, my, left + i * 88, height - 48, 84, 18)) { seconds = TIMES[i]; return true; }
            if (over(mx, my, left, height - 26, 260, 18)) {
                if (Auction.busy()) Auction.cancel();
                else if (!selected.isEmpty()) { Auction.start(selected, seconds); onClose(); }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy) * 3, shown.size() - rows));
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
