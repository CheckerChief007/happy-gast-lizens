package at.felix.waidwerk;

/** Kopf auf Holzbrett (gecraftet): haengt nur an Waenden. */
public class TrophyBlock extends HeadBlock {
    public TrophyBlock(Properties properties) {
        super(properties);
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState getStateForPlacement(
            net.minecraft.world.item.context.BlockPlaceContext context) {
        if (context.getClickedFace().getAxis().isVertical()) return null;
        return super.getStateForPlacement(context);
    }
}
