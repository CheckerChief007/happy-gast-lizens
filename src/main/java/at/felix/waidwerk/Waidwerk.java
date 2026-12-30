package at.felix.waidwerk;

import net.fabricmc.api.ModInitializer;

public class Waidwerk implements ModInitializer {
    public static final String ID = "waidwerk";

    @Override
    public void onInitialize() {
        Content.register();
        Hunting.register();
    }
}
