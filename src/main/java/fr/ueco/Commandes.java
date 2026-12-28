package fr.ueco;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class Commandes {
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(literal("sell").executes(c -> { SellMenu.open(c.getSource().getPlayerOrException()); return 1; }));
        d.register(literal("shop").executes(c -> { ShopMenu.open(c.getSource().getPlayerOrException()); return 1; }));
        for (String n : new String[]{"balance", "bal"}) {
            d.register(literal(n).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                p.sendSystemMessage(Config.msg("balance", "amount", Money.format(Bank.touch(p).money)));
                return 1;
            }));
        }
        d.register(literal("pay").then(player().then(argument("montant", StringArgumentType.word()).executes(Commandes::pay))));
        d.register(literal("baltop").executes(c -> { TopMenu.open(c.getSource().getPlayerOrException(), false); return 1; }));
        d.register(literal("shardtop").executes(c -> { TopMenu.open(c.getSource().getPlayerOrException(), true); return 1; }));
        for (String n : new String[]{"quete", "quetes", "quests"})
            d.register(literal(n).executes(c -> { QuestMenu.open(c.getSource().getPlayerOrException()); return 1; }));
        d.register(literal("ah").executes(c -> { AuctionMenu.open(c.getSource().getPlayerOrException()); return 1; })
                .then(literal("sell").then(argument("prix", StringArgumentType.word()).executes(c -> ahSell(c, -1))
                        .then(argument("quantite", IntegerArgumentType.integer(1))
                                .executes(c -> ahSell(c, IntegerArgumentType.getInteger(c, "quantite")))))));
        for (String n : new String[]{"adminpanel", "ap"})
            d.register(literal(n).executes(c -> { AdminMenu.open(c.getSource().getPlayerOrException()); return 1; }));
        d.register(literal("shardshop").executes(c -> { ShardShopMenu.open(c.getSource().getPlayerOrException()); return 1; }));
        d.register(literal("shards").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            p.sendSystemMessage(Component.literal("§bShards : §f" + Money.compact(Bank.touch(p).shards)));
            return 1;
        }));
        var shardEco = literal("shardeco").requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS));
        for (String op : new String[]{"give", "take", "set"})
            shardEco.then(literal(op).then(player().then(argument("montant", StringArgumentType.word()).executes(c -> adminShards(c, op)))));
        d.register(shardEco);
        d.register(literal("sellall").executes(Commandes::sellAll));
        d.register(literal("worth").executes(c -> { WorthMenu.open(c.getSource().getPlayerOrException()); return 1; }).then(literal("hand").executes(c -> {
            ItemStack s = c.getSource().getPlayerOrException().getMainHandItem();
            long v = Prices.sellValue(s);
            say(c, v <= 0 ? "§cObjet invendable." : "§aUnité : §6" + Money.format(v)
                    + " §a| pile : §6" + Money.format(Money.times(v, s.getCount())));
            return 1;
        })));
        var eco = literal("eco").requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS));
        for (String op : new String[]{"give", "take", "set"}) {
            eco.then(literal(op).then(player().then(argument("montant", StringArgumentType.word()).executes(c -> admin(c, op)))));
        }
        eco.then(literal("reload").executes(c -> {
            try {
                Config.load();
                Quests.load();
                Prices.load(c.getSource().getServer());
                PricesPayload.sendAll(c.getSource().getServer());
                say(c, "§aConfiguration rechargée.");
            } catch (RuntimeException e) {
                EconomyMod.LOG.error("Rechargement impossible", e);
                say(c, "§cConfiguration invalide, voir la console.");
            }
            return 1;
        }));
        d.register(eco);
        d.register(literal("ecoedit").requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS))
                .then(argument("objet", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                        java.util.stream.Stream.concat(java.util.stream.Stream.of("hand"),
                                Prices.items.keySet().stream().map(k -> k.replace("minecraft:", ""))), b))
                        .then(literal("sell").then(argument("montant", StringArgumentType.word()).executes(c -> ecoEdit(c, true))))
                        .then(literal("buy").then(argument("montant", StringArgumentType.word()).executes(c -> ecoEdit(c, false))))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return argument("joueur", StringArgumentType.word()).suggests((c, b) ->
                SharedSuggestionProvider.suggest(Bank.all().stream().map(a -> a.name), b));
    }

    private static void say(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal(text), false);
    }

    private static int fail(CommandContext<CommandSourceStack> c, String key) {
        c.getSource().sendFailure(Config.msg(key));
        return 0;
    }

    private static int pay(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Bank.Account to = Bank.byName(StringArgumentType.getString(c, "joueur"));
        long amount = Money.parse(StringArgumentType.getString(c, "montant"));
        if (to == null || amount <= 0) return fail(c, "invalid");
        if (amount > Config.s.maxTransaction) return fail(c, "limit");
        Bank.Account from = Bank.touch(p);
        if (from.money < amount) return fail(c, "poor");
        if (!Bank.transfer(from, to, amount)) return fail(c, "invalid");
        p.sendSystemMessage(Config.msg("paid", "amount", Money.format(amount), "player", to.name));
        ServerPlayer other = c.getSource().getServer().getPlayerList().getPlayerByName(to.name);
        if (other != null) other.sendSystemMessage(Config.msg("received", "amount", Money.format(amount), "player", from.name));
        return 1;
    }

    private static int admin(CommandContext<CommandSourceStack> c, String op) {
        Bank.Account a = Bank.byName(StringArgumentType.getString(c, "joueur"));
        long amount = Money.parse(StringArgumentType.getString(c, "montant"));
        if (a == null || amount < 0) return fail(c, "invalid");
        boolean ok = switch (op) {
            case "give" -> Bank.add(a, amount);
            case "take" -> Bank.take(a, amount);
            default -> {
                if (amount > Config.s.maxBalance) yield false;
                a.money = amount;
                Bank.save();
                yield true;
            }
        };
        if (!ok) return fail(c, "limit");
        say(c, "§a" + a.name + " : §6" + Money.format(a.money));
        return 1;
    }

    private static int ecoEdit(CommandContext<CommandSourceStack> c, boolean sell) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "objet").toLowerCase();
        String id;
        if (name.equals("hand")) {
            ItemStack held = c.getSource().getPlayerOrException().getMainHandItem();
            if (held.isEmpty()) { c.getSource().sendFailure(Component.literal("§cTenez un objet en main.")); return 0; }
            id = Prices.id(held.getItem());
        } else {
            id = name.contains(":") ? name : "minecraft:" + name;
        }
        String raw = StringArgumentType.getString(c, "montant");
        boolean disable = raw.equals("-1"); // -1 : achat ou vente désactivé
        long amount = disable ? 0 : Money.parse(raw);
        if (amount < 0 || amount > Config.s.maxTransaction) return fail(c, "invalid");
        var server = c.getSource().getServer();
        String err = Prices.edit(server, id, sell, amount);
        if (err != null) { c.getSource().sendFailure(Component.literal(err)); return 0; }
        PricesPayload.sendAll(server);
        if (disable) {
            say(c, "§a" + id + " : §c" + (sell ? "invendable" : "inachetable") + " §adésormais.");
            return 1;
        }
        long eff = Prices.effectiveSell(id);
        say(c, "§a" + id + " : vente §6" + Money.format(eff) + " §a| achat §6" + Money.format(Prices.buyPrice(id)));
        if (sell && eff < amount) say(c, "§eVente plafonnée par la protection anti-abus (recettes, prix d'achat).");
        return 1;
    }

    private static int adminShards(CommandContext<CommandSourceStack> c, String op) {
        Bank.Account a = Bank.byName(StringArgumentType.getString(c, "joueur"));
        long amount = Money.parse(StringArgumentType.getString(c, "montant"));
        if (a == null || amount < 0) return fail(c, "invalid");
        switch (op) {
            case "give" -> a.shards = Money.plus(a.shards, amount);
            case "take" -> { if (a.shards < amount) return fail(c, "invalid"); a.shards -= amount; }
            default -> a.shards = amount;
        }
        Bank.save();
        say(c, "§a" + a.name + " : §b" + Money.compact(a.shards) + " shards");
        return 1;
    }

    /** /ah sell <prix> [quantité] : prix total pour la quantité mise en vente (toute la pile par défaut). */
    private static int ahSell(CommandContext<CommandSourceStack> c, int qty) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) { c.getSource().sendFailure(Component.literal("§cTenez l'objet à vendre dans votre main.")); return 0; }
        long price = Money.parse(StringArgumentType.getString(c, "prix"));
        if (price <= 0) return fail(c, "invalid");
        if (qty > held.getCount()) {
            c.getSource().sendFailure(Component.literal("§cVous n'avez que " + held.getCount() + " objet(s) en main."));
            return 0;
        }
        int amount = qty < 0 ? held.getCount() : qty;
        ItemStack part = held.copy();
        part.setCount(amount);
        String err = Auction.list(p.getUUID(), p.getGameProfile().name(), part, price);
        if (err != null) { c.getSource().sendFailure(Component.literal(err)); return 0; }
        held.shrink(amount); // retiré seulement après l'enregistrement de l'annonce
        say(c, "§a✔ En vente : §f" + amount + "x " + part.getHoverName().getString() + " §apour §6" + Money.format(price));
        long shop = Money.times(Prices.buyPrice(Prices.id(part.getItem())), amount);
        if (shop > 0) say(c, "§7Prix boutique pour cette quantité : §f" + Money.format(shop));
        return 1;
    }

    private static int sellAll(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var inv = p.getInventory().getNonEquipmentItems();
        List<Integer> slots = new ArrayList<>();
        long sum = 0;
        // la barre d'action (0-8) est protégée par défaut
        for (int i = Config.s.sellAllKeepHotbar ? 9 : 0; i < inv.size(); i++) {
            long v = Prices.sellValue(inv.get(i));
            if (v <= 0) continue;
            sum = Money.plus(sum, Money.times(v, inv.get(i).getCount()));
            slots.add(i);
        }
        if (sum <= 0) return fail(c, "nothing");
        if (sum > Config.s.maxTransaction || !Bank.add(Bank.touch(p), sum)) return fail(c, "limit");
        for (int i : slots) inv.set(i, ItemStack.EMPTY);
        Bank.Account me = Bank.touch(p);
        me.sold = Money.plus(me.sold, sum);
        Bank.save();
        p.sendSystemMessage(Config.msg("sold", "amount", Money.format(sum)));
        return 1;
    }
}
