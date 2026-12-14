package com.mrfuzzihead.sync.common.packet;

import net.minecraft.entity.player.EntityPlayer;

import com.mrfuzzihead.sync.common.Sync;

import cpw.mods.fml.relauncher.Side;
import ichun.common.core.network.AbstractPacket;
import io.netty.buffer.ByteBuf;

public class PacketZoomCamera extends AbstractPacket {

    public int posX;
    public int posY;
    public int posZ;
    public int dimID;
    public int zoomFace;
    public boolean zoom;
    public boolean zoomDeath;

    public PacketZoomCamera() {}

    public PacketZoomCamera(int posX, int posY, int posZ, int dimID, int zoomFace, boolean zoom, boolean zoomDeath) {
        this.posX = posX;
        this.posY = posY;
        this.posZ = posZ;
        this.dimID = dimID;
        this.zoomFace = zoomFace;
        this.zoom = zoom;
        this.zoomDeath = zoomDeath;
    }

    public void writeTo(ByteBuf buffer, Side side) {
        buffer.writeInt((int) Math.floor(this.posX));
        buffer.writeInt((int) Math.floor(this.posY));
        buffer.writeInt((int) Math.floor(this.posZ));
        buffer.writeInt(this.dimID);
        buffer.writeInt(this.zoomFace);
        buffer.writeBoolean(this.zoom);
        buffer.writeBoolean(this.zoomDeath);
    }

    public void readFrom(ByteBuf buffer, Side side) {
        this.posX = buffer.readInt();
        this.posY = buffer.readInt();
        this.posZ = buffer.readInt();
        this.dimID = buffer.readInt();
        this.zoomFace = buffer.readInt();
        this.zoom = buffer.readBoolean();
        this.zoomDeath = buffer.readBoolean();
    }

    public void execute(Side side, EntityPlayer player) {
        if (side != Side.CLIENT) {
            return;
        }

        if (Sync.proxy == null || Sync.proxy.tickHandlerClient == null) {
            return;
        }

        Sync.proxy.tickHandlerClient.zoomX = this.posX;
        Sync.proxy.tickHandlerClient.zoomY = this.posY;
        Sync.proxy.tickHandlerClient.zoomZ = this.posZ;
        Sync.proxy.tickHandlerClient.zoomDimension = this.dimID;
        Sync.proxy.tickHandlerClient.zoomFace = this.zoomFace;
        Sync.proxy.tickHandlerClient.zoom = this.zoom;
        Sync.proxy.tickHandlerClient.zoomDeath = this.zoomDeath;
        Sync.proxy.tickHandlerClient.zoomTimer = 60;
    }
}
