package dev.imprex.orebfuscator.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.imprex.orebfuscator.Orebfuscator;
import dev.imprex.orebfuscator.event.ConnectionEvents;
import dev.imprex.orebfuscator.injector.ChunkBatchAction;
import dev.imprex.orebfuscator.injector.PacketSendAction;
import dev.imprex.orebfuscator.injector.PendingAction;
import dev.imprex.orebfuscator.logging.OfcLogger;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;

import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionMixin {

  @Shadow
  @Final
  private Queue<Consumer<Connection>> pendingActions;

  @Unique
  private ChunkBatchAction orebfuscator$pendingChunkBatch;

  @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
      at = @At(value = "INVOKE",
          target = "Lnet/minecraft/network/Connection;genericsFtw(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;)V"))
  public void orebfuscator$genericsFtw(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci,
      @Local(name = "packetListener") PacketListener packetListener) {
    ConnectionEvents.RECEIVE.invoker().onPacketReceive((Connection) (Object) this, packet, packetListener);
  }

  @Redirect(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
      at = @At(value = "INVOKE",
          target = "Lnet/minecraft/network/Connection;sendPacket(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V"))
  public void orebfuscator$send(Connection instance, Packet<?> packet, ChannelFutureListener listener, boolean flush) {
    synchronized (this.pendingActions) {
      if (packet instanceof ClientboundChunkBatchStartPacket) {
        if (this.orebfuscator$pendingChunkBatch != null) {
          this.orebfuscator$finishBatch();
          OfcLogger.warn("A new chunk batch started before the preceding batch ended.");
        }
        this.orebfuscator$pendingChunkBatch = new ChunkBatchAction();
        this.pendingActions.add(this.orebfuscator$pendingChunkBatch);
        return;
      }

      if (packet instanceof ClientboundChunkBatchFinishedPacket) {
        this.orebfuscator$finishBatch();
        return;
      }

      var future = orebfuscator$prepareSend(instance, packet);
      if (future == null && this.pendingActions.isEmpty()) {
        this.orebfuscator$sendImmediately(instance, packet, listener, flush);
        return;
      }

      boolean barrier = orebfuscator$anyPacketMatches(packet, ConnectionMixin::orebfuscator$isBarrier);
      if (barrier) {
        this.orebfuscator$finishBatch();
      }

      boolean terrain = orebfuscator$anyPacketMatches(packet, ConnectionMixin::orebfuscator$isTerrain);
      if (future == null && !terrain && !barrier
          && this.pendingActions.stream().allMatch(action -> action instanceof PendingAction pending
              && !pending.blocksBypass())) {
        this.orebfuscator$sendImmediately(instance, packet, listener, flush);
        return;
      }

      var batch = this.orebfuscator$pendingChunkBatch;
      boolean flushPacket = flush && (batch == null || !(packet instanceof ClientboundLevelChunkWithLightPacket));
      var action = new PacketSendAction(packet, listener, flushPacket, future, barrier || !terrain);
      if (batch != null) {
        batch.addPacket(action);
      } else {
        this.pendingActions.add(action);
      }
    }
  }

  @Inject(method = "sendPacket(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
      at = @At("HEAD"))
  private void orebfuscator$onSend(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
    ConnectionEvents.SEND.invoker().onSend((Connection) (Object) this, packet);
  }

  @Unique
  private static CompletableFuture<Void> orebfuscator$prepareSend(Connection connection, Packet<?> packet) {
    try {
      return ConnectionEvents.BEFORE_SEND.invoker().onBeforeSend(connection, packet);
    } catch (RuntimeException error) {
      OfcLogger.error("Unable to prepare outgoing packet. Sending packet anyway.", error);
      return null;
    }
  }

  @Unique
  private void orebfuscator$finishBatch() {
    if (this.orebfuscator$pendingChunkBatch != null) {
      this.orebfuscator$pendingChunkBatch.finish();
      this.orebfuscator$pendingChunkBatch = null;
    }
  }

  @Unique
  private void orebfuscator$sendImmediately(Connection connection, Packet<?> packet, ChannelFutureListener listener,
      boolean flush) {
    connection.sendPacket(packet, listener, flush);
    Orebfuscator.injectorStatistics.packetDelayAny.add(0L);
  }

  @Unique
  private static boolean orebfuscator$isBarrier(Packet<?> packet) {
    return packet.isTerminal()
        || packet instanceof ClientboundRespawnPacket
        || packet instanceof ClientboundLoginPacket
        || packet instanceof ClientboundDisconnectPacket;
  }

  @Unique
  private static boolean orebfuscator$isTerrain(Packet<?> packet) {
    return packet instanceof ClientboundLevelChunkWithLightPacket
        || packet instanceof ClientboundBlockUpdatePacket
        || packet instanceof ClientboundBlockEntityDataPacket
        || packet instanceof ClientboundSectionBlocksUpdatePacket
        || packet instanceof ClientboundLightUpdatePacket
        || packet instanceof ClientboundChunksBiomesPacket
        || packet instanceof ClientboundForgetLevelChunkPacket;
  }

  @Unique
  private static boolean orebfuscator$anyPacketMatches(Packet<?> packet, Predicate<Packet<?>> predicate) {
    if (predicate.test(packet)) {
      return true;
    }
    if (packet instanceof BundlePacket<?> bundle) {
      for (var nested : bundle.subPackets()) {
        if (orebfuscator$anyPacketMatches(nested, predicate)) {
          return true;
        }
      }
    }
    return false;
  }

  @WrapOperation(method = "flushQueue",
      at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
  public <E> E orebfuscator$flushQueue(Queue<E> instance, Operation<E> original) {
    var action = instance.peek();

    if (action instanceof PendingAction pendingAction && !pendingAction.isComplete()) {
      return null;
    }

    return instance.poll();
  }
}
