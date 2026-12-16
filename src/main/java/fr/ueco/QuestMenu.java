package fr.ueco;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import java.util.*;

public class QuestMenu extends Menu {
    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private int page;

    private QuestMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        Quests.ensure(p);
        Menu.openTitled(p, "§5Quêtes §8| §b" + Money.compact(Bank.touch(p).shards) + " shards",
                () -> (id, inv) -> new QuestMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private void draw() {
        buttons.clear();
        box.clearContent();
        // terminées à la fin, puis de la plus facile à la plus difficile
        List<Quests.Quest> sorted = new ArrayList<>(Quests.list);
        sorted.sort(Comparator.comparing((Quests.Quest q) -> Quests.done(q, player))
                .thenComparingLong(q -> q.reward));
        int pages = Math.max(1, (sorted.size() + 44) / 45);
        for (int i = 0; i < 45 && page * 45 + i < sorted.size(); i++) {
            Quests.Quest q = sorted.get(page * 45 + i);
            long prog = Math.min(q.amount, Quests.progress(q, player));
            long min = Math.min(q.minMinutes, Quests.minutes(q, player));
            String color = Quests.color(q.difficulty);
            if (Quests.done(q, player)) {
                box.setItem(i, icon(Items.LIME_STAINED_GLASS_PANE, "§a✔ " + q.name, "§7Terminée", "§7Récompense reçue : §b" + q.reward + " shards",
                        "§7Retour dans §f" + time(Quests.remaining(q, player))));
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(q.icon)).orElse(Items.PAPER);
            int filled = (int) (10 * prog / Math.max(1, q.amount));
            boolean ready = Quests.ready(q, player);
            boolean enough = prog >= q.amount;
            String status = ready ? "§e§lCliquer pour réclamer"
                    : enough ? "§7Encore " + (q.minMinutes - min) + " min de jeu" : "§8En cours";
            String progress = q.type.equals("SELL") ? Money.compact(prog) + " / " + Money.compact(q.amount) : prog + " / " + q.amount;
            button(i, label(new ItemStack(item), color + "§l" + q.name,
                    "§7Difficulté : " + color + q.difficulty,
                    "§7Objectif : §f" + Quests.objective(q),
                    "§7Progression : §a" + "■".repeat(filled) + "§8" + "■".repeat(10 - filled) + " §f" + progress,
                    "§7Temps de jeu : §f" + min + " / " + q.minMinutes + " min",
                    "§7Récompense : §b" + q.reward + " shards", status), () -> claim(q));
        }
        for (int i = 45; i < 54; i++) box.setItem(i, icon(Items.GRAY_STAINED_GLASS_PANE, " "));
        if (page > 0) button(45, icon(Items.ARROW, "§fPage précédente"), () -> { page--; draw(); });
        box.setItem(47, icon(Items.PAPER, "§fPage " + (page + 1) + " / " + pages));
        box.setItem(49, shardIcon(player));
        if (page + 1 < pages) button(51, icon(Items.ARROW, "§fPage suivante"), () -> { page++; draw(); });
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
    }

    private static String time(long ms) {
        long min = (ms + 59_999) / 60_000;
        return min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min";
    }

    private void claim(Quests.Quest q) {
        String err = Quests.claim(q, player);
        if (err != null) { player.sendSystemMessage(net.minecraft.network.chat.Component.literal(err)); return; }
        player.level().playSound((Player) null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
        draw();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP && buttons.containsKey(slot) && !cooldown()) buttons.get(slot).run();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
