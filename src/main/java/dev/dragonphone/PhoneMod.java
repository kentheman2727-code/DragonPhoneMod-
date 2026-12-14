package dev.dragonphone;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

public class PhoneMod implements ModInitializer {
    public static Item PHONE;

    @Override
    public void onInitialize() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("dragonphone", "phone"));
        PHONE = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(PHONE));

        PayloadTypeRegistry.serverboundPlay().register(Net.ToServer.TYPE, Net.ToServer.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.ToClient.TYPE, Net.ToClient.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(Net.ToServer.TYPE,
                (payload, context) -> Calls.handle(context.player(), payload));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Calls.end(server, handler.getPlayer().getUUID());
            Calls.left(server, handler.getPlayer().getUUID());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Calls.join(handler.getPlayer()));
        ServerTickEvents.END_SERVER_TICK.register(Calls::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Calls.clear());
    }
}
