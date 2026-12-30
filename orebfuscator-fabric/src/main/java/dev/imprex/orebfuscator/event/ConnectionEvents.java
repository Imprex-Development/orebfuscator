package dev.imprex.orebfuscator.event;

import java.util.concurrent.CompletableFuture;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public class ConnectionEvents {

  public static final Event<BeforeSend> BEFORE_SEND =
      EventFactory.createArrayBacked(BeforeSend.class, callbacks -> (connection, packet) -> {
        for (BeforeSend callback : callbacks) {
          var future = callback.onBeforeSend(connection, packet);
          if (future != null) {
            return future;
          }
        }

        return null;
      });

  public static final Event<Send> SEND =
      EventFactory.createArrayBacked(Send.class, callbacks -> (connection, packet) -> {
        for (Send callback : callbacks) {
          callback.onSend(connection, packet);
        }
      });

  public static final Event<Receive> RECEIVE =
      EventFactory.createArrayBacked(Receive.class, callbacks -> (connection, packet, packetListener) -> {
        for (Receive callback : callbacks) {
          callback.onPacketReceive(connection, packet, packetListener);
        }
      });

  private ConnectionEvents() {
  }

  @FunctionalInterface
  public interface BeforeSend {
    @Nullable CompletableFuture<Void> onBeforeSend(Connection connection, Packet<?> packet);
  }

  @FunctionalInterface
  public interface Send {
    void onSend(Connection connection, Packet<?> packet);
  }

  @FunctionalInterface
  public interface Receive {
    void onPacketReceive(Connection connection, Packet<?> packet, PacketListener packetListener);
  }
}
