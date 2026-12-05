package ru.bytewizard.deepworld;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import ru.bytewizard.deepworld.dimension.DepthGuard;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import ru.bytewizard.deepworld.migration.MigrationManager;
import ru.bytewizard.deepworld.command.DeepWorldCommands;

import java.util.function.Supplier;

@Mod(DeepWorld.MODID)
public final class DeepWorld {
    public static final String MODID = "bytewizard_deepworld";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MODID);
    public static final Supplier<AttachmentType<Integer>> MIGRATION_REVISION =
            ATTACHMENTS.register("migration_revision", () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT).build());

    private MigrationManager manager;

    public DeepWorld(IEventBus modBus, ModContainer container) {
        ATTACHMENTS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC, "bytewizard-deepworld.toml");
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void beforeStart(ServerAboutToStartEvent event) {
        DepthGuard.check(event.getServer());
    }

    @SubscribeEvent
    public void started(ServerStartedEvent event) {
        if (manager != null) manager.close();
        manager = new MigrationManager(event.getServer());
        var level = event.getServer().overworld();
        LOGGER.info("DeepWorld: actual Overworld range [{}, {}), migration enabled={}",
                level.getMinBuildHeight(), level.getMaxBuildHeight(), Config.MIGRATE.get());
    }

    @SubscribeEvent
    public void tick(ServerTickEvent.Post event) {
        if (manager != null && manager.server() == event.getServer()) manager.tick();
    }

    @SubscribeEvent
    public void stopping(ServerStoppingEvent event) {
        if (manager != null) {
            manager.close();
            manager = null;
        }
    }

    @SubscribeEvent
    public void commands(RegisterCommandsEvent event) {
        DeepWorldCommands.register(event.getDispatcher(), () -> manager);
    }
}
