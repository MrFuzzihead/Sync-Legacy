package com.mrfuzzihead.sync.common.packet;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.shell.ShellState;
import com.mrfuzzihead.sync.common.tileentity.TileEntityDualVertical;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellStorage;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import ichun.common.core.network.AbstractPacket;
import io.netty.buffer.ByteBuf;

public class PacketShellState extends AbstractPacket {

    public boolean remove;
    public TileEntityDualVertical dv;
    public int x;
    public int y;
    public int z;
    public int dim;
    public float buildProgress;
    public float powerReceived;
    public String name;
    public String dimName;
    public boolean isConstructor;
    public boolean isHome;
    public NBTTagCompound tag;

    public PacketShellState() {}

    public PacketShellState(TileEntityDualVertical dv1, boolean remove) {
        this.remove = remove;
        this.dv = dv1;
    }

    public void writeTo(ByteBuf buffer, Side side) {
        buffer.writeBoolean(this.remove);
        this.dv.writeShellStateData(buffer);
    }

    public void readFrom(ByteBuf buffer, Side side) {
        this.remove = buffer.readBoolean();
        this.x = buffer.readInt();
        this.y = buffer.readInt();
        this.z = buffer.readInt();
        this.dim = buffer.readInt();
        this.buildProgress = buffer.readFloat();
        this.powerReceived = buffer.readFloat();
        this.name = ByteBufUtils.readUTF8String(buffer);
        this.dimName = ByteBufUtils.readUTF8String(buffer);
        this.isConstructor = buffer.readBoolean();
        this.isHome = buffer.readBoolean();
        if (!this.isConstructor) {
            this.tag = ByteBufUtils.readTag(buffer);
        }
    }

    public void execute(Side side, EntityPlayer player) {
        this.handleClient();
    }

    @SideOnly(Side.CLIENT)
    public void handleClient() {
        Minecraft mc = Minecraft.getMinecraft();
        ShellState state = new ShellState(this.x, this.y, this.z, this.dim);
        if (this.remove) {
            for (int i = Sync.proxy.tickHandlerClient.shells.size() - 1; i >= 0; i--) {
                ShellState state1 = Sync.proxy.tickHandlerClient.shells.get(i);
                if (state1.matches(state)) {
                    Sync.proxy.tickHandlerClient.shells.remove(i);
                }
            }
        } else {
            state.buildProgress = this.buildProgress;
            state.powerReceived = this.powerReceived;
            state.name = this.name;
            state.dimName = this.dimName;
            state.isConstructor = this.isConstructor;
            state.isHome = this.isHome;

            upsertShell(Sync.proxy.tickHandlerClient.shells, state);

            if (state.playerState == null) {
                state.playerState = TileEntityShellStorage
                    .createPlayer(mc.theWorld, mc.thePlayer.getCommandSenderName());
            }
            if (!state.isConstructor) {
                NBTTagCompound tag = this.tag;
                if (tag.hasKey("Inventory")) {
                    TileEntityDualVertical.addShowableEquipToPlayer(state.playerState, tag);
                }
            }
        }
    }

    /**
     * Inserts the given shell state into the client list, replacing an existing entry for the same block instead of
     * appending a duplicate.
     *
     * @return true when an existing entry was replaced in place, false when the state was appended
     */
    static boolean upsertShell(List<ShellState> shells, ShellState state) {
        for (int i = 0; i < shells.size(); i++) {
            ShellState existing = shells.get(i);
            if (existing.matches(state)) {
                if (existing.playerState != null) {
                    state.playerState = existing.playerState;
                }
                shells.set(i, state);
                return true;
            }
        }

        shells.add(state);
        return false;
    }
}
