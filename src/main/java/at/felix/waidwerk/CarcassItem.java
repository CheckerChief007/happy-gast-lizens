package at.felix.waidwerk;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Erlegte Beute: Rechtsklick mit Dolch in der anderen Hand zieht das Fell ab. */
public class CarcassItem extends Item {
    public CarcassItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (!player.getItemInHand(other).is(Content.DAGGER)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        ItemStack carcass = player.getItemInHand(hand);
        Component species = carcass.getOrDefault(DataComponents.ITEM_NAME, Component.literal("?"));
        give(player, Content.PELT_RUG, Component.translatable("item.waidwerk.pelt_of", species));
        give(player, Content.TROPHY, Component.translatable("item.waidwerk.trophy_of", species));
        carcass.shrink(1);
        return InteractionResult.SUCCESS;
    }

    private static void give(Player player, Item item, Component name) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, name);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
}
