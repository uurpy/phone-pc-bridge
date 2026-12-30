package com.ugur.phonepclauncher;

import java.util.LinkedHashSet;
import java.util.List;

final class ShortcutOrder {
    private ShortcutOrder() {}

    static LinkedHashSet<String> restore(String saved) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String item : saved.split(",")) {
            if (!item.trim().isEmpty()) unique.add(item.trim());
        }
        return unique;
    }

    static boolean move(List<String> actions, String action, int destination) {
        int source = actions.indexOf(action);
        if (source < 0 || destination < 0 || destination >= actions.size() || source == destination) {
            return false;
        }
        actions.add(destination, actions.remove(source));
        return true;
    }
}
