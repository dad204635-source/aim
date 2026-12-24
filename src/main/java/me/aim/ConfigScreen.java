package me.aim;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

public class ConfigScreen extends Screen {
    private final Screen parent;
    private int y;

    public ConfigScreen(Screen parent) {
        super(Component.literal("Настройки Aim Trajectory"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Config c = Config.INSTANCE;
        y = 35;
        toggle("Мод", () -> c.enabled, () -> c.enabled = !c.enabled);
        toggle("Лук", () -> c.bow, () -> c.bow = !c.bow);
        toggle("Эндер-жемчуг", () -> c.pearl, () -> c.pearl = !c.pearl);
        toggle("Яйца", () -> c.egg, () -> c.egg = !c.egg);
        toggle("Снежки", () -> c.snowball, () -> c.snowball = !c.snowball);
        toggle("Подсветка цели", () -> c.glow, () -> c.glow = !c.glow);
        toggle("Надпись о попадании", () -> c.message, () -> c.message = !c.message);
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(width / 2 - 100, y + 6, 200, 20).build());
    }

    private void toggle(String name, BooleanSupplier value, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, value.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, value.getAsBoolean()));
        }).bounds(width / 2 - 100, y, 200, 20).build());
        y += 22;
    }

    private static Component label(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aВКЛ" : "§cВЫКЛ"));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        Config.INSTANCE.save();
        minecraft.setScreen(parent);
    }
}
