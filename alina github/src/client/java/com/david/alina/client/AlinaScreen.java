package com.david.alina.client;

import com.david.alina.AlinaEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

public class AlinaScreen extends Screen {
    private static final int W = 280;
    private static final int H = 176;
    private static final int ACCENT = 0xFFF29BB8;

    private final AlinaEntity alina;

    public AlinaScreen(AlinaEntity alina) {
        super(Component.literal("Алина"));
        this.alina = alina;
    }

    /** Прямоугольник со скруглёнными углами. */
    private static void rounded(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 3, y, x + w - 3, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 3, color);
        g.fill(x, y + 3, x + w, y + h - 3, color);
        g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, color);
        g.fill(x + 3, y + h - 1, x + w - 3, y + h, color);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = (width - W) / 2;
        int y = (height - H) / 2;

        rounded(g, x + 4, y + 5, W, H, 0x66000000);      // тень
        rounded(g, x - 1, y - 1, W + 2, H + 2, ACCENT);  // рамка
        rounded(g, x, y, W, H, 0xFF1C1722);              // фон

        // левая часть: сама Алина, следит за мышкой
        rounded(g, x + 10, y + 10, 92, H - 20, 0xFF2A2233);
        g.fillGradient(x + 13, y + 60, x + 99, y + H - 13, 0x00F29BB8, 0x55F29BB8);
        InventoryScreen.renderEntityInInventoryFollowsMouse(
                g, x + 10, y + 10, x + 102, y + H - 10, 60, 0.0625F, mouseX, mouseY, alina);

        // правая часть: имя и кнопки
        int left = x + 114;
        g.drawString(font, "Алина", left, y + 14, ACCENT, true);
        g.drawString(font, "❤ " + (int) alina.getHealth() + " / " + (int) alina.getMaxHealth(),
                left, y + 28, 0xFFB9AEC6, false);
        g.fill(left, y + 42, x + W - 12, y + 43, 0x55F29BB8);

        for (int i = 0; i < 4; i++) {
            int by = y + 50 + i * 29;
            int bw = W - 126;
            boolean hover = mouseX >= left && mouseX < left + bw && mouseY >= by && mouseY < by + 24;
            rounded(g, left, by, bw, 24, hover ? 0xFF4A3A57 : 0xFF2F2739);
            g.fill(left + 4, by + 6, left + 6, by + 18, hover ? ACCENT : 0xFF6B5A78);
            g.drawCenteredString(font, "✦", left + bw / 2, by + 8, hover ? ACCENT : 0xFF6B5A78);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
