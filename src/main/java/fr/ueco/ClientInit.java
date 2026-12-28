package fr.ueco;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class ClientInit implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(PricesPayload.TYPE, (payload, context) -> ClientPrices.set(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientPrices.clear());
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("ultimate_economy", "main"));
        KeyMapping panel = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.ultimate_economy.admin_panel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F4, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            while (panel.consumeClick()) client.player.connection.sendCommand("adminpanel");
        });
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> ClientPrices.tooltip(stack, lines));
    }
}
