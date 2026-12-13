package sync.common.creativetab;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import sync.common.Sync;

public class CreativeTabSync extends CreativeTabs {
   public CreativeTabSync() {
      super("sync");
   }

   @SideOnly(Side.CLIENT)
   public Item getTabIconItem() {
      return Sync.itemPlaceholder;
   }
}
