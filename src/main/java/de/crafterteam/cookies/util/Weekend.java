package de.crafterteam.cookies.util;

import org.bukkit.configuration.file.FileConfiguration;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/** Wochenend-Modus: an den eingestellten Tagen mehr Coins & XP und öfter Rush-Maps. */
public final class Weekend {

    private Weekend() {
    }

    public static boolean active(FileConfiguration c) {
        if (!c.getBoolean("weekend.enabled", true)) return false;
        ZoneId zone;
        try {
            zone = ZoneId.of(c.getString("weekend.timezone", "Europe/Berlin"));
        } catch (RuntimeException e) {
            zone = ZoneId.of("Europe/Berlin");
        }
        DayOfWeek today = ZonedDateTime.now(zone).getDayOfWeek();
        List<String> days = c.getStringList("weekend.days");
        if (days.isEmpty()) days = List.of("SATURDAY", "SUNDAY");
        for (String d : days) if (d.toUpperCase(Locale.ROOT).trim().equals(today.name())) return true;
        return false;
    }

    public static double coins(FileConfiguration c) {
        return active(c) ? Math.max(1, c.getDouble("weekend.coins-multiplier", 2)) : 1;
    }

    public static double xp(FileConfiguration c) {
        return active(c) ? Math.max(1, c.getDouble("weekend.xp-multiplier", 1.5)) : 1;
    }
}
