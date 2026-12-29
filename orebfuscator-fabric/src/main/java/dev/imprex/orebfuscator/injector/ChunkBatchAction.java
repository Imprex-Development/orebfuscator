package dev.imprex.orebfuscator.injector;

import dev.imprex.orebfuscator.Orebfuscator;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

public class ChunkBatchAction implements PendingAction {

  private final long enqueuedAt = System.nanoTime();

  private final AtomicBoolean finished = new AtomicBoolean(false);
  private final List<PacketSendAction> actions = new ArrayList<>();

  public void addPacket(PacketSendAction action) {
    this.actions.add(action);
  }

  @Override
  public boolean blocksBypass() {
    return this.actions.stream().anyMatch(PacketSendAction::blocksBypass);
  }

  public void finish() {
    this.finished.set(true);
  }

  @Override
  public boolean isComplete() {
    return this.finished.get() && this.actions.stream().allMatch(PacketSendAction::isComplete);
  }

  @Override
  public void accept(Connection connection) {
    connection.sendPacket(ClientboundChunkBatchStartPacket.INSTANCE, null, false);

    int chunks = 0;
    for (var action : this.actions) {
      action.accept(connection);
      if (action.packet() instanceof ClientboundLevelChunkWithLightPacket) {
        chunks++;
      }
    }

    connection.sendPacket(new ClientboundChunkBatchFinishedPacket(chunks), null, true);
    Orebfuscator.injectorStatistics.packetDelayChunk.add(System.nanoTime() - this.enqueuedAt);
  }
}
