package at.felix.waidwerk;

import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class Content {
    public static Item DAGGER, CARCASS, PELT_RUG, TROPHY;

    static void register() {
        DAGGER = item("dagger", Item::new, new Item.Properties().sword(ToolMaterial.IRON, 0.0F, -1.4F));
        CARCASS = item("carcass", CarcassItem::new, new Item.Properties().stacksTo(1));
        Block rug = block("pelt_rug", CarpetBlock::new,
                BlockBehaviour.Properties.of().strength(0.1F).sound(SoundType.WOOL));
        Block trophy = block("trophy", TrophyBlock::new,
                BlockBehaviour.Properties.of().strength(1.0F).sound(SoundType.WOOD).noOcclusion());
        PELT_RUG = item("pelt_rug", p -> new BlockItem(rug, p), new Item.Properties().useBlockDescriptionPrefix());
        TROPHY = item("trophy", p -> new BlockItem(trophy, p), new Item.Properties().useBlockDescriptionPrefix());

        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> tab.accept(DAGGER));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Waidwerk.ID, name);
    }

    private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory,
                               BlockBehaviour.Properties props) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
    }
}
