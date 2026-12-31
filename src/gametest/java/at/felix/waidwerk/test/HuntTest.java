package at.felix.waidwerk.test;

import at.felix.waidwerk.Content;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.animal.Animal;

/** Spielt die Jagd einmal durch und macht Screenshots. */
public class HuntTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            var server = world.getServer();
            server.runCommand("time set noon");
            server.runCommand("gamemode survival @a");
            server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 18");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:bow");
            server.runCommand("execute at @a run summon minecraft:cow ~ ~ ~5 {NoAI:1b,Rotation:[90f,0f]}");
            context.waitTicks(40);
            context.takeScreenshot("1-normal");

            context.getInput().holdShift();
            context.waitTicks(20);
            context.takeScreenshot("2-fokus");
            context.getInput().releaseShift();

            server.runCommand("item replace entity @a weapon.mainhand with waidwerk:dagger");
            server.runCommand("execute as @a at @s run tp @s ~ ~ ~2.8 0 40");
            context.waitTicks(10);
            server.runOnServer(s -> {
                var player = s.getPlayerList().getPlayers().get(0);
                var level = (net.minecraft.server.level.ServerLevel) player.level();
                for (Animal a : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(10))) {
                    a.setNoAi(false);
                    a.hurtServer(level, level.damageSources().playerAttack(player), 1000);
                }
            });
            context.waitTicks(40);
            server.runCommand("execute as @a at @e[type=minecraft:cow,limit=1] run tp @s ~ ~ ~-2 0 32");
            context.waitTicks(20);
            context.takeScreenshot("3-beute");

            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(60);
            server.runCommand("execute as @a at @s run tp @s ~ ~ ~1.5");
            context.waitTicks(40);
            server.runOnServer(s -> {
                var inventory = s.getPlayerList().getPlayers().get(0).getInventory();
                if (!inventory.contains(st -> st.is(Content.RUGS.get("cow")))
                        || !inventory.contains(st -> st.is(Content.HEADS.get("cow")))) {
                    throw new AssertionError("Haeuten hat kein Fell und keinen Kopf gegeben");
                }
            });

            // Ausstellung: Wand mit Trophaeen, davor Koepfe und Teppiche
            server.runCommand("kill @e[type=!player]");
            server.runCommand("execute as @a at @s run tp @s ~20 ~ ~ 0 22");
            server.runCommand("execute at @a run fill ~-4 ~ ~5 ~4 ~3 ~5 minecraft:spruce_planks");
            String[] species = {"cow", "pig", "sheep", "chicken", "rabbit", "other"};
            for (int i = 0; i < species.length; i++) {
                int x = 3 - i;
                server.runCommand("execute at @a run setblock ~" + x + " ~2 ~4 waidwerk:trophy_" + species[i] + "[wall=true]");
                server.runCommand("execute at @a run setblock ~" + x + " ~ ~3 waidwerk:head_" + species[i]);
                server.runCommand("execute at @a run setblock ~" + x + " ~ ~2 waidwerk:rug_" + species[i]);
            }
            context.waitTicks(40);
            context.takeScreenshot("4-trophaeen");
        }
    }
}
