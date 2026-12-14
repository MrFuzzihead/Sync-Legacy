package com.mrfuzzihead.sync.common.tileentity;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.shell.ShellHandler;

import cpw.mods.fml.common.Optional.Method;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import ichun.common.core.EntityHelperBase;

public class TileEntityShellStorage extends TileEntityDualVertical {

    public boolean occupied = false;
    public boolean syncing = false;
    public boolean hasPower = true;
    public EntityPlayer playerInstance = null;
    /**
     * Last player name for which a preview player entity was built; used to detect a change, not necessarily the
     * previous occupant.
     */
    public String renderedPlayerName = "";
    public int occupationTime = 0;

    @Override
    public void updateEntity() {
        if (this.resync && this.worldObj.isRemote
            && !this.playerName.equalsIgnoreCase("")
            && !this.renderedPlayerName.equals(this.playerName)
            && this.syncing) {
            this.playerInstance = createPlayer(this.worldObj, this.playerName);
            this.renderedPlayerName = this.playerName;
            if (this.playerNBT.hasKey("Inventory")) {
                this.playerInstance.readFromNBT(this.playerNBT);
            }

            this.notifyBlockUpdate();
        }

        if (this.top && this.pair != null) {
            TileEntityShellStorage ss = (TileEntityShellStorage) this.pair;
            this.occupied = ss.occupied;
            this.syncing = ss.syncing;
            this.hasPower = ss.hasPower;
            this.playerInstance = ss.playerInstance;
            this.renderedPlayerName = ss.renderedPlayerName;
            this.occupationTime = ss.occupationTime;
        }

        super.updateEntity();
        // A decorative unit that owns nobody has nothing to settle, power or register, so skip the whole section.
        // This keeps two redstone scans and two power scans per tick off every unowned shell.
        if (this.playerName.isEmpty() && !this.occupied
            && !this.syncing
            && !this.vacating
            && this.playerNBT.hasNoTags()) {
            return;
        }

        if (!this.top && this.occupied && !this.worldObj.isRemote && !this.syncing) {
            EntityPlayer player = this.worldObj.getPlayerEntityByName(this.playerName);
            if (player != null) {
                double d3 = player.posX - (this.xCoord + 0.5);
                double d4 = player.boundingBox.minY - this.yCoord;
                double d5 = player.posZ - (this.zCoord + 0.5);
                double dist = MathHelper.sqrt_double(d3 * d3 + d4 * d4 + d5 * d5);
                if (dist > 0.75) {
                    this.occupied = false;
                    this.playerName = "";
                    this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
                    this.notifyBlockUpdate();
                }
            } else {
                this.occupied = false;
                this.playerName = "";
                this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
                this.notifyBlockUpdate();
            }
        }

        if (this.syncing && this.occupationTime > 0) {
            this.occupationTime--;
            if (this.occupationTime == 0) {
                if (this.vacating) {
                    if (!this.worldObj.isRemote && !this.top) {
                        this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
                        this.notifyBlockUpdate();
                        ShellHandler.removeShell(this.playerName, this);
                    }

                    this.vacating = false;
                    this.occupied = false;
                    this.syncing = false;
                    this.renderedPlayerName = this.playerName = "";
                    this.playerNBT = new NBTTagCompound();
                } else if (!this.worldObj.isRemote && this.occupied
                    && this.isPowered()
                    && !this.playerName.equalsIgnoreCase("")
                    && !this.top
                    && !ShellHandler.isShellAlreadyRegistered(this)) {
                        ShellHandler.addShell(this.playerName, this, true);
                        this.notifyBlockUpdate();
                    }
            }
        }

        if (!this.worldObj.isRemote && !this.top) {
            if (!this.isPowered() && ShellHandler.isShellAlreadyRegistered(this)) {
                ShellHandler.removeShell(this.playerName, this);
                this.hasPower = false;
                this.notifyBlockUpdate();
            } else if (this.playerNBT.hasKey("Inventory") && this.isPowered()
                && !this.playerName.equalsIgnoreCase("")
                && !ShellHandler.isShellAlreadyRegistered(this)) {
                    ShellHandler.addShell(this.playerName, this, true);
                    this.hasPower = true;
                    this.notifyBlockUpdate();
                }

            if (this.powerAmount() >= Sync.config.getSessionInt("shellStoragePowerRequirement") && !this.hasPower) {
                this.hasPower = true;
                ShellHandler.addShell(this.playerName, this, true);
                this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
            }

            if (this.powerAmount() < Sync.config.getSessionInt("shellStoragePowerRequirement") && this.hasPower) {
                this.hasPower = false;
                ShellHandler.removeShell(this.playerName, this);
                this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
            }

            this.powReceived = 0;
        }
    }

    @SideOnly(Side.CLIENT)
    public static EntityPlayer createPlayer(World world, String playerName) {
        return new EntityOtherPlayerMP(world, EntityHelperBase.getFullGameProfileFromName(playerName));
    }

    public boolean isPowered() {
        return this.top && this.pair != null ? ((TileEntityShellStorage) this.pair).isPowered()
            : (this.worldObj.isBlockIndirectlyGettingPowered(this.xCoord, this.yCoord, this.zCoord)
                || this.worldObj.isBlockIndirectlyGettingPowered(this.xCoord, this.yCoord + 1, this.zCoord))
                && this.hasPower;
    }

    @Override
    protected void writeSyncedData(NBTTagCompound tag) {
        super.writeSyncedData(tag);
        tag.setBoolean("occupied", this.occupied);
        tag.setBoolean("syncing", this.syncing);
        tag.setBoolean("hasPower", this.hasPower);
        tag.setInteger("occupationTime", this.occupationTime);
    }

    /**
     * The entering-player animation renders the restored snapshot's held item and armour, so the client needs the
     * player tag while syncing. Once the sync ends the tag is dropped from the description packet again.
     */
    @Override
    protected boolean needsPlayerNbtOnClient() {
        return this.syncing;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        this.occupied = tag.getBoolean("occupied");
        this.syncing = tag.getBoolean("syncing");
        this.hasPower = tag.getBoolean("hasPower");
        this.occupationTime = tag.getInteger("occupationTime");
    }

    @Override
    public void reset() {
        super.reset();
        this.syncing = false;
        this.playerInstance = null;
        this.vacating = false;
        this.occupied = false;
        this.occupationTime = 0;
        this.renderedPlayerName = "";
    }

    @Method(modid = "CoFHCore")
    public int receiveEnergy(ForgeDirection from, int maxReceive, boolean simulate) {
        if (Sync.config.getSessionInt("shellStoragePowerRequirement") == 0) {
            return 0;
        } else {
            int pow = maxReceive;
            if (maxReceive > Sync.config.getSessionInt("shellStoragePowerRequirement")) {
                pow = Sync.config.getSessionInt("shellStoragePowerRequirement");
            }

            if (!simulate) {
                this.powReceived = (int) (this.powReceived + (float) pow * Sync.config.getSessionInt("ratioRF"));
            }

            return pow;
        }
    }

    @Method(modid = "CoFHCore")
    public int extractEnergy(ForgeDirection from, int maxExtract, boolean simulate) {
        return 0;
    }

    @Method(modid = "CoFHCore")
    public boolean canConnectEnergy(ForgeDirection from) {
        return !this.top;
    }

    @Method(modid = "CoFHCore")
    public int getEnergyStored(ForgeDirection from) {
        return 0;
    }

    @Method(modid = "CoFHCore")
    public int getMaxEnergyStored(ForgeDirection from) {
        return 0;
    }
}
