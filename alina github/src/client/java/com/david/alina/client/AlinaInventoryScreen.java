package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.AlinaNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

public class AlinaInventoryScreen extends Screen {
    private static final int W = 268;
    private static final int H = 150;
    private static final int GOLD = 0xFFE0B64A;

    private AlinaNet.Data data;
    private int ticks;
    private long opened;
    private int hoveredSlot = -1;

    public AlinaInventoryScreen() {
        super(Component.literal("Инвентарь Алины"));
    }

    void update(AlinaNet.Data data) {
        this.data = data;
    }

    @Override
    protected void init() {
        if (opened == 0) {
            opened = System.currentTimeMillis();
            ClientPlayNetworking.send(new AlinaNet.Request());
        }
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(width / 2 - 75, height - 24, 150, 20).build());
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) ClientPlayNetworking.send(new AlinaNet.Request());
    }

    private AlinaEntity find() {
        if (minecraft.level == null) return null;
        for (Entity e : minecraft.level.entitiesForRendering()) {
            if (e instanceof AlinaEntity a) return a;
        }
        return null;
    }

    private static void box(GuiGraphics g, int x, int y, int w, int h, int border, int fill) {
        g.fill(x + 2, y, x + w - 2, y + h, border);
        g.fill(x, y + 2, x + w, y + h - 2, border);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        float t = Math.min(1, (System.currentTimeMillis() - opened) / 250F);
        float ease = 1 - (1 - t) * (1 - t) * (1 - t);
        int x = (width - W) / 2;
        int y = (height - H) / 2 + Math.round((1 - ease) * 30); // выезжает снизу

        g.drawCenteredString(font, "Инвентарь · Алина", width / 2, y - 14, 0xFFFFFFFF);
        box(g, x, y, W, H, GOLD, 0xF02B2723);

        // слева скин и состояние
        box(g, x + 8, y + 8, 78, H - 16, 0xFF5A5148, 0xFF1D1A17);
        AlinaEntity alina = find();
        if (alina != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, x + 10, y + 10, x + 84, y + 106, 40, 0.0625F, mouseX, mouseY, alina);
        } else {
            g.drawCenteredString(font, "далеко", x + 47, y + 52, 0xFF9A9A9A);
        }
        if (data == null) {
            g.drawString(font, "Загрузка...", x + 96, y + 14, 0xFFFFFFFF, false);
            return;
        }
        g.drawCenteredString(font, data.downed() ? "мертва" : "❤ " + data.health() + " / 20", x + 47, y + 111, 0xFFFF6B6B);
        g.drawCenteredString(font, "Голод " + data.food() + " / 20", x + 47, y + 124, 0xFFD9A066);

        g.drawString(font, "Вещи", x + 94, y + 12, GOLD, false);
        g.drawString(font, "Хотбар", x + 94, y + 100, GOLD, false);
        ItemStack hovered = ItemStack.EMPTY;
        hoveredSlot = -1;
        for (int i = 0; i < data.items().size(); i++) {
            int sx = x + 94 + (i % 9) * 18;
            int sy = i < 9 ? y + 112 : y + 24 + (i / 9 - 1) * 18 + 2;
            boolean over = mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
            box(g, sx, sy, 17, 17, over ? GOLD : 0xFF5A5148, over ? 0xFF4A433B : 0xFF1D1A17);
            ItemStack stack = data.items().get(i);
            if (stack.isEmpty()) continue;
            g.renderItem(stack, sx + 1, sy + 1);
            g.renderItemDecorations(font, stack, sx + 1, sy + 1);
            if (over) {
                hovered = stack;
                hoveredSlot = i;
            }
        }
        if (!hovered.isEmpty()) {
            g.drawCenteredString(font, hovered.getHoverName(), x + 94 + 80, y + 80, 0xFFFFFFFF);
            g.drawCenteredString(font, "клик: пусть отдаст", x + 94 + 80, y + 90, 0xFF9A9A9A);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (hoveredSlot >= 0) {
            ClientPlayNetworking.send(new AlinaNet.Drop(hoveredSlot));
            hoveredSlot = -1;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
