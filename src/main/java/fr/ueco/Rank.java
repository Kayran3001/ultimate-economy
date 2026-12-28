package fr.ueco;

/** Grades cosmétiques : couleur et nom affichés dans le chat, la liste des joueurs et au-dessus de la tête. */
public enum Rank {
    OWNER("OWNER", "§4"),
    CO_OWNER("CO OWNER", "§c"),
    MEDIA("MEDIA", "§d"),
    MODO("MODO", "§9"),
    SR_MODO("SR MODO", "§5"),
    ADMIN("ADMIN", "§6"),
    SANTA("SANTA", "§e"),
    GRINCH("GRINCH", "§2"),
    HOLLY("HOLLY", "§a"),
    ELF("ELF", "§3"),
    AURORA("AURORA", "§b");

    public final String label, color;

    Rank(String label, String color) { this.label = label; this.color = color; }

    public String tag() { return color + "[" + label + "]"; }

    public static Rank of(Bank.Account a) {
        if (a == null || a.rank == null) return null;
        try { return valueOf(a.rank); } catch (IllegalArgumentException e) { return null; }
    }

    /** Joueur sans grade : MEMBRE, en gris. */
    public static String tag(Bank.Account a) {
        Rank r = of(a);
        return r == null ? "§7[MEMBRE]" : r.tag();
    }
}
