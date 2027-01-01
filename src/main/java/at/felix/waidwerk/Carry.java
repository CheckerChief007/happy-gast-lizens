package at.felix.waidwerk;

import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

/** Beute aufnehmen, ablegen und aufhaengen. Das Tier wird komplett im Item gespeichert (auch Mod-Tiere). */
public final class Carry {
    public static void pickUp(ServerLevel level, ServerPlayer player, Animal animal) {
        if (!animal.isAlive()) return;
        animal.removeAttached(Content.HUNG);
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(LogUtils.getLogger())) {
            TagValueOutput out = TagValueOutput.createWithContext(problems, level.registryAccess());
            animal.saveWithoutId(out);
            CompoundTag data = new CompoundTag();
            data.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString());
            data.put("entity", out.buildResult());
            ItemStack stack = new ItemStack(Content.CARCASS);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            stack.set(DataComponents.ITEM_NAME,
                    Component.translatable("item.waidwerk.carcass_of", animal.getType().getDescription()));
            animal.discard();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        }
    }

    static InteractionResult place(ServerLevel level, ServerPlayer player, ItemStack stack, BlockPos clicked, Direction face) {
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom == null) return InteractionResult.FAIL;
        CompoundTag data = custom.copyTag();
        Identifier typeId = Identifier.parse(data.getStringOr("type", "minecraft:pig"));
        Entity entity = BuiltInRegistries.ENTITY_TYPE.getValue(typeId).create(level, EntitySpawnReason.LOAD);
        if (!(entity instanceof Animal animal)) return InteractionResult.FAIL;
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(LogUtils.getLogger())) {
            animal.load(TagValueInput.create(problems, level.registryAccess(), data.getCompoundOrEmpty("entity")));
        }
        animal.setUUID(UUID.randomUUID()); // falls das Item kopiert wurde

        if (isChain(level, clicked)) {
            BlockPos end = clicked;
            while (isChain(level, end.below())) end = end.below();
            double y = end.getY() - animal.getBbWidth() * 1.65 - 0.02; // Hinterteil beruehrt die Kette
            animal.snapTo(end.getX() + 0.5, y, end.getZ() + 0.5, player.getYRot(), 0); // Bauch zum Spieler
            if (!level.noCollision(animal)) {
                player.sendSystemMessage(Component.translatable("message.waidwerk.no_room"), true);
                return InteractionResult.FAIL;
            }
            animal.setNoAi(true);
            animal.setNoGravity(true);
            animal.setAttached(Content.HUNG, end.asLong());
            Hunting.award(player, "hanging");
        } else {
            BlockPos pos = clicked.relative(face);
            animal.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot() + 90, 0);
            animal.setNoGravity(false);
            animal.setNoAi(false); // faellt zu Boden, danach wieder starr
        }
        animal.yBodyRot = animal.getYRot();
        animal.yHeadRot = animal.getYRot();
        animal.setAttached(Content.CORPSE, level.getGameTime() - 40); // liegt schon
        level.addFreshEntity(animal);
        Hunting.track(animal);
        stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    static boolean isChain(Level level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath().endsWith("chain");
    }
}
