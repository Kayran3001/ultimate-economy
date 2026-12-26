package fr.ueco.bot;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/** Connexion factice : un bot n'a pas de vrai client, tout ce qu'on lui envoie est ignoré. */
public class FakeConnection extends Connection {
    public FakeConnection(PacketFlow flow) { super(flow); }

    @Override public void setReadOnly() {}

    @Override public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {}

    @Override public void handleDisconnection() {}

    @Override public void setListenerForServerboundHandshake(PacketListener listener) {}

    @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> info, T listener) {}
}
