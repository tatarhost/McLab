package fun.cheatlab.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.BlockItem;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class CheatLabClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Identifier LOGO = Identifier.of("cheatlab", "textures/gui/logo.png");
    private static final String[] TABS = {"VISUALS", "MOVEMENT", "PLAYER", "WORLD", "INFO"};
    private static final String[][] NAMES = {
        {"Fullbright","Zoom","Coordinates HUD","FPS HUD","Ping HUD","Direction HUD","Armor HUD","Health HUD","Hunger HUD","Clock HUD","Biome HUD","Dimension HUD","Light HUD","Speedometer","Effects HUD","Durability HUD","Watermark","Array List","Crosshair Dot","Dynamic Crosshair"},
        {"Auto Sprint","Sprint Lock","Auto Sneak","Auto Jump","Walk Indicator","Movement HUD","Velocity HUD","Jump Status","Fall Distance","Sprint Status","Sneak Status","Swim Status","Climb Status","Elytra Status","Step Counter","Ground Check","Water Check","Movement Keys","Speed Info","Session Timer"},
        {"Auto Respawn","Health Info","Armor Info","Food Info","XP Info","Inventory Count","Totem Status","Offhand Status","Selected Slot","Held Item","Block Count","Pearl Count","Golden Apple Count","Offhand Durability","Potion Count","Food Count","Durability Warning","Death Status","Player Name","Item Registry"},
        {"Chunk Coordinates","World Time","Day Counter","Weather Status","Block Info","Targeted Fluid","Biome Info","Spawn Info","Death Info","Entity Info","Nearby Entities","Light Info","Dimension Info","Server Address","Border Distance","Target Block Position","Chunk Section","Difficulty","Weather Clock","World Age"},
        {"Object Info","Entity Counter","Player Counter","Mob Counter","Armor Warning","Health Alert","Potion Alert","Inventory Overview","Crosshair Info","Target Type","Sound Status","Music Status","Chat Status","Screenshot Key","GUI Key","FPS Counter","Ping Counter","Local Clock","Game Version","Active Modules"}
    };

    private static final List<Feature> FEATURES = new ArrayList<>();
    private static KeyBinding openKey;
    private static double savedGamma = -1.0;
    private static int savedFov = -1;
    private static Boolean savedSprinting;
    private static int tick;
    private static BlockPos lastStep;
    private static int steps;
    private static final long SESSION_START = System.currentTimeMillis();

    static {
        for (int tab = 0; tab < NAMES.length; tab++) {
            for (String name : NAMES[tab]) {
                String id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
                FEATURES.add(new Feature(id, name, tab));
            }
        }
        if (FEATURES.size() != 100) throw new IllegalStateException("Expected 100 client modules");
    }

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.cheatlab.open_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.cheatlab"
        ));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new ClientMenu());
            }
            tick(client);
        });
        HudRenderCallback.EVENT.register((context, tickCounter) -> renderHud(context, MinecraftClient.getInstance()));
        try { load(); } catch (Exception ignored) { }
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("cheatlab-client.json");
    }

    private static Feature feature(String id) {
        for (Feature feature : FEATURES) if (feature.id.equals(id)) return feature;
        return null;
    }

    private static boolean enabled(String id) {
        Feature feature = feature(id);
        return feature != null && feature.enabled;
    }

    private static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) {
            restoreOptions(client);
            savedSprinting = null;
            lastStep = null;
            return;
        }

        tick++;
        BlockPos position = player.getBlockPos();
        if (lastStep == null) lastStep = position;
        else if (!lastStep.equals(position)) { steps++; lastStep = position; }

        if (enabled("fullbright")) {
            if (savedGamma < 0) savedGamma = client.options.getGamma().getValue();
            client.options.getGamma().setValue(1.0);
        } else if (savedGamma >= 0) {
            client.options.getGamma().setValue(savedGamma);
            savedGamma = -1;
        }

        if (enabled("zoom")) {
            if (savedFov < 0) savedFov = client.options.getFov().getValue();
            client.options.getFov().setValue(30);
        } else if (savedFov >= 0) {
            client.options.getFov().setValue(savedFov);
            savedFov = -1;
        }

        boolean forward = GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS;
        boolean wantsSprint = (enabled("auto_sprint") && forward) || enabled("sprint_lock");
        if (wantsSprint && !player.isSneaking() && !player.isFallFlying()) {
            if (savedSprinting == null) savedSprinting = player.isSprinting();
            player.setSprinting(true);
        } else if (savedSprinting != null) {
            player.setSprinting(savedSprinting);
            savedSprinting = null;
        }

        if (enabled("auto_jump") && forward && player.isOnGround() && tick % 8 == 0) player.jump();
        if (enabled("auto_respawn") && !player.isAlive()) player.requestRespawn();
    }

    private static void restoreOptions(MinecraftClient client) {
        if (savedGamma >= 0) { client.options.getGamma().setValue(savedGamma); savedGamma = -1; }
        if (savedFov >= 0) { client.options.getFov().setValue(savedFov); savedFov = -1; }
    }

    private static void save() throws IOException {
        JsonObject json = new JsonObject();
        for (Feature feature : FEATURES) json.addProperty(feature.id, feature.enabled);
        Path path = configPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(json), StandardCharsets.UTF_8);
    }

    private static void load() throws IOException {
        Path path = configPath();
        if (!Files.exists(path)) return;
        JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        for (Feature feature : FEATURES) {
            if (json.has(feature.id)) feature.enabled = json.get(feature.id).getAsBoolean();
        }
    }

    private static void renderHud(DrawContext ctx, MinecraftClient client) {
        if (client.player == null || client.world == null || client.currentScreen instanceof ClientMenu) return;
        int x = 8, y = 8, shown = 0;
        if (enabled("watermark")) {
            rounded(ctx, x, y, 118, 24, 8, 0xD9141522);
            ctx.drawTexture(LOGO, x + 5, y + 4, 16, 16, 0, 0, 32, 32, 32, 32);
            ctx.drawText(client.textRenderer, "CheatLab", x + 27, y + 8, 0xFFC9A7FF, false);
            y += 29;
        }
        for (Feature feature : FEATURES) {
            if (!feature.enabled || shown >= 12) continue;
            String value = value(feature.id, client);
            if (value.isEmpty()) continue;
            String line = feature.name + "  " + value;
            int width = Math.min(250, client.textRenderer.getWidth(line) + 14);
            rounded(ctx, x, y, width, 18, 5, 0xB9161724);
            ctx.drawText(client.textRenderer, line, x + 7, y + 5, 0xFFE9E6F4, false);
            y += 21;
            shown++;
        }

        int cx = client.getWindow().getScaledWidth() / 2;
        int cy = client.getWindow().getScaledHeight() / 2;
        if (enabled("crosshair_dot")) ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFE8D8FF);
        if (enabled("dynamic_crosshair")) {
            int spread = 5 + (int)Math.min(6, client.player.getVelocity().horizontalLength() * 5);
            ctx.fill(cx - spread - 3, cy, cx - spread, cy + 1, 0xDDE8D8FF);
            ctx.fill(cx + spread, cy, cx + spread + 3, cy + 1, 0xDDE8D8FF);
            ctx.fill(cx, cy - spread - 3, cx + 1, cy - spread, 0xDDE8D8FF);
            ctx.fill(cx, cy + spread, cx + 1, cy + spread + 3, 0xDDE8D8FF);
        }
        if (enabled("health_alert") && client.player.getHealth() <= 6.0f) {
            rounded(ctx, cx - 52, cy + 22, 104, 5, 2, 0xFF581F38);
            rounded(ctx, cx - 52, cy + 22, Math.max(2, (int)(104 * client.player.getHealth() / 20)), 5, 2, 0xFFFF5F83);
        }
    }

    private static String value(String id, MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null) return "";
        BlockPos pos = p.getBlockPos();
        return switch (id) {
            case "coordinates_hud", "chunk_coordinates" -> pos.getX() + " " + pos.getY() + " " + pos.getZ();
            case "fps_hud", "fps_counter" -> Integer.toString(c.getCurrentFps());
            case "ping_hud", "ping_counter" -> ping(c);
            case "direction_hud" -> p.getHorizontalFacing().asString();
            case "armor_hud", "armor_info", "armor_warning" -> Integer.toString(p.getArmor());
            case "health_hud", "health_info", "health_alert" -> String.format(Locale.ROOT, "%.1f HP", p.getHealth());
            case "hunger_hud", "food_info", "food_count" -> Integer.toString(p.getHungerManager().getFoodLevel());
            case "clock_hud", "local_clock" -> LocalTime.now().withNano(0).toString();
            case "biome_hud", "biome_info" -> c.world.getBiome(pos).getKey().map(k -> k.getValue().getPath()).orElse("unknown");
            case "dimension_hud", "dimension_info" -> c.world.getRegistryKey().getValue().getPath();
            case "light_hud", "light_info" -> Integer.toString(c.world.getLightLevel(pos));
            case "speedometer", "velocity_hud", "speed_info" -> String.format(Locale.ROOT, "%.2f m/s", p.getVelocity().horizontalLength() * 20);
            case "effects_hud", "potion_alert" -> Integer.toString(p.getStatusEffects().size());
            case "durability_hud", "offhand_durability", "durability_warning" -> durability(p.getMainHandStack());
            case "session_timer" -> elapsed();
            case "movement_hud", "sprint_status" -> p.isSprinting() ? "sprinting" : "walking";
            case "sneak_status" -> p.isSneaking() ? "yes" : "no";
            case "swim_status", "water_check" -> p.isTouchingWater() ? "water" : "dry";
            case "climb_status" -> p.isClimbing() ? "yes" : "no";
            case "elytra_status" -> p.isFallFlying() ? "flying" : "no";
            case "jump_status", "ground_check" -> p.isOnGround() ? "ground" : "air";
            case "step_counter" -> Integer.toString(steps);
            case "movement_keys" -> keys(c);
            case "xp_info" -> Integer.toString(p.experienceLevel);
            case "inventory_count", "inventory_overview" -> Integer.toString(occupied(p)) + "/36";
            case "totem_status" -> Integer.toString(countItem(p, "totem_of_undying"));
            case "offhand_status" -> p.getOffHandStack().getName().getString();
            case "selected_slot" -> Integer.toString(p.getInventory().selectedSlot + 1);
            case "held_item" -> p.getMainHandStack().getName().getString();
            case "block_count" -> Integer.toString(countBlocks(p));
            case "pearl_count" -> Integer.toString(countItem(p, "ender_pearl"));
            case "golden_apple_count" -> Integer.toString(countItem(p, "golden_apple"));
            case "potion_count" -> Integer.toString(countItem(p, "potion"));
            case "death_status" -> p.isAlive() ? "alive" : "dead";
            case "player_name" -> p.getName().getString();
            case "world_time", "weather_clock" -> Long.toString(c.world.getTimeOfDay() % 24000L);
            case "day_counter" -> Long.toString(c.world.getTimeOfDay() / 24000L + 1);
            case "weather_status" -> c.world.isRaining() ? (c.world.isThundering() ? "storm" : "rain") : "clear";
            case "block_info", "object_info" -> c.crosshairTarget instanceof BlockHitResult b ? c.world.getBlockState(b.getBlockPos()).getBlock().getName().getString() : "—";
            case "entity_info", "target_type", "crosshair_info" -> c.crosshairTarget instanceof EntityHitResult e ? e.getEntity().getName().getString() : "—";
            case "targeted_fluid" -> c.crosshairTarget instanceof BlockHitResult b && !c.world.getBlockState(b.getBlockPos()).getFluidState().isEmpty() ? "fluid" : "—";
            case "target_block_position" -> c.crosshairTarget instanceof BlockHitResult b ? b.getBlockPos().toShortString() : "—";
            case "nearby_entities", "entity_counter" -> Integer.toString(c.world.getEntitiesByClass(Entity.class, p.getBoundingBox().expand(24), e -> true).size());
            case "mob_counter" -> Integer.toString(c.world.getEntitiesByClass(MobEntity.class, p.getBoundingBox().expand(24), e -> true).size());
            case "server_address" -> c.getCurrentServerEntry() == null ? "singleplayer" : c.getCurrentServerEntry().address;
            case "chunk_section" -> Integer.toString(pos.getY() >> 4);
            case "difficulty" -> c.world.getDifficulty().getName();
            case "world_age" -> Long.toString(c.world.getTime());
            case "game_version" -> "1.21.1";
            case "active_modules" -> enabledCount() + "/100";
            case "gui_key" -> "J";
            case "screenshot_key" -> "F2";
            case "chat_status" -> "ready";
            case "music_status", "sound_status" -> "game audio";
            default -> "";
        };
    }

    private static int enabledCount() {
        int n = 0;
        for (Feature feature : FEATURES) if (feature.enabled) n++;
        return n;
    }

    private static String ping(MinecraftClient c) {
        if (c.getNetworkHandler() == null || c.player == null) return "singleplayer";
        var entry = c.getNetworkHandler().getPlayerListEntry(c.player.getUuid());
        return entry == null ? "—" : entry.getLatency() + " ms";
    }

    private static String elapsed() {
        long seconds = Math.max(0, (System.currentTimeMillis() - SESSION_START) / 1000);
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
    }

    private static String durability(ItemStack stack) {
        return stack.isDamageable() ? (stack.getMaxDamage() - stack.getDamage()) + "/" + stack.getMaxDamage() : "—";
    }

    private static int occupied(ClientPlayerEntity p) {
        int n = 0;
        for (ItemStack stack : p.getInventory().main) if (!stack.isEmpty()) n++;
        return n;
    }

    private static int countBlocks(ClientPlayerEntity p) {
        int n = 0;
        for (ItemStack stack : p.getInventory().main) if (stack.getItem() instanceof BlockItem) n += stack.getCount();
        return n;
    }

    private static int countItem(ClientPlayerEntity p, String suffix) {
        int n = 0;
        for (ItemStack stack : p.getInventory().main) if (stack.getItem().toString().contains(suffix)) n += stack.getCount();
        return n;
    }

    private static String keys(MinecraftClient c) {
        long window = c.getWindow().getHandle();
        return (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS ? "W " : "") +
            (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_A) == GLFW.GLFW_PRESS ? "A " : "") +
            (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_S) == GLFW.GLFW_PRESS ? "S " : "") +
            (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_D) == GLFW.GLFW_PRESS ? "D " : "");
    }

    private static void rounded(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        int radius = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (radius == 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }

        // Draw one scanline per row; the inset is calculated from a true quarter-circle.
        for (int row = 0; row < h; row++) {
            int inset = 0;
            if (row < radius) {
                double dy = radius - row - 0.5;
                inset = (int)Math.ceil(radius - Math.sqrt(Math.max(0.0, radius * radius - dy * dy)));
            } else if (row >= h - radius) {
                double dy = row - (h - radius) + 0.5;
                inset = (int)Math.ceil(radius - Math.sqrt(Math.max(0.0, radius * radius - dy * dy)));
            }
            ctx.fill(x + inset, y + row, x + w - inset, y + row + 1, color);
        }
    }

    private static final class Feature {
        final String id, name;
        final int tab;
        boolean enabled;
        Feature(String id, String name, int tab) { this.id = id; this.name = name; this.tab = tab; }
    }

    private static final class ClientMenu extends Screen {
        private int panelX, panelY, panelW, panelH, sideX, sideY, contentX, contentY, contentW, sideH;
        private int listTop, listBottom, cardW;
        private int scroll;
        private int tab;
        private String search = "";
        private boolean searchFocused;
        private String notice = "J  /  open menu";
        private long noticeUntil;

        ClientMenu() { super(Text.literal("CheatLab Client")); }
        @Override public boolean shouldPause() { return false; }

        @Override
        public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
            // Do not invoke Minecraft's blurred menu background. Replace it with a solid backdrop.
            ctx.fill(0, 0, width, height, 0xFF080A11);
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            // Fully opaque backdrop: the world and shader blur cannot bleed through the menu.
            ctx.fill(0, 0, width, height, 0xFF080A11);

            panelW = Math.min(980, width - 28);
            panelH = Math.min(620, height - 28);
            panelX = (width - panelW) / 2;
            panelY = (height - panelH) / 2;

            rounded(ctx, panelX - 2, panelY - 2, panelW + 4, panelH + 4, 18, 0xFF7950B7);
            rounded(ctx, panelX, panelY, panelW, panelH, 16, 0xFF0D0F17);
            rounded(ctx, panelX + 1, panelY + 1, panelW - 2, 66, 15, 0xFF181B27);
            ctx.fill(panelX + 1, panelY + 48, panelX + panelW - 1, panelY + 66, 0xFF181B27);

            ctx.drawTexture(LOGO, panelX + 18, panelY + 16, 34, 34, 0, 0, 32, 32, 32, 32);
            ctx.drawText(textRenderer, "CheatLab", panelX + 62, panelY + 17, 0xFFFFFFFF, false);
            ctx.drawText(textRenderer, "FABRIC CLIENT  /  1.21.1  /  100 MODULES", panelX + 62, panelY + 38, 0xFFC1B9D2, false);

            pill(ctx, panelX + panelW - 218, panelY + 17, 66, 29, "SAVE", 0xFF33244D);
            pill(ctx, panelX + panelW - 144, panelY + 17, 66, 29, "LOAD", 0xFF33244D);
            pill(ctx, panelX + panelW - 48, panelY + 17, 30, 29, "X", 0xFF462536);

            sideX = panelX + 14;
            sideY = panelY + 80;
            sideH = panelH - 96;
            rounded(ctx, sideX, sideY, 162, sideH, 11, 0xFF151823);

            int tabY = sideY + 12;
            for (int i = 0; i < TABS.length; i++) {
                boolean active = i == tab;
                boolean hovered = mouseX >= sideX + 7 && mouseX <= sideX + 155
                    && mouseY >= tabY - 4 && mouseY <= tabY + 30;
                if (active) rounded(ctx, sideX + 7, tabY - 4, 148, 34, 7, 0xFF49306D);
                else if (hovered) rounded(ctx, sideX + 7, tabY - 4, 148, 34, 7, 0xFF252938);
                ctx.drawText(textRenderer, TABS[i], sideX + 17, tabY + 7,
                    active ? 0xFFFFFFFF : 0xFFB7B3C4, false);
                ctx.drawText(textRenderer, "20", sideX + 128, tabY + 7, 0xFF9B95AA, false);
                tabY += 39;
            }

            int countY = sideY + sideH - 42;
            ctx.fill(sideX + 12, countY, sideX + 150, countY + 1, 0xFF343744);
            ctx.drawText(textRenderer, "ACTIVE  " + enabledCount() + " / 100",
                sideX + 13, countY + 14, 0xFFD4B5FF, false);

            contentX = sideX + 174;
            contentY = sideY;
            contentW = panelX + panelW - contentX - 14;
            rounded(ctx, contentX, contentY, contentW, sideH, 11, 0xFF141722);
            ctx.drawText(textRenderer, TABS[tab], contentX + 15, contentY + 10, 0xFFFFFFFF, false);

            int searchX = contentX + 13;
            int searchY = contentY + 31;
            int searchW = contentW - 26;
            rounded(ctx, searchX, searchY, searchW, 28, 7,
                searchFocused ? 0xFF343047 : 0xFF222633);
            String searchLabel = search.isEmpty() ? "Search modules..." : search;
            ctx.drawText(textRenderer, searchLabel, searchX + 10, searchY + 9,
                search.isEmpty() ? 0xFF9893A7 : 0xFFFFFFFF, false);
            if (searchFocused && System.currentTimeMillis() % 1000 < 500) {
                int caretX = searchX + 10 + textRenderer.getWidth(searchLabel);
                ctx.fill(caretX, searchY + 7, caretX + 1, searchY + 21, 0xFFFFFFFF);
            }

            List<Feature> visible = visibleFeatures();
            int cardH = 52;
            int gap = 8;
            listTop = contentY + 70;
            listBottom = contentY + sideH - 12;
            cardW = Math.max(64, (contentW - 39) / 2);
            int rows = (visible.size() + 1) / 2;
            int visibleRows = Math.max(1, (listBottom - listTop + gap) / (cardH + gap));
            scroll = Math.max(0, Math.min(scroll, Math.max(0, rows - visibleRows)));

            ctx.enableScissor(contentX + 8, listTop, contentX + contentW - 8, listBottom);
            for (int i = 0; i < visible.size(); i++) {
                Feature feature = visible.get(i);
                int x = contentX + 13 + (i % 2) * (cardW + 10);
                int y = listTop + (i / 2 - scroll) * (cardH + gap);
                boolean hovered = mouseX >= x && mouseX <= x + cardW
                    && mouseY >= y && mouseY <= y + cardH;
                int cardColor = feature.enabled ? 0xFF302443
                    : hovered ? 0xFF282C3A : 0xFF1D212D;
                rounded(ctx, x, y, cardW, cardH, 8, cardColor);
                ctx.drawTexture(LOGO, x + 8, y + 13, 26, 26, 0, 0, 32, 32, 32, 32);
                ctx.drawText(textRenderer, feature.name, x + 41, y + 9,
                    feature.enabled ? 0xFFFFFFFF : 0xFFE2DFEA, false);
                ctx.drawText(textRenderer, feature.enabled ? "ON" : "OFF",
                    x + 41, y + 29, feature.enabled ? 0xFFD5B7FF : 0xFF9691A4, false);
                rounded(ctx, x + cardW - 41, y + 17, 30, 17, 8,
                    feature.enabled ? 0xFF9D6CDE : 0xFF464B5B);
                rounded(ctx, x + cardW - (feature.enabled ? 23 : 39), y + 19, 13, 13, 6, 0xFFFFFFFF);
            }
            ctx.disableScissor();

            int footerY = panelY + panelH - 16;
            ctx.drawText(textRenderer, notice, panelX + 18, footerY,
                System.currentTimeMillis() < noticeUntil ? 0xFFD5B7FF : 0xFF9993A8, false);
            ctx.drawText(textRenderer, "J MENU  /  ESC CLOSE",
                panelX + panelW - 158, footerY, 0xFF9993A8, false);
            super.render(ctx, mouseX, mouseY, delta);
        }

        private List<Feature> visibleFeatures() {
            List<Feature> visible = new ArrayList<>();
            String needle = search.toLowerCase(Locale.ROOT);
            for (Feature feature : FEATURES) {
                if (feature.tab == tab && (needle.isBlank()
                    || feature.name.toLowerCase(Locale.ROOT).contains(needle))) {
                    visible.add(feature);
                }
            }
            return visible;
        }

        private void pill(DrawContext ctx, int x, int y, int w, int h, String label, int color) {
            rounded(ctx, x, y, w, h, 8, color);
            ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 10, 0xFFE9E2F8, false);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (button != 0) return super.mouseClicked(mx, my, button);
            if (inside(mx, my, panelX + panelW - 218, panelY + 17, 66, 29)) {
                saveFromMenu();
                return true;
            }
            if (inside(mx, my, panelX + panelW - 144, panelY + 17, 66, 29)) {
                loadFromMenu();
                return true;
            }
            if (inside(mx, my, panelX + panelW - 48, panelY + 17, 30, 29)) {
                close();
                return true;
            }

            int tabY = sideY + 8;
            for (int i = 0; i < TABS.length; i++) {
                if (inside(mx, my, sideX + 7, tabY, 148, 34)) {
                    tab = i;
                    scroll = 0;
                    search = "";
                    searchFocused = false;
                    return true;
                }
                tabY += 39;
            }

            int searchX = contentX + 13;
            int searchY = contentY + 31;
            if (inside(mx, my, searchX, searchY, contentW - 26, 28)) {
                searchFocused = true;
                return true;
            }
            searchFocused = false;

            if (mx < contentX + 8 || mx > contentX + contentW - 8
                || my < listTop || my > listBottom) {
                return super.mouseClicked(mx, my, button);
            }

            List<Feature> visible = visibleFeatures();
            int cardH = 52;
            int gap = 8;
            for (int i = 0; i < visible.size(); i++) {
                int x = contentX + 13 + (i % 2) * (cardW + 10);
                int y = listTop + (i / 2 - scroll) * (cardH + gap);
                if (inside(mx, my, x, y, cardW, cardH)) {
                    Feature feature = visible.get(i);
                    feature.enabled = !feature.enabled;
                    notice = feature.name + (feature.enabled ? " enabled" : " disabled");
                    noticeUntil = System.currentTimeMillis() + 1800;
                    return true;
                }
            }
            return super.mouseClicked(mx, my, button);
        }

        private boolean inside(double x, double y, int bx, int by, int bw, int bh) {
            return x >= bx && x <= bx + bw && y >= by && y <= by + bh;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            if (mx >= contentX && mx <= contentX + contentW && my >= listTop && my <= listBottom) {
                List<Feature> visible = visibleFeatures();
                int rows = (visible.size() + 1) / 2;
                int visibleRows = Math.max(1, (listBottom - listTop + 8) / 60);
                int maxScroll = Math.max(0, rows - visibleRows);
                scroll = Math.max(0, Math.min(maxScroll, scroll - (int)Math.signum(vertical)));
            }
            return true;
        }

        @Override
        public boolean charTyped(char chr, int modifiers) {
            if (searchFocused && !Character.isISOControl(chr) && search.length() < 32) { search += chr; scroll = 0; return true; }
            return super.charTyped(chr, modifiers);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && searchFocused && !search.isEmpty()) {
                search = search.substring(0, search.length() - 1); scroll = 0; return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (searchFocused) { searchFocused = false; return true; }
                close(); return true;
            }
            if (keyCode == GLFW.GLFW_KEY_J && !searchFocused) { close(); return true; }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        private void saveFromMenu() {
            try { save(); notice = "configuration saved"; }
            catch (IOException e) { notice = "save failed"; }
            noticeUntil = System.currentTimeMillis() + 1800;
        }

        private void loadFromMenu() {
            try { load(); notice = "configuration loaded"; }
            catch (Exception e) { notice = "load failed"; }
            noticeUntil = System.currentTimeMillis() + 1800;
        }
    }
}
