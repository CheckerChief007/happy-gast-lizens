package at.felix.waidwerk.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import at.felix.waidwerk.Content;

public class WaidwerkClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(Focus::tick);
        HudElementRegistry.addFirst(Content.id("focus"), Hud::focus);
        HudElementRegistry.addLast(Content.id("stamina"), Hud::stamina);
    }
}
