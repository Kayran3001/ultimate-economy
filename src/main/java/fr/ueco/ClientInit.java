package fr.ueco;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class ClientInit implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(PricesPayload.TYPE, (payload, context) -> ClientPrices.set(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientPrices.clear());
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> ClientPrices.tooltip(stack, lines));
    }
}
