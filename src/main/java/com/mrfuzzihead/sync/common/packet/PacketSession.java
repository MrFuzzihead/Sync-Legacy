package com.mrfuzzihead.sync.common.packet;

import net.minecraft.entity.player.EntityPlayer;

import com.mrfuzzihead.sync.common.Sync;

import cpw.mods.fml.relauncher.Side;
import ichun.common.core.network.AbstractPacket;
import io.netty.buffer.ByteBuf;

/**
 * Server-to-client session snapshot. The wire format is frozen at four ints in declaration order, so a client-bound
 * copy of this packet must never mutate server state: on the receiving server side the payload is consumed and
 * discarded instead of being applied to the global config session.
 */
public class PacketSession extends AbstractPacket {

    public void writeTo(ByteBuf buffer, Side side) {
        buffer.writeInt(Sync.config.getSessionInt("shellConstructionPowerRequirement"));
        buffer.writeInt(Sync.config.getSessionInt("allowCrossDimensional"));
        buffer.writeInt(Sync.config.getSessionInt("overrideDeathIfThereAreAvailableShells"));
        buffer.writeInt(Sync.config.getSessionInt("hardMode"));
    }

    public void readFrom(ByteBuf buffer, Side side) {
        // Always drain all four ints so the frame stays aligned, then apply only on the client.
        int shellConstructionPowerRequirement = buffer.readInt();
        int allowCrossDimensional = buffer.readInt();
        int overrideDeathIfThereAreAvailableShells = buffer.readInt();
        int hardMode = buffer.readInt();

        if (side != Side.CLIENT) {
            return;
        }

        Sync.config.updateSession("shellConstructionPowerRequirement", shellConstructionPowerRequirement);
        Sync.config.updateSession("allowCrossDimensional", allowCrossDimensional);
        Sync.config.updateSession("overrideDeathIfThereAreAvailableShells", overrideDeathIfThereAreAvailableShells);
        Sync.config.updateSession("hardMode", hardMode);
    }

    public void execute(Side side, EntityPlayer player) {
        if (side != Side.CLIENT) {
            return;
        }

        Sync.mapHardmodeRecipe();
    }
}
