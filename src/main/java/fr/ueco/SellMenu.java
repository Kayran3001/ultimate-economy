package fr.ueco;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.*;

public class SellMenu extends Menu {
    private static final int ZONE = 45, SELL = 45, TOTAL = 47, BALANCE = 49, TAKE = 51, CANCEL = 53;
    private final ServerPlayer player;
    private long shown = -1;

    private SellMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        for (int i = ZONE; i < 54; i++) box.setItem(i, icon(Items.GRAY_STAINED_GLASS_PANE, " "));
        box.setItem(SELL, icon(Items.LIME_STAINED_GLASS_PANE, "§a§lVENDRE"));
        box.setItem(TAKE, icon(Items.YELLOW_STAINED_GLASS_PANE, "§e§lRécupérer les objets"));
        box.setItem(CANCEL, icon(Items.RED_STAINED_GLASS_PANE, "§c§lAnnuler"));
        box.setItem(BALANCE, balanceIcon(player));
    }

    public static void open(ServerPlayer p) {
        Menu.open(p, "§2Vente", () -> (id, inv) -> new SellMenu(id, inv, p));
    }

    private long total() {
        long t = 0;
        for (int i = 0; i < ZONE; i++) {
            ItemStack s = box.getItem(i);
            t = Money.plus(t, Money.times(Prices.sellValue(s), s.getCount()));
        }
        return t;
    }

    @Override
    public void broadcastChanges() {
        if (box != null && player != null) {
            long t = total();
            if (t != shown) {
                shown = t;
                box.setItem(TOTAL, icon(Items.PAPER, "§fTotal : §6" + Money.format(t)));
            }
        }
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP_ALL) { sendAllDataToRemote(); return; }
        if (slot >= ZONE && slot < 54) {
            if (type == ClickType.PICKUP && !cooldown()) {
                if (slot == SELL) sell();
                if (slot == TAKE) giveBack();
                if (slot == CANCEL) player.closeContainer();
            }
            sendAllDataToRemote();
            return;
        }
        super.clicked(slot, button, type, who);
    }

    private void sell() {
        long sum = total();
        if (sum <= 0) { player.sendSystemMessage(Config.msg("nothing")); return; }
        if (sum > Config.s.maxTransaction || !Bank.add(Bank.touch(player), sum)) {
            player.sendSystemMessage(Config.msg("limit"));
            return;
        }
        // Même tick que le crédit : impossible de vendre deux fois. Les invendables restent.
        for (int i = 0; i < ZONE; i++)
            if (Prices.sellValue(box.getItem(i)) > 0) box.setItem(i, ItemStack.EMPTY);
        Bank.Account me = Bank.touch(player);
        me.sold = Money.plus(me.sold, sum);
        Bank.save();
        player.sendSystemMessage(Config.msg("sold", "amount", Money.format(sum)));
        box.setItem(BALANCE, balanceIcon(player));
    }

    private void giveBack() {
        for (int i = 0; i < ZONE; i++) {
            ItemStack s = box.removeItemNoUpdate(i);
            if (!s.isEmpty()) player.getInventory().placeItemBackInInventory(s);
        }
        box.setChanged();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || index >= ZONE && index < 54) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved = index < ZONE ? moveItemStackTo(stack, 54, slots.size(), true)
                                     : moveItemStackTo(stack, 0, ZONE, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    @Override
    public boolean canDragTo(Slot slot) { return slot.index < ZONE || slot.index >= 54; }

    @Override
    public void removed(Player who) {
        super.removed(who);
        giveBack();
    }
}
