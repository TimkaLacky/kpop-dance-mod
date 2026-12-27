package com.timka.kpopbattle;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import java.io.File;
import java.util.*;

public class KpopBattleClient implements ClientModInitializer {
    private static KeyBinding devConsoleKey;
    private static KeyBinding startBattleKey;

    // Настройки: [0]=голова, [1]=туловище, [2]=руки/ноги, [3]=вращение
    public static final Map<String, float[]> DANCE_SETTINGS = new HashMap<>();
    public static final List<String> ALL_TARGETS = new ArrayList<>();

    public static boolean inBattle = false;
    public static LivingEntity opponent = null;
    public static int playerScore = 0;
    public static int mobScore = 0;
    public static int battleTicks = 0;
    public static String expectedKey = "W";
    public static String currentTrackName = "Нет трека";

    private static Clip currentClip = null;
    private static File tracksFolder;

    private static final String[] KEYS = {"W", "A", "S", "D", "Q", "E"};
    private static final int[] GLFW_KEYS = {
            GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_S,
            GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_E
    };
    private static final boolean[] KEY_WAS_DOWN = new boolean[6];
    private static final Random RANDOM = new Random();

    @Override
    public void onInitializeClient() {
        tracksFolder = new File(MinecraftClient.getInstance().runDirectory, "kpop_tracks");
        if (!tracksFolder.exists()) tracksFolder.mkdirs();

        devConsoleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Dev Console (timkatop)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8, "K-Pop Dance Battle"
        ));
        startBattleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Start K-Pop Battle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, "K-Pop Dance Battle"
        ));

        ALL_TARGETS.add("player");
        ALL_TARGETS.add("minecraft:sheep");
        ALL_TARGETS.add("minecraft:cow");
        ALL_TARGETS.add("minecraft:chicken");
        for (Identifier id : Registries.ENTITY_TYPE.getIds()) {
            String s = id.toString();
            if (!ALL_TARGETS.contains(s)) ALL_TARGETS.add(s);
        }

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;

            while (devConsoleKey.wasPressed()) {
                client.setScreen(new DevAuthScreen());
            }

            while (startBattleKey.wasPressed()) {
                if (!inBattle && client.targetedEntity instanceof LivingEntity target) {
                    inBattle = true;
                    opponent = target;
                    playerScore = 0;
                    mobScore = 0;
                    battleTicks = 300;
                    expectedKey = KEYS[RANDOM.nextInt(KEYS.length)];
                    playRandomTrack(client);
                    client.player.sendMessage(Text.literal("§d[K-POP BATTLE] §fБатл начался! Жми §eW A S D Q E§f!"), false);
                }
            }

            if (inBattle && opponent != null && opponent.isAlive()) {
                battleTicks--;

                float[] mobDance = getDanceSettings(opponent);
                opponent.setYaw(opponent.getYaw() + mobDance[3]);
                if (battleTicks % 15 == 0) {
                    mobScore += 45 + RANDOM.nextInt(35);
                }

                long window = client.getWindow().getHandle();
                for (int i = 0; i < 6; i++) {
                    boolean pressed = InputUtil.isKeyPressed(window, GLFW_KEYS[i]);
                    if (pressed && !KEY_WAS_DOWN[i]) {
                        if (KEYS[i].equals(expectedKey)) {
                            playerScore += 100;
                            float[] playerDance = getDanceSettings(client.player);
                            client.player.setYaw(client.player.getYaw() + playerDance[3]);
                            if (client.player.isOnGround()) {
                                client.player.addVelocity(0, 0.32, 0);
                            }
                            expectedKey = KEYS[RANDOM.nextInt(KEYS.length)];
                        } else {
                            playerScore = Math.max(0, playerScore - 20);
                        }
                    }
                    KEY_WAS_DOWN[i] = pressed;
                }

                if (battleTicks <= 0) {
                    stopTrack();
                    if (playerScore > mobScore) {
                        client.player.sendMessage(Text.literal("§a§lПОБЕДА! §fТы перетанцевал моба (" + playerScore + " vs " + mobScore + ")!"), false);
                    } else {
                        client.player.sendMessage(Text.literal("§c§lПОРАЖЕНИЕ! §fМоб станцевал лучше (" + playerScore + " vs " + mobScore + ")!"), false);
                    }
                    inBattle = false;
                    opponent = null;
                }
            } else if (inBattle) {
                stopTrack();
                inBattle = false;
            }
        });

        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> {
            if (!inBattle) return;
            MinecraftClient client = MinecraftClient.getInstance();
            int w = client.getWindow().getScaledWidth();
            drawContext.drawCenteredTextWithShadow(client.textRenderer, Text.literal("§d★ K-POP DANCE BATTLE ★ §7(" + currentTrackName + ")"), w / 2, 12, 0xFFFFFF);
            drawContext.drawCenteredTextWithShadow(client.textRenderer, Text.literal("§aТы: " + playerScore + "  §f|  §cМоб: " + mobScore), w / 2, 26, 0xFFFFFF);
            drawContext.drawCenteredTextWithShadow(client.textRenderer, Text.literal("§e§lЖМИ КЛАВИШУ: [ " + expectedKey + " ]"), w / 2, 44, 0xFFFF00);
            drawContext.drawCenteredTextWithShadow(client.textRenderer, Text.literal("Время: " + (battleTicks / 20) + " сек"), w / 2, 60, 0xCCCCCC);
        });
    }

    public static boolean isDancing(Entity entity) {
        if (!inBattle) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        return entity == opponent || entity == client.player;
    }

    public static float[] getDanceSettings(Entity entity) {
        MinecraftClient client = MinecraftClient.getInstance();
        String id = (entity == client.player) ? "player" : Registries.ENTITY_TYPE.getId(entity.getType()).toString();
        return DANCE_SETTINGS.getOrDefault(id, new float[]{1.0f, 1.0f, 1.5f, 8.0f});
    }

    private static void playRandomTrack(MinecraftClient client) {
        stopTrack();
        File[] files = tracksFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav"));
        if (files == null || files.length == 0) {
            currentTrackName = "Закинь .wav в .minecraft/kpop_tracks";
            return;
        }
        File chosen = files[RANDOM.nextInt(files.length)];
        currentTrackName = chosen.getName().replace(".wav", "");
        try {
            AudioInputStream audioIn = AudioSystem.getAudioInputStream(chosen);
            currentClip = AudioSystem.getClip();
            currentClip.open(audioIn);
            currentClip.start();
        } catch (Exception e) {
            currentTrackName = "Ошибка трека";
        }
    }

    private static void stopTrack() {
        if (currentClip != null) {
            if (currentClip.isRunning()) currentClip.stop();
            currentClip.close();
            currentClip = null;
        }
    }

    public static class DevAuthScreen extends Screen {
        private TextFieldWidget passField;
        private String msg = "Введите пароль разработчика:";

        protected DevAuthScreen() { super(Text.literal("Dev Console")); }

        @Override
        protected void init() {
            int cx = this.width / 2, cy = this.height / 2;
            passField = new TextFieldWidget(this.textRenderer, cx - 100, cy - 20, 200, 20, Text.literal("Password"));
            this.addDrawableChild(passField);
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Войти"), btn -> {
                if (passField.getText().equals("timkatop")) {
                    this.client.setScreen(new DanceEditorScreen());
                } else {
                    msg = "§cНеверный пароль!";
                }
            }).dimensions(cx - 50, cy + 10, 100, 20).build());
        }

        @Override
        public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            super.render(context, mouseX, mouseY, delta);
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(msg), this.width / 2, this.height / 2 - 40, 0xFFFFFF);
        }
    }

    public static class DanceEditorScreen extends Screen {
        private int targetIndex = 0;

        protected DanceEditorScreen() { super(Text.literal("K-Pop Dance Editor")); }

        @Override
        protected void init() {
            int cx = this.width / 2, cy = this.height / 2;

            this.addDrawableChild(ButtonWidget.builder(Text.literal("< Предыдущий"), btn -> {
                targetIndex = (targetIndex - 1 + ALL_TARGETS.size()) % ALL_TARGETS.size();
            }).dimensions(cx - 155, cy - 45, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Следующий >"), btn -> {
                targetIndex = (targetIndex + 1) % ALL_TARGETS.size();
            }).dimensions(cx + 5, cy - 45, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Голова +0.5"), btn -> modify(0, 0.5f))
                    .dimensions(cx - 155, cy - 15, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Туловище +0.5"), btn -> modify(1, 0.5f))
                    .dimensions(cx + 5, cy - 15, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Руки/Ноги +0.5"), btn -> modify(2, 0.5f))
                    .dimensions(cx - 155, cy + 15, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Вращение +4"), btn -> modify(3, 4.0f))
                    .dimensions(cx + 5, cy + 15, 150, 20).build());

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Сбросить танец"), btn -> {
                DANCE_SETTINGS.remove(ALL_TARGETS.get(targetIndex));
            }).dimensions(cx - 75, cy + 45, 150, 20).build());
        }

        private void modify(int index, float add) {
            String id = ALL_TARGETS.get(targetIndex);
            float[] s = DANCE_SETTINGS.getOrDefault(id, new float[]{1.0f, 1.0f, 1.5f, 8.0f}).clone();
            s[index] += add;
            DANCE_SETTINGS.put(id, s);
        }

        @Override
        public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            super.render(context, mouseX, mouseY, delta);
            String id = ALL_TARGETS.get(targetIndex);
            float[] s = DANCE_SETTINGS.getOrDefault(id, new float[]{1.0f, 1.0f, 1.5f, 8.0f});
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§dРедактор танцев (timkatop)"), this.width / 2, this.height / 2 - 85, 0xFFFFFF);
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Цель: §e" + id), this.width / 2, this.height / 2 - 65, 0xFFFFFF);
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(
                    String.format("Голова: %.1f | Тело: %.1f | Лапы: %.1f | Круть: %.0f", s[0], s[1], s[2], s[3])
            ), this.width / 2, this.height / 2 + 75, 0xAAAAAA);
        }
    }
}
