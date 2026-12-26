package fr.ueco;

import com.google.gson.JsonElement;
import com.google.gson.reflect.TypeToken;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Hôtel des ventes : annonces de joueurs (ou de bots, via list()), sauvegardées dans le monde. */
public class Auction {
    public static class Listing {
        public String id, seller, sellerName;
        public long price, listedAt, expiresAt;
        public JsonElement item;            // objet complet (composants compris), conservé tel quel
        public transient ItemStack stack = ItemStack.EMPTY;
    }

    private static List<Listing> listings = new ArrayList<>();
    private static Path file;
    private static MinecraftServer server;

    public static void load(MinecraftServer s) {
        server = s;
        file = s.getWorldPath(LevelResource.ROOT).resolve("ultimate_economy_ah.json");
        listings = new ArrayList<>();
        if (!Files.exists(file)) return;
        try {
            List<Listing> l = Config.GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Listing>>() {}.getType());
            if (l != null) listings = l;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Hôtel des ventes illisible, fichier conservé : " + file, e);
        }
        for (Listing l : listings) {
            l.stack = ItemStack.CODEC.parse(ops(), l.item)
                    .resultOrPartial(err -> EconomyMod.LOG.error("Annonce illisible {} : {}", l.id, err))
                    .orElse(ItemStack.EMPTY);
        }
    }

    public static void save() {
        if (file != null) Config.writeAtomic(file, Config.GSON.toJson(listings));
    }

    private static RegistryOps<JsonElement> ops() { return RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()); }

    public static boolean expired(Listing l) { return l.expiresAt < System.currentTimeMillis(); }

    public static Listing find(String id) {
        for (Listing l : listings) if (l.id.equals(id)) return l;
        return null;
    }

    /** Annonces en cours, les plus récentes d'abord. */
    public static List<Listing> active() {
        List<Listing> out = new ArrayList<>();
        for (Listing l : listings) if (!expired(l) && !l.stack.isEmpty()) out.add(l);
        out.sort(Comparator.comparingLong((Listing l) -> l.listedAt).reversed());
        return out;
    }

    /** Toutes les annonces d'un vendeur, en cours ou expirées. */
    public static List<Listing> mine(UUID seller) {
        List<Listing> out = new ArrayList<>();
        for (Listing l : listings) if (l.seller.equals(seller.toString()) && !l.stack.isEmpty()) out.add(l);
        out.sort(Comparator.comparingLong((Listing l) -> l.listedAt).reversed());
        return out;
    }

    /** Ouvert aux autres mods (bots) : met un objet en vente. null si réussi, sinon le message d'erreur. */
    public static String list(UUID seller, String sellerName, ItemStack stack, long price) {
        if (stack.isEmpty()) return "§cAucun objet à vendre.";
        if (SpecialTools.isSpecial(stack)) return "§cCet objet ne peut pas être vendu à l'hôtel des ventes.";
        if (price < 1 || price > Config.s.maxTransaction)
            return "§cPrix invalide (de 1 à " + Money.format(Config.s.maxTransaction) + ").";
        long count = listings.stream().filter(l -> l.seller.equals(seller.toString())).count();
        if (count >= Config.s.ahMaxListings) return "§cLimite de " + Config.s.ahMaxListings + " annonces atteinte.";
        long shop = Money.times(Prices.buyPrice(Prices.id(stack.getItem())), stack.getCount());
        if (Config.s.ahMinPercentOfShopBuy > 0 && shop > 0 && price < shop * Config.s.ahMinPercentOfShopBuy / 100)
            return "§cPrix minimum pour cet objet : " + Money.format(shop * Config.s.ahMinPercentOfShopBuy / 100) + ".";
        Listing l = new Listing();
        l.id = UUID.randomUUID().toString().substring(0, 8);
        l.seller = seller.toString();
        l.sellerName = sellerName;
        l.price = price;
        l.listedAt = System.currentTimeMillis();
        l.expiresAt = l.listedAt + Config.s.ahDurationHours * 3_600_000L;
        l.stack = stack.copy();
        l.item = ItemStack.CODEC.encodeStart(ops(), l.stack).result().orElseThrow();
        listings.add(l);
        save();
        return null;
    }

    private static Bank.Account account(UUID id, String name) {
        Bank.Account a = Bank.entries().get(id.toString());
        if (a == null) {
            a = new Bank.Account();
            a.name = name;
            Bank.entries().put(id.toString(), a);
        }
        return a;
    }

    public static String buy(ServerPlayer buyer, String id) {
        Listing l = find(id);
        if (l == null || l.stack.isEmpty() || expired(l)) return "§cAnnonce indisponible.";
        if (l.seller.equals(buyer.getUUID().toString())) return "§cC'est votre propre annonce.";
        Bank.Account from = Bank.touch(buyer);
        if (from.money < l.price) return "§cVous n'avez pas assez d'argent.";
        Bank.Account to = account(UUID.fromString(l.seller), l.sellerName);
        if (!Bank.transfer(from, to, l.price)) return "§cTransaction impossible.";
        listings.remove(l); // même tick que le paiement : pas de double achat
        save();
        buyer.getInventory().placeItemBackInInventory(l.stack.copy());
        ServerPlayer seller = server.getPlayerList().getPlayer(UUID.fromString(l.seller));
        if (seller != null)
            seller.sendSystemMessage(Component.literal("§a✔ " + buyer.getGameProfile().name() + " a acheté §f"
                    + l.stack.getCount() + "x " + l.stack.getHoverName().getString() + " §apour §6" + Money.format(l.price)));
        return null;
    }

    /** Achat par un bot : retourne l'annonce achetée (à donner au bot) ou null. */
    public static Listing buyAs(UUID buyer, String buyerName, String id) {
        Listing l = find(id);
        if (l == null || l.stack.isEmpty() || expired(l) || l.seller.equals(buyer.toString())) return null;
        Bank.Account from = account(buyer, buyerName);
        Bank.Account to = account(UUID.fromString(l.seller), l.sellerName);
        if (!Bank.transfer(from, to, l.price)) return null;
        listings.remove(l);
        save();
        ServerPlayer seller = server.getPlayerList().getPlayer(UUID.fromString(l.seller));
        if (seller != null)
            seller.sendSystemMessage(Component.literal("§a✔ " + buyerName + " a acheté §f" + l.stack.getCount() + "x "
                    + l.stack.getHoverName().getString() + " §apour §6" + Money.format(l.price)));
        return l;
    }

    /** Retire une annonce (en cours ou expirée) et rend l'objet à son vendeur. */
    public static String cancel(ServerPlayer p, String id) {
        Listing l = find(id);
        if (l == null) return "§cAnnonce introuvable.";
        if (!l.seller.equals(p.getUUID().toString())) return "§cCe n'est pas votre annonce.";
        if (l.stack.isEmpty()) return "§cObjet illisible, contactez un administrateur.";
        listings.remove(l);
        save();
        p.getInventory().placeItemBackInInventory(l.stack.copy());
        return null;
    }
}
