package at.felix.waidwerk;

import com.mojang.serialization.Codec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class Content {
    public static final List<String> SPECIES = List.of("cow", "pig", "sheep", "chicken", "rabbit", "other");
    public static Item DAGGER, CARCASS;
    public static final Map<String, Item> HEADS = new LinkedHashMap<>();
    public static final Map<String, Item> RUGS = new LinkedHashMap<>();
    public static final Map<String, Item> TROPHIES = new LinkedHashMap<>();

    /** Zeitpunkt des Todes; solange gesetzt, liegt das Tier als Beute herum. */
    public static final AttachmentType<Long> CORPSE = AttachmentRegistry.create(id("corpse"),
            b -> b.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
    /** Position der Kette, an der die Beute haengt. */
    public static final AttachmentType<Long> HUNG = AttachmentRegistry.create(id("hung"),
            b -> b.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
    public static final AttachmentType<Integer> STAMINA = AttachmentRegistry.create(id("stamina"),
            b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
    public static final AttachmentType<Integer> NOISE = AttachmentRegistry.create(id("noise"),
            b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

    static void register() {
        DAGGER = item("dagger", Item::new, new Item.Properties().sword(ToolMaterial.IRON, 0.0F, -1.4F));
        CARCASS = item("carcass", CarcassItem::new, new Item.Properties().stacksTo(1));
        for (String s : SPECIES) {
            HEADS.put(s, blockItem("head_" + s, HeadBlock::new, SoundType.WOOL));
            RUGS.put(s, blockItem("rug_" + s, CarpetBlock::new, SoundType.WOOL));
            TROPHIES.put(s, blockItem("trophy_" + s, TrophyBlock::new, SoundType.WOOD));
        }
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> {
            tab.accept(DAGGER);
            RUGS.values().forEach(tab::accept);
            HEADS.values().forEach(tab::accept);
            TROPHIES.values().forEach(tab::accept);
        });
    }

    /** Welches Fell und welcher Kopf passen zu dem Tier? Mod-Tiere bekommen "other". */
    public static String species(LivingEntity entity) {
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (!type.getNamespace().equals("minecraft")) return "other";
        if (type.getPath().equals("mooshroom")) return "cow";
        return SPECIES.contains(type.getPath()) ? type.getPath() : "other";
    }

    public static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Waidwerk.ID, name);
    }

    private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
    }

    private static Item blockItem(String name, Function<BlockBehaviour.Properties, Block> factory, SoundType sound) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
        Block block = Registry.register(BuiltInRegistries.BLOCK, key,
                factory.apply(BlockBehaviour.Properties.of().strength(0.4F).sound(sound).noOcclusion().setId(key)));
        return item(name, p -> new BlockItem(block, p), new Item.Properties().useBlockDescriptionPrefix());
    }
}
