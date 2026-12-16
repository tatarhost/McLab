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
            case "session_timer", "session_timer" -> elapsed();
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
        int radius = Math.max(0, Math.min(r, Math.min(w / 2, h / 2)));
        ctx.fill(x + radius, y, x + w - radius, y + h, color);
        for (int dy = 0; dy < radius; dy++) {
            int dx = (int)Math.ceil(radius - Math.sqrt((double)radius * radius - (double)(radius - dy) * (radius - dy)));
            ctx.fill(x + dx, y + dy, x + w - dx, y + dy + 1, color);
            ctx.fill(x + dx, y + h - dy - 1, x + w - dx, y + h - dy, color);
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
        private int scroll;
        private int tab;
        private String search = "";
        private boolean searchFocused;
        private String notice = "J  /  open menu";
        private long noticeUntil;

        ClientMenu() { super(Text.literal("CheatLab Client")); }
        @Override public boolean shouldPause() { return false; }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            ctx.fill(0, 0, width, height, 0x99050910);
            panelW = Math.min(980, width - 24);
            panelH = Math.min(620, height - 24);
            panelX = (width - panelW) / 2;
            panelY = (height - panelH) / 2;
            rounded(ctx, panelX - 2, panelY - 2, panelW + 4, panelH + 4, 20, 0x806F4BBB);
            rounded(ctx, panelX, panelY, panelW, panelH, 18, 0xF40B0D14);
            rounded(ctx, panelX + 1, panelY + 1, panelW - 2, 68, 17, 0xFF171923);
            ctx.fill(panelX + 1, panelY + 48, panelX + panelW - 1, panelY + 68, 0xFF171923);
            ctx.drawTexture(LOGO, panelX + 18, panelY + 17, 32, 32, 0, 0, 32, 32, 32, 32);
            ctx.drawText(textRenderer, "CheatLab", panelX + 60, panelY + 18, 0xFFF2EDFF, false);
            ctx.drawText(textRenderer, "FABRIC CLIENT  /  1.21.1  /  100 MODULES", panelX + 60, panelY + 38, 0xFF9A95AA, false);
            pill(ctx, panelX + panelW - 214, panelY + 19, 76, 28, "SAVE", 0xFF29213D);
            pill(ctx, panelX + panelW - 128, panelY + 19, 76, 28, "LOAD", 0xFF29213D);
            pill(ctx, panelX + panelW - 42, panelY + 19, 24, 28, "×", 0xFF392034);

            sideX = panelX + 14;
            sideY = panelY + 84;
            sideH = panelH - 100;
            rounded(ctx, sideX, sideY, 162, sideH, 13, 0xFF12141D);
            int ty = sideY + 12;
            for (int i = 0; i < TABS.length; i++) {
                if (i == tab) rounded(ctx, sideX + 8, ty - 4, 146, 34, 8, 0xFF332354);
                ctx.drawText(textRenderer, TABS[i], sideX + 18, ty + 6, i == tab ? 0xFFD8BFFF : 0xFFA8A4B5, false);
                ctx.drawText(textRenderer, "20", sideX + 126, ty + 6, 0xFF777184, false);
                ty += 40;
            }
            int countY = sideY + sideH - 48;
            ctx.fill(sideX + 12, countY, sideX + 150, countY + 1, 0xFF2A2B37);
            ctx.drawText(textRenderer, "ACTIVE  " + enabledCount() + " / 100", sideX + 13, countY + 14, 0xFFB88CFF, false);

            contentX = sideX + 174;
            contentY = sideY;
            contentW = panelX + panelW - contentX - 14;
            rounded(ctx, contentX, contentY, contentW, sideH, 13, 0xFF11131B);
            ctx.drawText(textRenderer, TABS[tab], contentX + 16, contentY + 12, 0xFFE9E3F8, false);
            rounded(ctx, contentX + 14, contentY + 32, contentW - 28, 27, 8, searchFocused ? 0xFF302842 : 0xFF20222E);
            ctx.drawText(textRenderer, search.isEmpty() ? "Search modules..." : search, contentX + 25, contentY + 41, search.isEmpty() ? 0xFF777184 : 0xFFEDE8F7, false);

            List<Feature> visible = new ArrayList<>();
            String needle = search.toLowerCase(Locale.ROOT);
            for (Feature feature : FEATURES) {
                if (feature.tab == tab && (needle.isBlank() || feature.name.toLowerCase(Locale.ROOT).contains(needle))) visible.add(feature);
            }
            int cardW = (contentW - 40) / 2, cardH = 54, gap = 8, top = contentY + 72;
            int rows = (visible.size() + 1) / 2;
            int maxRows = Math.max(1, (sideH - 82) / (cardH + gap));
            scroll = Math.max(0, Math.min(scroll, Math.max(0, rows - maxRows)));
            for (int i = 0; i < visible.size(); i++) {
                Feature f = visible.get(i);
                int x = contentX + 14 + (i % 2) * (cardW + 10);
                int y = top + (i / 2) * (cardH + gap) - scroll * (cardH + gap);
                if (y + cardH < top || y > contentY + sideH - 8) continue;
                rounded(ctx, x, y, cardW, cardH, 9, f.enabled ? 0xFF29213B : 0xFF1B1D28);
                ctx.drawTexture(LOGO, x + 9, y + 13, 26, 26, 0, 0, 32, 32, 32, 32);
                ctx.drawText(textRenderer, f.name, x + 42, y + 10, f.enabled ? 0xFFF0E8FF : 0xFFDDDAE7, false);
                ctx.drawText(textRenderer, f.enabled ? "ENABLED" : "DISABLED", x + 42, y + 30, f.enabled ? 0xFFC9A7FF : 0xFF898598, false);
                rounded(ctx, x + cardW - 44, y + 17, 32, 18, 9, f.enabled ? 0xFF9B64FF : 0xFF41414D);
                rounded(ctx, x + cardW - (f.enabled ? 24 : 41), y + 20, 12, 12, 6, 0xFFF4F0FF);
            }
            int fy = panelY + panelH - 17;
            ctx.drawText(textRenderer, notice, panelX + 18, fy, System.currentTimeMillis() < noticeUntil ? 0xFFC9A7FF : 0xFF777386, false);
            ctx.drawText(textRenderer, "J MENU   /   ESC CLOSE", panelX + panelW - 166, fy, 0xFF777386, false);
            super.render(ctx, mouseX, mouseY, delta);
        }

        private void pill(DrawContext ctx, int x, int y, int w, int h, String label, int color) {
            rounded(ctx, x, y, w, h, 8, color);
            ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 10, 0xFFE9E2F8, false);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (button != 0) return super.mouseClicked(mx, my, button);
            if (inside(mx, my, panelX + panelW - 214, panelY + 19, 76, 28)) { saveFromMenu(); return true; }
            if (inside(mx, my, panelX + panelW - 128, panelY + 19, 76, 28)) { loadFromMenu(); return true; }
            if (inside(mx, my, panelX + panelW - 42, panelY + 19, 24, 28)) { close(); return true; }
            int ty = sideY + 8;
            for (int i = 0; i < TABS.length; i++) {
                if (inside(mx, my, sideX + 7, ty, 148, 34)) { tab = i; scroll = 0; search = ""; searchFocused = false; return true; }
                ty += 40;
            }
            if (inside(mx, my, contentX + 14, contentY + 32, contentW - 28, 27)) { searchFocused = true; return true; }
            searchFocused = false;
            List<Feature> visible = new ArrayList<>();
            String needle = search.toLowerCase(Locale.ROOT);
            for (Feature f : FEATURES) if (f.tab == tab && (needle.isBlank() || f.name.toLowerCase(Locale.ROOT).contains(needle))) visible.add(f);
            int cardW = (contentW - 40) / 2, cardH = 54, gap = 8, top = contentY + 72;
            for (int i = 0; i < visible.size(); i++) {
                int x = contentX + 14 + (i % 2) * (cardW + 10);
                int y = top + (i / 2) * (cardH + gap) - scroll * (cardH + gap);
                if (inside(mx, my, x, y, cardW, cardH)) {
                    Feature f = visible.get(i);
                    f.enabled = !f.enabled;
                    notice = f.name + (f.enabled ? " enabled" : " disabled");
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
            scroll = Math.max(0, scroll - (int)Math.signum(vertical));
            return true;
        }

        @Override
        public boolean charTyped(char chr, int modifiers) {
            if (searchFocused && !Character.isISOControl(chr)) { search += chr; scroll = 0; return true; }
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
