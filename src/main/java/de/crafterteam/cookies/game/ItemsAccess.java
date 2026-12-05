package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;

/** Initialisiert paketinterne Helfer beim Start. */
public final class ItemsAccess {
    private ItemsAccess() {
    }

    public static void init(CookiesPlugin plugin) {
        Items.init(plugin);
    }
}
