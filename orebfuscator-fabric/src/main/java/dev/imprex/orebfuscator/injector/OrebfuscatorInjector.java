package dev.imprex.orebfuscator.injector;

import dev.imprex.orebfuscator.Orebfuscator;
import dev.imprex.orebfuscator.PermissionRequirements;
import dev.imprex.orebfuscator.config.api.ProximityConfig;
import dev.imprex.orebfuscator.event.ConnectionEvents;
import dev.imprex.orebfuscator.iterop.FabricChunkPacketAccessor;
import dev.imprex.orebfuscator.iterop.FabricPlayerAccessor;
import dev.imprex.orebfuscator.obfuscation.ObfuscationPipeline;
import dev.imprex.orebfuscator.statistics.InjectorStatistics;

import java.util.concurrent.CompletableFuture;

import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;

public class OrebfuscatorInjector {

  private final ObfuscationPipeline pipeline;
  private final InjectorStatistics statistics;

  public OrebfuscatorInjector(Orebfuscator orebfuscator) {
    this.pipeline = orebfuscator.obfuscationPipeline();
    this.statistics = orebfuscator.statistics().injector;

    ConnectionEvents.BEFORE_SEND.register(this::onBeforeSend);
    ConnectionEvents.SEND.register(this::onSend);
    ConnectionEvents.RECEIVE.register(this::onPacketReceive);
  }

  private void onPacketReceive(Connection connection, Packet<?> packet, PacketListener packetListener) {
    if (packet instanceof ServerboundChunkBatchReceivedPacket(float desiredChunksPerTick)) {
      statistics.injectorBatchSize.add(Math.round(desiredChunksPerTick));
    }
  }

  private CompletableFuture<Void> onBeforeSend(Connection connection, Packet<?> packet) {
    if (packet instanceof ClientboundForgetLevelChunkPacket) {
      return null;
    }

    var timer = statistics.injectorDelaySync.start();
    try {
      if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket) {
        var player = getPlayer(connection);
        if (player != null) {
          return onChunkSend(player, chunkPacket);
        }
      }

      return null;
    } finally {
      timer.stop();
    }
  }

  private void onSend(Connection connection, Packet<?> packet) {
    if (packet instanceof ClientboundForgetLevelChunkPacket forgetPacket) {
      // Earlier chunk preparation has completed by the time the unload leaves the queue.
      var timer = statistics.injectorDelaySync.start();
      try {
        var player = getPlayer(connection);
        if (player != null) {
          onChunkForgetSend(player, forgetPacket);
        }
      } finally {
        timer.stop();
      }
    } else if (packet instanceof BundlePacket<?> bundle) {
      for (var nested : bundle.subPackets()) {
        onSend(connection, nested);
      }
    }
  }

  private static @Nullable FabricPlayerAccessor getPlayer(Connection connection) {
    if (connection.getPacketListener() instanceof ServerGamePacketListenerImpl listener) {
      return FabricPlayerAccessor.tryGet(listener.player);
    }
    return null;
  }

  private CompletableFuture<Void> onChunkSend(FabricPlayerAccessor player,
      ClientboundLevelChunkWithLightPacket packet) {
    if (!player.isAlive()) {
      return null;
    }

    var world = player.world();
    if (player.hasPermission(PermissionRequirements.BYPASS) || !world.config().needsObfuscation()) {
      return null;
    }

    var packetAccessor = new FabricChunkPacketAccessor(packet);

    var neighboringChunks = world.getNeighboringChunksNow(packetAccessor.chunkX(), packetAccessor.chunkZ());

    return pipeline.request(world, player, packetAccessor, neighboringChunks).toCompletableFuture();
  }

  private void onChunkForgetSend(FabricPlayerAccessor player, ClientboundForgetLevelChunkPacket packet) {
    if (player.hasPermission(PermissionRequirements.BYPASS)) {
      return;
    }

    ProximityConfig proximityConfig = player.world().config().proximity();
    if (proximityConfig == null || !proximityConfig.isEnabled()) {
      return;
    }

    player.orebfuscatorPlayer().removeChunk(player.world(), packet.pos().x(), packet.pos().z());
  }
}
