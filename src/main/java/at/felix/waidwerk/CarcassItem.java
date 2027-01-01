package at.felix.waidwerk;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Getragene Beute: auf eine Kette klicken zum Aufhaengen, sonst wird sie abgelegt. */
public class CarcassItem extends Item {
    public CarcassItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            return Carry.place(level, player, context.getItemInHand(), context.getClickedPos(), context.getClickedFace());
        }
        return InteractionResult.SUCCESS;
    }
}
