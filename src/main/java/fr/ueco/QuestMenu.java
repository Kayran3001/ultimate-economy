package fr.ueco;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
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

/** Les 5 quêtes du cycle : tirées au hasard, renouvelées toutes les 10 h. */
public class QuestMenu extends Menu {
    private static final int[] SLOTS = {19, 20, 22, 24, 25};
    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();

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

    private static String time(long ms) {
        long min = (ms + 59_999) / 60_000;
        return min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min";
    }

    private void draw() {
        buttons.clear();
        for (int i = 0; i < 54; i++) box.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, " "));
        List<Quests.Quest> quests = new ArrayList<>(Quests.active(player));
        quests.sort(Comparator.comparingLong(Quests::reward));
        for (int i = 0; i < quests.size() && i < SLOTS.length; i++) {
            Quests.Quest q = quests.get(i);
            long reward = Quests.reward(q);
            if (Quests.done(q, player)) {
                box.setItem(SLOTS[i], icon(Items.LIME_STAINED_GLASS_PANE, "§a✔ " + q.name, "§7Terminée", "§7Récompense reçue : §b" + reward + " shards"));
                continue;
            }
            long prog = Math.min(q.amount, Quests.progress(q, player));
            long min = Math.min(q.minMinutes, Quests.minutes(q, player));
            String color = Quests.color(q.difficulty);
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(q.icon)).orElse(Items.PAPER);
            int filled = (int) (10 * prog / Math.max(1, q.amount));
            boolean ready = Quests.ready(q, player);
            String status = ready ? "§e§lCliquer pour réclamer"
                    : prog >= q.amount ? "§7Encore " + (q.minMinutes - min) + " min de jeu" : "§8En cours";
            String progress = q.type.equals("SELL") ? Money.compact(prog) + " / " + Money.compact(q.amount) : prog + " / " + q.amount;
            button(SLOTS[i], label(new ItemStack(item), color + "§l" + q.name,
                    "§7Difficulté : " + color + q.difficulty,
                    "§7Objectif : §f" + Quests.objective(q),
                    "§7Progression : §a" + "■".repeat(filled) + "§8" + "■".repeat(10 - filled) + " §f" + progress,
                    "§7Temps de jeu : §f" + min + " / " + q.minMinutes + " min",
                    "§7Récompense : §b" + reward + " shards", status), () -> claim(q));
        }
        box.setItem(40, icon(Items.CLOCK, "§eNouvelles quêtes dans §f" + time(Quests.nextRollMs(player)),
                "§7Les quêtes non terminées sont remplacées."));
        box.setItem(49, shardIcon(player));
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private void claim(Quests.Quest q) {
        String err = Quests.claim(q, player);
        if (err != null) { player.sendSystemMessage(Component.literal(err)); return; }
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
