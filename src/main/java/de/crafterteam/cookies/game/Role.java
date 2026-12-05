package de.crafterteam.cookies.game;

import org.bukkit.entity.Villager;

/** NPCs in jeder Basis. */
public enum Role {
    HAENDLER("Händler", "<acc>Waffen, Blöcke & Maschinen", Villager.Profession.TOOLSMITH),
    HEXE("Hexe", "<info>Team-Upgrades", Villager.Profession.CLERIC),
    BANKIER("Bankier", "<ok>Team-Konto – sicher vor Gegnern", Villager.Profession.LIBRARIAN),
    BAECKER("Meister Bäcker", "<pri>Kekse abgeben → Cube füllen", Villager.Profession.BUTCHER);

    private final String displayName;
    private final String subtitle;
    private final Villager.Profession profession;

    Role(String displayName, String subtitle, Villager.Profession profession) {
        this.displayName = displayName;
        this.subtitle = subtitle;
        this.profession = profession;
    }

    public String displayName() { return displayName; }
    public String subtitle() { return subtitle; }
    public Villager.Profession profession() { return profession; }
}
