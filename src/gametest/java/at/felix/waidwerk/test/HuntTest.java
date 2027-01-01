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

            // Echter Bogenschuss auf den roten Herzpunkt
            server.runCommand("give @a minecraft:arrow 4");
            server.runOnServer(s -> {
                var player = s.getPlayerList().getPlayers().get(0);
                var level = (net.minecraft.server.level.ServerLevel) player.level();
                var cow = level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(10)).get(0);
                var heart = at.felix.waidwerk.Zones.red(cow, cow.position(), cow.yBodyRot).get(1);
                var d = heart.add(0, 0.05, 0).subtract(player.getEyePosition());
                double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
                double pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), String.format(java.util.Locale.ROOT,
                        "execute as @a at @s run tp @s ~ ~ ~ %.3f %.3f", yaw, pitch));
            });
            context.waitTicks(10);
            context.getInput().holdMouse(1);
            context.waitTicks(25);
            context.getInput().releaseMouse(1);
            context.waitTicks(60);
            server.runOnServer(s -> {
                var player = s.getPlayerList().getPlayers().get(0);
                var level = (net.minecraft.server.level.ServerLevel) player.level();
                var cows = level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(10));
                if (cows.isEmpty() || !cows.get(0).hasAttached(Content.CORPSE)) {
                    throw new AssertionError("Herzschuss hat das Tier nicht erlegt: "
                            + (cows.isEmpty() ? "Tier weg" : "Leben " + cows.get(0).getHealth()));
                }
            });
            // Aufnehmen, an die Kette haengen
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
            server.runCommand("execute as @a at @e[type=minecraft:cow,limit=1] run tp @s ~ ~ ~-2 0 32");
            context.waitTicks(20);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(20);
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().get(0);
                if (!p.getMainHandItem().is(Content.CARCASS)) throw new AssertionError("Beute nicht aufgenommen: " + p.getMainHandItem());
            });
            server.runCommand("execute at @a run setblock ~ ~3 ~3 minecraft:iron_chain");
            server.runCommand("execute at @a run setblock ~ ~4 ~3 minecraft:spruce_fence");
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().get(0);
                aim(s, p, net.minecraft.world.phys.Vec3.atCenterOf(p.blockPosition().offset(0, 3, 3)));
            });
            context.waitTicks(10);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(30);
            server.runCommand("item replace entity @a weapon.mainhand with waidwerk:dagger");
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().get(0);
                var cows = p.level().getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(8));
                if (cows.isEmpty() || !cows.get(0).hasAttached(Content.HUNG)) throw new AssertionError("Beute haengt nicht: " + cows);
                aim(s, p, cows.get(0).position().add(0, 0.8, 0));
            });
            context.waitTicks(20);
            context.takeScreenshot("3-haengt");
            server.runCommand("execute as @a at @s run tp @s ~3 ~ ~3 90 -8");
            context.waitTicks(20);
            context.takeScreenshot("3b-haengt-seite");
            server.runCommand("execute as @a at @s run tp @s ~-3 ~ ~-3");
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().get(0);
                aim(s, p, p.level().getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(8)).get(0).position().add(0, 0.8, 0));
            });
            context.waitTicks(20);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(60);
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().get(0);
                var inventory = p.getInventory();
                if (!inventory.contains(st -> st.is(Content.RUGS.get("cow")))
                        || !inventory.contains(st -> st.is(Content.HEADS.get("cow")))) {
                    throw new AssertionError("Haeuten hat kein Fell und keinen Kopf gegeben");
                }
                for (String name : new String[] {"heartshot", "hanging", "butcher"}) {
                    var holder = s.getAdvancements().get(Content.id(name));
                    if (holder == null || !p.getAdvancements().getOrStartProgress(holder).isDone()) {
                        throw new AssertionError("Advancement fehlt: " + name);
                    }
                }
            });

            // Ausstellung: Medaillen an der Wand, Koepfe und grosse Felle davor
            server.runCommand("kill @e[type=!player]");
            server.runCommand("item replace entity @a weapon.mainhand with waidwerk:dagger");
            server.runCommand("gamerule show_advancement_messages false");
            server.runCommand("execute as @a at @s run tp @s ~30 ~ ~ 0 14");
            server.runCommand("execute at @a run fill ~-6 ~ ~6 ~6 ~3 ~6 minecraft:spruce_planks");
            String[] species = {"cow", "pig", "sheep", "chicken", "rabbit", "other"};
            for (int i = 0; i < species.length; i++) {
                int x = 5 - i * 2;
                server.runCommand("execute at @a run setblock ~" + x + " ~2 ~5 waidwerk:trophy_" + species[i] + "[wall=true]");
                server.runCommand("execute at @a run setblock ~" + x + " ~ ~5 waidwerk:head_" + species[i]);
                server.runCommand("execute at @a run setblock ~" + x + " ~ ~3 waidwerk:rug_" + species[i]);
            }
            context.waitTicks(100);
            context.takeScreenshot("4-trophaeen");
            server.runCommand("execute as @a at @s run tp @s ~2 ~2 ~1 20 40");
            context.waitTicks(40);
            context.takeScreenshot("5-felle");
        }
    }

    private static void aim(net.minecraft.server.MinecraftServer s, net.minecraft.server.level.ServerPlayer player,
            net.minecraft.world.phys.Vec3 target) {
        var d = target.subtract(player.getEyePosition());
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        double pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), String.format(java.util.Locale.ROOT,
                "execute as @a at @s run tp @s ~ ~ ~ %.3f %.3f", yaw, pitch));
    }
}
