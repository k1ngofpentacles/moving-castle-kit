package com.example.referenceharness;

import java.util.ArrayList;
import net.minecraft.block.Block;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/**
 * Scene helpers 1.7.10 lacks (it has no /fill and no entity selectors for /kill):
 * <ul>
 *   <li>{@code /harness fill x1 y1 z1 x2 y2 z2 <block> [meta]}: absolute coordinates, at most 4096 blocks;</li>
 *   <li>{@code /harness clear}: removes every entity except players;</li>
 *   <li>{@code /harness drop}, {@code update}, {@code tile}: see the usage string.</li>
 * </ul>
 */
final class HarnessCommand extends CommandBase {
    @Override
    public String getCommandName() {
        return "harness";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/harness fill x1 y1 z1 x2 y2 z2 <block> [meta] | clear | drop x y z <item[@meta]> [nbt] | update x1 y1 z1 x2 y2 z2 | tile x y z";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        World world = sender.getEntityWorld();
        if ("fill".equals(args[0]) && args.length >= 8) {
            int x1 = parseInt(sender, args[1]), y1 = parseInt(sender, args[2]), z1 = parseInt(sender, args[3]);
            int x2 = parseInt(sender, args[4]), y2 = parseInt(sender, args[5]), z2 = parseInt(sender, args[6]);
            Block block = "air".equals(args[7]) || "minecraft:air".equals(args[7])
                    ? net.minecraft.init.Blocks.air : (Block) Block.blockRegistry.getObject(args[7]);
            if (block == null || (block == net.minecraft.init.Blocks.air && !args[7].endsWith("air"))) {
                throw new WrongUsageException("unknown block " + args[7]);
            }
            int meta = args.length > 8 ? parseInt(sender, args[8]) : 0;
            int n = 0;
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                        if (++n > 4096) {
                            return;
                        }
                        world.setBlock(x, y, z, block, meta, 3);
                    }
                }
            }
        } else if ("clear".equals(args[0])) {
            for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
                if (!(o instanceof EntityPlayer)) {
                    ((Entity) o).setDead();
                }
            }
        } else if ("tile".equals(args[0]) && args.length >= 4) {
            int x = parseInt(sender, args[1]), y = parseInt(sender, args[2]), z = parseInt(sender, args[3]);
            net.minecraft.tileentity.TileEntity te = world.getTileEntity(x, y, z);
            String out = "TILE " + x + " " + y + " " + z + " block=" + Block.blockRegistry.getNameForObject(world.getBlock(x, y, z))
                    + " meta=" + world.getBlockMetadata(x, y, z) + " te=" + (te == null ? "none" : te.getClass().getName());
            if (te != null) {
                net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                te.writeToNBT(tag);
                out += " nbt=" + tag;
            }
            System.out.println("[harness] " + out);
            try {
                java.io.FileWriter fw = new java.io.FileWriter("harness_tile.txt", true);
                fw.write(out + "\n");
                fw.close();
            } catch (java.io.IOException e) {
                throw new WrongUsageException("write failed");
            }
            sender.addChatMessage(new net.minecraft.util.ChatComponentText(out));
        } else if ("drop".equals(args[0]) && args.length >= 5) {
            // /harness drop x y z <item[@meta]> [nbt...]: a still item entity (no random toss), for blocks that react to thrown items.
            double x = Double.parseDouble(args[1]), y = Double.parseDouble(args[2]), z = Double.parseDouble(args[3]);
            com.google.gson.JsonObject spec = new com.google.gson.JsonObject();
            spec.addProperty("item", args[4]);
            if (args.length > 5) {
                StringBuilder nbt = new StringBuilder();
                for (int i = 5; i < args.length; i++) {
                    nbt.append(i > 5 ? " " : "").append(args[i]);
                }
                spec.addProperty("nbt", nbt.toString());
            }
            net.minecraft.item.ItemStack stack = ReferenceHarness.stack(spec);
            if (stack == null) {
                throw new WrongUsageException("unknown item " + args[4]);
            }
            net.minecraft.entity.item.EntityItem item = new net.minecraft.entity.item.EntityItem(world, x, y, z, stack);
            item.motionX = item.motionY = item.motionZ = 0;
            item.delayBeforeCanPickup = 6000;
            world.spawnEntityInWorld(item);
        } else if ("update".equals(args[0]) && args.length >= 7) {
            // /harness update x1 y1 z1 x2 y2 z2: resend block and tile data to the client (after /setblock with NBT).
            int x1 = parseInt(sender, args[1]), y1 = parseInt(sender, args[2]), z1 = parseInt(sender, args[3]);
            int x2 = parseInt(sender, args[4]), y2 = parseInt(sender, args[5]), z2 = parseInt(sender, args[6]);
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                        world.markBlockForUpdate(x, y, z);
                    }
                }
            }
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }
}
