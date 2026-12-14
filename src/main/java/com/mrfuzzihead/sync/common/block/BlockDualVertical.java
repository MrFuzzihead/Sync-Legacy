package com.mrfuzzihead.sync.common.block;

import java.util.EnumMap;
import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBed;
import net.minecraft.item.ItemMonsterPlacer;
import net.minecraft.item.ItemNameTag;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerDropsEvent;

import com.mrfuzzihead.sync.common.Sync;
import com.mrfuzzihead.sync.common.core.MorphCompat;
import com.mrfuzzihead.sync.common.packet.PacketPlayerEnterStorage;
import com.mrfuzzihead.sync.common.packet.PacketShellDeath;
import com.mrfuzzihead.sync.common.shell.ShellHandler;
import com.mrfuzzihead.sync.common.tileentity.TileEntityDualVertical;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellConstructor;
import com.mrfuzzihead.sync.common.tileentity.TileEntityShellStorage;
import com.mrfuzzihead.sync.common.tileentity.TileEntityTreadmill;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.network.NetworkRegistry.TargetPoint;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import ichun.common.core.EntityHelperBase;
import ichun.common.core.network.PacketHandler;

public class BlockDualVertical extends BlockContainer {

    /**
     * Block metadata, and the matching placer item damage.
     * <p>
     * These values are written into every chunk and into item damage. Do not renumber.
     */
    public static final int META_SHELL_CONSTRUCTOR = 0;
    public static final int META_SHELL_STORAGE = 1;
    public static final int META_TREADMILL = 2;

    public static int renderPass;

    public BlockDualVertical() {
        super(Material.iron);
    }

    /**
     * Runs {@code action} with the shared {@link DamageSource#outOfWorld} damage type swapped, restoring the
     * previous type even when the action throws.
     */
    static void withDamageType(String damageType, Runnable action) {
        String previous = DamageSource.outOfWorld.damageType;
        DamageSource.outOfWorld.damageType = damageType;
        try {
            action.run();
        } finally {
            DamageSource.outOfWorld.damageType = previous;
        }
    }

    private static TileEntityDualVertical getShellAt(IBlockAccess world, int x, int y, int z) {
        return getShellAt(world.getTileEntity(x, y, z));
    }

    private static TileEntityDualVertical getShellAt(TileEntity tileEntity) {
        return tileEntity instanceof TileEntityDualVertical ? (TileEntityDualVertical) tileEntity : null;
    }

    /**
     * Returns the dual-vertical tile entity directly across the pair boundary: below a top half, above a bottom half.
     */
    private static TileEntityDualVertical getPair(IBlockAccess world, int x, int y, int z,
        TileEntityDualVertical shell) {
        return getShellAt(world, x, y + (shell.top ? -1 : 1), z);
    }

    /**
     * Resolves the bottom half of a pair: the shell itself when it is not the top, or the dual-vertical tile entity
     * below a top half. Returns null when a top half has no matching dual-vertical tile below it.
     */
    private static TileEntityDualVertical resolveBottomShell(IBlockAccess world, int x, int y, int z,
        TileEntityDualVertical shell) {
        return shell.top ? getPair(world, x, y, z, shell) : shell;
    }

    public TileEntity createNewTileEntity(World world, int i) {
        return new TileEntityShellConstructor();
    }

    public TileEntity createTileEntity(World world, int metadata) {
        switch (metadata) {
            case META_SHELL_CONSTRUCTOR:
                return new TileEntityShellConstructor();
            case META_SHELL_STORAGE:
                return new TileEntityShellStorage();
            case META_TREADMILL:
                return new TileEntityTreadmill();
            default:
                return this.createNewTileEntity(world, metadata);
        }
    }

    public boolean isOpaqueCube() {
        return false;
    }

    public boolean renderAsNormalBlock() {
        return false;
    }

    public int quantityDropped(Random random) {
        return 0;
    }

    public int getRenderType() {
        return -1;
    }

    public int getRenderBlockPass() {
        return 0;
    }

    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister iconRegister) {
        this.blockIcon = iconRegister.registerIcon("sync:dvBlockPlaceholder");
    }

    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitVecX,
        float hitVecY, float hitVecZ) {
        TileEntity tileEntity = world.getTileEntity(x, y, z);
        TileEntityDualVertical dualVertical = getShellAt(tileEntity);
        if (dualVertical != null && !(player instanceof FakePlayer)) {
            TileEntityDualVertical bottom = resolveBottomShell(world, x, y, z, dualVertical);
            if (bottom != null) {
                dualVertical = bottom;
            }

            if (dualVertical instanceof TileEntityShellConstructor) {
                TileEntityShellConstructor shellConstructor = (TileEntityShellConstructor) dualVertical;
                if (shellConstructor.getPlayerName()
                    .equalsIgnoreCase("")) {
                    if (Sync.hasMorphMod && MorphCompat.hasMorph(player.getCommandSenderName())) {
                        player.addChatMessage(new ChatComponentTranslation("sync.isMorphed", new Object[0]));
                        return true;
                    }

                    shellConstructor.setPlayerName(player.getCommandSenderName());
                    if (!world.isRemote && !player.capabilities.isCreativeMode) {
                        withDamageType(
                            "shellConstruct",
                            () -> player.attackEntityFrom(
                                DamageSource.outOfWorld,
                                Sync.config.getInt("damageGivenOnShellConstruction")));
                    }

                    shellConstructor.markPairForUpdate();
                    return true;
                }

                if (shellConstructor.getPlayerName()
                    .equalsIgnoreCase(player.getCommandSenderName()) && player.capabilities.isCreativeMode) {
                    if (!world.isRemote) {
                        shellConstructor.constructionProgress = Sync.config
                            .getSessionInt("shellConstructionPowerRequirement");
                        ShellHandler.updatePlayerOfShells(player, null, true);
                        shellConstructor.markPairForUpdate();
                    }

                    return true;
                }
            } else if (dualVertical instanceof TileEntityShellStorage) {
                TileEntityShellStorage shellStorage = (TileEntityShellStorage) dualVertical;
                ItemStack itemStack = player.getCurrentEquippedItem();
                if (itemStack != null) {
                    if (itemStack.getItem() instanceof ItemNameTag) {
                        if ((itemStack.hasDisplayName() || !dualVertical.getName()
                            .equalsIgnoreCase("")) && (!itemStack.hasDisplayName()
                                || !dualVertical.getName()
                                    .equalsIgnoreCase(itemStack.getDisplayName()))) {
                            dualVertical.setName(itemStack.hasDisplayName() ? itemStack.getDisplayName() : "");
                            if (!player.capabilities.isCreativeMode && itemStack.stackSize-- <= 0) {
                                player.setCurrentItemOrArmor(0, null);
                            }

                            shellStorage.markPairForUpdate();
                            if (!world.isRemote) {
                                EntityPlayerMP entityPlayerMP = FMLCommonHandler.instance()
                                    .getMinecraftServerInstance()
                                    .getConfigurationManager()
                                    .func_152612_a(dualVertical.getPlayerName());
                                if (entityPlayerMP != null) {
                                    ShellHandler.updatePlayerOfShells(entityPlayerMP, null, true);
                                }
                            }

                            return true;
                        }

                        return false;
                    }

                    if (itemStack.getItem() instanceof ItemBed) {
                        shellStorage.isHomeUnit = !shellStorage.isHomeUnit;
                        world.markBlockForUpdate(shellStorage.xCoord, shellStorage.yCoord, shellStorage.zCoord);
                        world.markBlockForUpdate(shellStorage.xCoord, shellStorage.yCoord + 1, shellStorage.zCoord);
                        if (!world.isRemote) {
                            EntityPlayerMP entityPlayerMP = FMLCommonHandler.instance()
                                .getMinecraftServerInstance()
                                .getConfigurationManager()
                                .func_152612_a(dualVertical.getPlayerName());
                            if (entityPlayerMP != null) {
                                ShellHandler.updatePlayerOfShells(entityPlayerMP, null, true);
                            }
                        }

                        return true;
                    }
                }
            }
        } else if (tileEntity instanceof TileEntityTreadmill) {
            TileEntityTreadmill treadmill = (TileEntityTreadmill) tileEntity;
            if (treadmill.back) {
                treadmill = treadmill.pair;
            }

            if (treadmill != null && treadmill.getLatchedEntity() == null) {
                double radius = 7.0;
                List list = world.getEntitiesWithinAABB(
                    EntityLiving.class,
                    AxisAlignedBB
                        .getBoundingBox(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius));
                if (list != null && !list.isEmpty()) {
                    for (Object obj : list) {
                        EntityLiving entityliving = (EntityLiving) obj;
                        if (entityliving.getLeashed() && entityliving.getLeashedToEntity() == player
                            && TileEntityTreadmill.isEntityValidForTreadmill(entityliving)) {
                            if (!world.isRemote) {
                                treadmill.setLatchedEntity(entityliving);
                                treadmill.latchedHealth = entityliving.getHealth();
                                entityliving.setLocationAndAngles(
                                    treadmill.getMidCoord(0),
                                    treadmill.yCoord + 0.175,
                                    treadmill.getMidCoord(1),
                                    treadmill.getFacingYaw(),
                                    0.0F);
                                world.markBlockForUpdate(treadmill.xCoord, treadmill.yCoord, treadmill.zCoord);
                                entityliving.clearLeashed(true, !player.capabilities.isCreativeMode);
                            }

                            return true;
                        }
                    }
                }

                ItemStack itemStack = player.getCurrentEquippedItem();
                if (itemStack != null && itemStack.getItem() instanceof ItemMonsterPlacer
                    && (itemStack.getItemDamage() == 90 || itemStack.getItemDamage() == 95)
                    && !world.isRemote) {
                    Entity entity = ItemMonsterPlacer.spawnCreature(
                        world,
                        itemStack.getItemDamage(),
                        treadmill.getMidCoord(0),
                        treadmill.yCoord + 0.175,
                        treadmill.getMidCoord(1));
                    if (TileEntityTreadmill.isEntityValidForTreadmill(entity)) {
                        treadmill.setLatchedEntity((EntityLiving) entity);
                        treadmill.latchedHealth = ((EntityLiving) entity).getHealth();
                        entity.setLocationAndAngles(
                            treadmill.getMidCoord(0),
                            treadmill.yCoord + 0.175,
                            treadmill.getMidCoord(1),
                            treadmill.getFacingYaw(),
                            0.0F);
                        world.markBlockForUpdate(treadmill.xCoord, treadmill.yCoord, treadmill.zCoord);
                        return true;
                    }
                }
            }
        }

        return false;
    }

    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
        this.setBlockBounds(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
        TileEntity tileEntity = world.getTileEntity(x, y, z);
        if (tileEntity instanceof TileEntityShellStorage) {
            TileEntityShellStorage shellStorage = (TileEntityShellStorage) tileEntity;
            if ((shellStorage.top && shellStorage.pair != null && ((TileEntityShellStorage) shellStorage.pair).occupied
                || shellStorage.occupied) && shellStorage.getWorldObj().isRemote
                && this.isLocalPlayer(shellStorage.getPlayerName())) {
                double dist = this.getDistance(x, y, z);
                if (dist < (shellStorage.top ? 1.1 : 0.6)) {
                    this.setBlockBounds(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                }
            }
        } else if (tileEntity instanceof TileEntityTreadmill) {
            this.setBlockBounds(0.0F, 0.0F, 0.0F, 1.0F, 0.4F, 1.0F);
        }
    }

    @SideOnly(Side.CLIENT)
    public double getDistance(int x, int y, int z) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        double d3 = player.posX - (x + 0.5);
        double d4 = player.boundingBox.minY - y;
        double d5 = player.posZ - (z + 0.5);
        return MathHelper.sqrt_double(d3 * d3 + d4 * d4 + d5 * d5);
    }

    public void onEntityCollidedWithBlock(World world, int x, int y, int z, Entity entity) {
        if (entity instanceof EntityPlayer && !(entity instanceof FakePlayer)) {
            TileEntityDualVertical dualVertical = getShellAt(world, x, y, z);
            if (dualVertical != null) {
                if (dualVertical.top) {
                    if (resolveBottomShell(world, x, y, z, dualVertical) != null) {
                        this.onEntityCollidedWithBlock(world, x, y - 1, z, entity);
                    }
                } else if (dualVertical instanceof TileEntityShellStorage) {
                    TileEntityShellStorage shellStorage = (TileEntityShellStorage) dualVertical;
                    if (!shellStorage.occupied && !world.isRemote
                        && !shellStorage.syncing
                        && shellStorage.resyncPlayer <= -10) {
                        double d3 = entity.posX - (x + 0.5);
                        double d4 = entity.boundingBox.minY - y;
                        double d5 = entity.posZ - (z + 0.5);
                        double dist = MathHelper.sqrt_double(d3 * d3 + d4 * d4 + d5 * d5);
                        if (dist < 0.3 && shellStorage.isPowered()) {
                            EntityPlayer player = (EntityPlayer) entity;
                            if (Sync.hasMorphMod && MorphCompat.hasMorph(player.getCommandSenderName())) {
                                player.addChatMessage(new ChatComponentTranslation("sync.isMorphed", new Object[0]));
                            } else {
                                PacketHandler
                                    .sendToPlayer(Sync.channels, new PacketPlayerEnterStorage(x, y, z), player);
                                player.setLocationAndAngles(x + 0.5, y, z + 0.5, shellStorage.getFacingYaw(), 0.0F);
                            }

                            shellStorage.setPlayerName(player.getCommandSenderName());
                            shellStorage.occupied = true;
                            shellStorage.markPairForUpdate();
                        }
                    }
                }
            }
        }
    }

    public void addCollisionBoxesToList(World world, int x, int y, int z, AxisAlignedBB aabb, List list,
        Entity entity) {
        TileEntity tileEntity = world.getTileEntity(x, y, z);
        TileEntityDualVertical dualVertical = getShellAt(tileEntity);
        if (dualVertical != null) {
            boolean top = dualVertical.top;
            TileEntityDualVertical bottom = resolveBottomShell(world, x, y, z, dualVertical);
            if (bottom != null) {
                dualVertical = bottom;
            }

            if (dualVertical instanceof TileEntityShellConstructor) {
                TileEntityShellConstructor shellConstructor = (TileEntityShellConstructor) dualVertical;
                if (shellConstructor.doorOpen) {
                    this.setDualVerticalCollisionBoxes(dualVertical, 0.05F, top, world, x, y, z, aabb, list, entity);
                } else {
                    super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
                }
            } else if (dualVertical instanceof TileEntityShellStorage) {
                TileEntityShellStorage shellStorage = (TileEntityShellStorage) dualVertical;
                if ((!shellStorage.occupied || world.isRemote && this.isLocalPlayer(shellStorage.getPlayerName()))
                    && !shellStorage.syncing) {
                    this.setDualVerticalCollisionBoxes(dualVertical, 0.05F, top, world, x, y, z, aabb, list, entity);
                } else {
                    super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
                }
            }
        } else if (tileEntity instanceof TileEntityTreadmill) {
            this.setBlockBounds(0.0F, 0.0F, 0.0F, 1.0F, 0.175F, 1.0F);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }

        this.setBlockBounds(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
    }

    private void setDualVerticalCollisionBoxes(TileEntityDualVertical dualVertical, float thickness, boolean isTop,
        World world, int x, int y, int z, AxisAlignedBB aabb, List list, Entity entity) {
        if (dualVertical.face != 0) {
            this.setBlockBounds(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, thickness);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }

        if (dualVertical.face != 1) {
            this.setBlockBounds(1.0F - thickness, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }

        if (dualVertical.face != 2) {
            this.setBlockBounds(0.0F, 0.0F, 1.0F - thickness, 1.0F, 1.0F, 1.0F);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }

        if (dualVertical.face != 3) {
            this.setBlockBounds(0.0F, 0.0F, 0.0F, thickness, 1.0F, 1.0F);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }

        if (isTop) {
            this.setBlockBounds(0.0F, 1.0F - thickness / 2.0F, 0.0F, 1.0F, 1.0F, 1.0F);
            super.addCollisionBoxesToList(world, x, y, z, aabb, list, entity);
        }
    }

    @SideOnly(Side.CLIENT)
    public boolean isLocalPlayer(String playerName) {
        return playerName != null && Minecraft.getMinecraft().thePlayer != null
            && playerName.equalsIgnoreCase(Minecraft.getMinecraft().thePlayer.getCommandSenderName());
    }

    public void onNeighborBlockChange(World world, int x, int y, int z, Block block) {
        TileEntity tileEntity = world.getTileEntity(x, y, z);
        TileEntityDualVertical dualVertical = getShellAt(tileEntity);
        if (dualVertical != null) {
            if (!dualVertical.top && !world.getBlock(x, y - 1, z)
                .isOpaqueCube()) {
                if (!world.isRemote && Sync.itemBlockPlacer != null) {
                    float f = 0.5F;
                    double d = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    double d1 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    double d2 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    EntityItem entityitem = new EntityItem(
                        world,
                        x + d,
                        y + d1,
                        z + d2,
                        new ItemStack(
                            Sync.itemBlockPlacer,
                            1,
                            dualVertical instanceof TileEntityShellConstructor ? META_SHELL_CONSTRUCTOR
                                : META_SHELL_STORAGE));
                    entityitem.delayBeforeCanPickup = 10;
                    world.spawnEntityInWorld(entityitem);
                }

                TileEntity tileEntityAbove = world.getTileEntity(x, y + 1, z);
                if (tileEntityAbove instanceof TileEntityDualVertical
                    && tileEntityAbove.getClass() == dualVertical.getClass()) {
                    world.setBlockToAir(x, y + 1, z);
                }

                world.setBlockToAir(x, y, z);
            }
        }

        if (tileEntity instanceof TileEntityTreadmill
            && world.getTileEntity(x, y - 1, z) instanceof TileEntityTreadmill) {
            world.setBlockToAir(x, y, z);
        }
    }

    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z, boolean willHarvest) {
        if (!world.isRemote) {
            TileEntityDualVertical dualVertical = getShellAt(world, x, y, z);
            if (dualVertical != null) {
                TileEntityDualVertical dualVerticalPair = getPair(world, x, y, z, dualVertical);
                if (dualVerticalPair != null) {
                    if (dualVerticalPair.pair == dualVertical) {
                        world.playAuxSFX(
                            2001,
                            x,
                            y + (dualVertical.top ? -1 : 1),
                            z,
                            Block.getIdFromBlock(Sync.blockDualVertical));
                        world.setBlockToAir(x, y + (dualVertical.top ? -1 : 1), z);
                    } else if (dualVerticalPair.getClass() == dualVertical.getClass()) {
                        world.playAuxSFX(
                            2001,
                            x,
                            y + (dualVertical.top ? -1 : 1),
                            z,
                            Block.getIdFromBlock(Sync.blockDualVertical));
                        world.setBlockToAir(x, y + (dualVertical.top ? -1 : 1), z);
                    }

                    TileEntityDualVertical bottom = dualVerticalPair.top ? dualVertical : dualVerticalPair;
                    if (!bottom.getPlayerName()
                        .equalsIgnoreCase("")
                        && !bottom.getPlayerName()
                            .equalsIgnoreCase(player.getCommandSenderName())) {
                        FMLCommonHandler.instance()
                            .getMinecraftServerInstance()
                            .getConfigurationManager()
                            .sendChatMsg(
                                new ChatComponentTranslation(
                                    "sync.breakShellUnit",
                                    new Object[] { player.getCommandSenderName(), bottom.getPlayerName() }));
                    }

                    if (!player.capabilities.isCreativeMode) {
                        float f = 0.5F;
                        double d = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                        double d1 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                        double d2 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                        EntityItem entityitem = new EntityItem(
                            world,
                            dualVertical.xCoord + d,
                            dualVertical.yCoord + d1,
                            dualVertical.zCoord + d2,
                            new ItemStack(
                                Sync.itemBlockPlacer,
                                1,
                                dualVertical instanceof TileEntityShellConstructor ? META_SHELL_CONSTRUCTOR
                                    : META_SHELL_STORAGE));
                        entityitem.delayBeforeCanPickup = 10;
                        world.spawnEntityInWorld(entityitem);
                    }
                }
            }
        }

        return super.removedByPlayer(world, player, x, y, z, willHarvest);
    }

    public void breakBlock(World world, int x, int y, int z, Block block, int blockMeta) {
        TileEntity tileEntity = world.getTileEntity(x, y, z);
        TileEntityDualVertical dualVertical = getShellAt(tileEntity);
        if (dualVertical != null) {
            TileEntityDualVertical dualVerticalPair = getPair(world, x, y, z, dualVertical);
            if (dualVerticalPair != null) {
                if (dualVerticalPair.pair == dualVertical) {
                    world.playAuxSFX(
                        2001,
                        x,
                        y + (dualVertical.top ? -1 : 1),
                        z,
                        Block.getIdFromBlock(Sync.blockDualVertical));
                    world.setBlockToAir(x, y + (dualVertical.top ? -1 : 1), z);
                } else if (dualVerticalPair.getClass() == dualVertical.getClass()) {
                    world.playAuxSFX(
                        2001,
                        x,
                        y + (dualVertical.top ? -1 : 1),
                        z,
                        Block.getIdFromBlock(Sync.blockDualVertical));
                    world.setBlockToAir(x, y + (dualVertical.top ? -1 : 1), z);
                }

                TileEntityDualVertical dualVerticalBottom = dualVerticalPair.top ? dualVertical : dualVerticalPair;
                if (!world.isRemote) {
                    if (dualVerticalBottom instanceof TileEntityShellStorage && dualVerticalBottom.resyncPlayer == -10
                        && ((TileEntityShellStorage) dualVertical).syncing
                        && dualVertical.getPlayerNBT()
                            .hasKey("Inventory")) {
                        FakePlayer fake = new FakePlayer(
                            (WorldServer) world,
                            EntityHelperBase.getSimpleGameProfileFromName(dualVertical.getPlayerName()));
                        fake.readFromNBT(dualVertical.getPlayerNBT());
                        fake.setLocationAndAngles(x + 0.5, y, z + 0.5, dualVertical.getFacingYaw(), 0.0F);
                        fake.captureDrops = true;
                        fake.capturedDrops.clear();
                        fake.inventory.dropAllItems();
                        fake.captureDrops = false;
                        PlayerDropsEvent event = new PlayerDropsEvent(
                            fake,
                            DamageSource.outOfWorld,
                            fake.capturedDrops,
                            false);
                        if (!MinecraftForge.EVENT_BUS.post(event)) {
                            for (EntityItem item : fake.capturedDrops) {
                                fake.joinEntityItemWithWorld(item);
                            }
                        }

                        EnumMap channels = Sync.channels;
                        PacketShellDeath packet = new PacketShellDeath(
                            dualVerticalBottom.xCoord,
                            dualVerticalBottom.yCoord,
                            dualVerticalBottom.zCoord,
                            dualVerticalBottom.face);
                        PacketHandler.sendToAllAround(
                            channels,
                            packet,
                            new TargetPoint(
                                dualVertical.getWorldObj().provider.dimensionId,
                                dualVerticalBottom.xCoord,
                                dualVerticalBottom.yCoord,
                                dualVerticalBottom.zCoord,
                                64.0));
                    } else if (dualVerticalBottom instanceof TileEntityShellConstructor) {
                        TileEntityShellConstructor shellConstructor = (TileEntityShellConstructor) dualVerticalBottom;
                        if (!shellConstructor.getPlayerName()
                            .equalsIgnoreCase("")
                            && shellConstructor.constructionProgress
                                >= Sync.config.getSessionInt("shellConstructionPowerRequirement")) {
                            EnumMap channels = Sync.channels;
                            PacketShellDeath packet = new PacketShellDeath(
                                dualVerticalBottom.xCoord,
                                dualVerticalBottom.yCoord,
                                dualVerticalBottom.zCoord,
                                dualVerticalBottom.face);
                            PacketHandler.sendToAllAround(
                                channels,
                                packet,
                                new TargetPoint(
                                    dualVertical.getWorldObj().provider.dimensionId,
                                    dualVerticalBottom.xCoord,
                                    dualVerticalBottom.yCoord,
                                    dualVerticalBottom.zCoord,
                                    64.0));
                        }
                    }

                    ShellHandler.removeShell(dualVerticalBottom.getPlayerName(), dualVerticalBottom);
                    if (dualVerticalBottom.resyncPlayer > 25 && dualVerticalBottom.resyncPlayer < 120) {
                        ShellHandler.syncInProgress.remove(dualVerticalBottom.getPlayerName());
                        EntityPlayerMP syncingPlayer = FMLCommonHandler.instance()
                            .getMinecraftServerInstance()
                            .getConfigurationManager()
                            .func_152612_a(dualVertical.getPlayerName());
                        if (syncingPlayer != null) {
                            withDamageType(
                                "syncFail",
                                () -> syncingPlayer.attackEntityFrom(DamageSource.outOfWorld, Float.MAX_VALUE));
                        }
                    }
                }
            }
        } else if (tileEntity instanceof TileEntityTreadmill) {
            TileEntityTreadmill treadmill = (TileEntityTreadmill) tileEntity;
            TileEntity tileEntityPair = world.getTileEntity(
                treadmill.back ? (treadmill.face == 1 ? x + 1 : (treadmill.face == 3 ? x - 1 : x))
                    : (treadmill.face == 1 ? x - 1 : (treadmill.face == 3 ? x + 1 : x)),
                y,
                treadmill.back ? (treadmill.face == 0 ? z - 1 : (treadmill.face == 2 ? z + 1 : z))
                    : (treadmill.face == 0 ? z + 1 : (treadmill.face == 2 ? z - 1 : z)));
            if (tileEntityPair instanceof TileEntityTreadmill) {
                TileEntityTreadmill treadmillPair = (TileEntityTreadmill) tileEntityPair;
                if (treadmillPair.pair == treadmill) {
                    world.playAuxSFX(
                        2001,
                        treadmillPair.xCoord,
                        treadmillPair.yCoord,
                        treadmillPair.zCoord,
                        Block.getIdFromBlock(Sync.blockDualVertical));
                    world.setBlockToAir(treadmillPair.xCoord, treadmillPair.yCoord, treadmillPair.zCoord);
                }

                if (!treadmillPair.back && !world.isRemote) {
                    float f = 0.5F;
                    double d = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    double d1 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    double d2 = world.rand.nextFloat() * f + (1.0F - f) * 0.5;
                    EntityItem entityitem = new EntityItem(
                        world,
                        treadmill.xCoord + d,
                        treadmill.yCoord + d1,
                        treadmill.zCoord + d2,
                        new ItemStack(Sync.itemBlockPlacer, 1, META_TREADMILL));
                    entityitem.delayBeforeCanPickup = 10;
                    world.spawnEntityInWorld(entityitem);
                }
            }
        }

        super.breakBlock(world, x, y, z, block, blockMeta);
    }

    public ItemStack getPickBlock(MovingObjectPosition target, World world, int x, int y, int z) {
        return new ItemStack(Sync.itemBlockPlacer, 1, world.getBlockMetadata(x, y, z));
    }

    public boolean hasComparatorInputOverride() {
        return true;
    }

    public int getComparatorInputOverride(World par1World, int par2, int par3, int par4, int par5) {
        TileEntityDualVertical tileEntityDualVertical = getShellAt(par1World, par2, par3, par4);
        if (tileEntityDualVertical != null) {
            float progress = tileEntityDualVertical.getBuildProgress();
            int requirement = Sync.config.getSessionInt("shellConstructionPowerRequirement");
            int steps = Math.max(1, requirement / 15);
            int signal = (int) Math.floor(progress / steps);
            return Math.max(0, Math.min(15, signal));
        } else {
            return 0;
        }
    }

    public boolean isSideSolid(IBlockAccess world, int x, int y, int z, ForgeDirection side) {
        TileEntityDualVertical dualVertical = getShellAt(world, x, y, z);
        if (dualVertical != null) {
            if (side == ForgeDirection.DOWN || side == ForgeDirection.UP) {
                return true;
            }

            if (!(dualVertical instanceof TileEntityShellConstructor)) {
                switch (dualVertical.face) {
                    case 0:
                        return side == ForgeDirection.SOUTH;
                    case 1:
                        return side == ForgeDirection.WEST;
                    case 2:
                        return side == ForgeDirection.NORTH;
                    case 3:
                        return side == ForgeDirection.EAST;
                    default:
                        return false;
                }
            }
        }

        return false;
    }
}
