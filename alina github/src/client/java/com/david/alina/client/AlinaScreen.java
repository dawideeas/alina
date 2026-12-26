package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.Lines;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class AlinaScreen extends Screen {
    private static final String VERSION = "1.3.0";
    private static final int R = 16; // радиус кружка

    /** x и y в долях от радиуса меню. */
    private record Node(String name, ItemStack icon, float x, float y, int color) {
    }

    private final AlinaEntity alina;
    private final Node[] nodes = {
            new Node("Алина", new ItemStack(Items.NAME_TAG), 0.0F, -1.0F, 0xFFE0B64A),
            new Node("Шахтёрство", new ItemStack(Items.IRON_PICKAXE), -1.0F, -0.45F, 0xFF3F8F9E),
            new Node("Животноводство", new ItemStack(Items.WHEAT), 1.0F, -0.45F, 0xFFB7A23C),
            new Node("Садоводство", new ItemStack(Items.OAK_SAPLING), -1.0F, 0.4F, 0xFF4E8F46),
            new Node("Бой", new ItemStack(Items.IRON_SWORD), 1.0F, 0.4F, 0xFF9C4545),
            new Node("Дружба", new ItemStack(Items.POPPY), 0.0F, 0.7F, 0xFFD45C7A)};
    private final float[] hover = new float[6];
    private long opened;
    private long lastFrame;

    public AlinaScreen(AlinaEntity alina) {
        super(Component.literal("Алина"));
        this.alina = alina;
    }

    @Override
    protected void init() {
        if (opened == 0) opened = System.currentTimeMillis();
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(width / 2 - 75, height - 24, 150, 20).build());
    }

    /** Пиксельный круг, как раз в стиле майна. */
    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.sqrt(r * r - dy * dy + r * 0.8F);
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    /** Плавное появление с лёгким перелётом. */
    private static float pop(float t) {
        t = Math.max(0, Math.min(1, t)) - 1;
        return 1 + t * t * (2.7F * t + 1.7F);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        long now = System.currentTimeMillis();
        float age = (now - opened) / 1000F;
        float step = lastFrame == 0 ? 0 : Math.min(1, (now - lastFrame) / 80F);
        lastFrame = now;

        int cx = width / 2;
        int cy = height / 2;
        int rx = Math.min(130, width / 2 - 50);
        int ry = Math.max(60, Math.min(100, height / 2 - 40));

        g.drawCenteredString(font, "Навыки · Алина", cx, 6, 0xFFFFFFFF);
        g.drawString(font, "v" + VERSION, 4, height - 12, 0x80FFFFFF, false);

        // Алина в центре, следит за мышкой
        int top = cy - ry + 28;
        int bottom = cy + (int) (ry * 0.7F) - R - 2;
        int size = (int) (Math.max(16, (bottom - top) / 2.1F) * pop(age / 0.45F));
        if (size > 0) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, cx - 50, top, cx + 50, bottom, size, 0.0625F, mouseX, mouseY, alina);
        }

        String hint = null;
        for (int i = 0; i < nodes.length; i++) {
            Node node = nodes[i];
            float t = pop((age - i * 0.06F) / 0.4F); // вылетают по очереди
            if (t <= 0.01F) continue;
            int x = cx + Math.round(node.x * rx * t);
            int y = cy + Math.round(node.y * ry * t + (float) Math.sin(age * 2 + i * 1.3F) * 2);
            boolean over = (mouseX - x) * (mouseX - x) + (mouseY - y) * (mouseY - y) <= R * R;
            hover[i] += ((over ? 1 : 0) - hover[i]) * step;

            boolean header = i == 0;
            boolean friendship = i == nodes.length - 1;

            g.pose().pushMatrix();
            g.pose().translate((float) x, (float) y);
            float scale = 1 + hover[i] * 0.2F;
            g.pose().scale(scale, scale);
            if (over) disc(g, 0, 0, R + 3, 0x55FFFFFF);
            disc(g, 0, 1, R + 1, 0x80000000);
            disc(g, 0, 0, R, node.color);
            disc(g, 0, 0, R - 3, 0xFF2B2723);
            g.renderItem(node.icon, -8, -8);
            g.pose().popMatrix();

            // значок уровня: живые данные пока есть только у дружбы
            String badge = friendship ? String.valueOf(alina.getTrust()) : header ? "" : "—";
            if (!badge.isEmpty()) {
                int w = font.width(badge) + 5;
                g.fill(x + 6, y + 6, x + 6 + w, y + 17, 0xFF111111);
                g.drawString(font, badge, x + 9, y + 8, friendship ? 0xFF7CFC6A : 0xFF9A9A9A, false);
            }
            g.drawCenteredString(font, node.name, x, y + R + 4, over ? 0xFFFFE48A : 0xFFFFFFFF);

            if (over) {
                if (friendship) {
                    String[] stages = {"стесняется", "привыкла", "своя в доску"};
                    hint = "Отношения: " + stages[Lines.stage(alina.getTrust())];
                } else if (header) {
                    hint = "Здоровье: " + (int) alina.getHealth() + " / " + (int) alina.getMaxHealth();
                } else {
                    hint = "Пока не открыто";
                }
            }
        }

        if (hint != null) {
            int w = font.width(hint) + 10;
            g.fill(mouseX - w / 2, mouseY - 20, mouseX + w / 2, mouseY - 6, 0xF0100A16);
            g.drawCenteredString(font, hint, mouseX, mouseY - 17, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
