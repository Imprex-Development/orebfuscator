package dev.imprex.orebfuscator.injector;

import dev.imprex.orebfuscator.Orebfuscator;
import io.netty.channel.ChannelFutureListener;

import java.util.concurrent.CompletableFuture;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;

public record PacketSendAction(Packet<?> packet, ChannelFutureListener listener, boolean flush,
                               CompletableFuture<Void> future, boolean blocksBypass, long enqueuedAt) implements PendingAction {

  public PacketSendAction(Packet<?> packet, ChannelFutureListener listener, boolean flush,
      CompletableFuture<Void> future, boolean blocksBypass) {
    this(packet, listener, flush, future, blocksBypass, System.nanoTime());
  }

  @Override
  public boolean isComplete() {
    return future == null || future.isDone();
  }

  @Override
  public void accept(Connection connection) {
    connection.sendPacket(packet, listener, flush);
    Orebfuscator.injectorStatistics.packetDelayAny.add(System.nanoTime() - this.enqueuedAt);
  }
}
