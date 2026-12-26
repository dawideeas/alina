package com.david.alina.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/** Поиск предмета по названию с учётом окончаний: "палку" найдёт "Палка". */
final class ItemSearch {
    static int find(String query, List<ItemStack> items) {
        int best = -1;
        int bestLength = Integer.MAX_VALUE;
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack.isEmpty()) continue;
            String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT).replace('ё', 'е');
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().replace('_', ' ');
            if ((matches(query, name) || matches(query, id)) && name.length() < bestLength) {
                best = i;
                bestLength = name.length();
            }
        }
        return best;
    }

    private static boolean matches(String query, String name) {
        String[] words = name.split("[^\\p{L}\\p{Nd}]+");
        for (String q : query.trim().split(" ")) {
            if (q.equals("пожалуйста") || q.equals("плиз")) continue;
            String stem = q.substring(0, Math.min(q.length(), Math.max(3, q.length() - 2)));
            boolean found = false;
            for (String word : words) {
                if (word.startsWith(stem)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }
}
