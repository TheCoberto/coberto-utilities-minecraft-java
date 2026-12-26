package com.thecoberto.utilities;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Gives a placed block its resource pack look, the same way Beverages and
 * Mystical Slots do for their machines: an item display showing an item model,
 * 3% bigger than the block so it covers it without flickering. Without the
 * pack the item model is the plain block, so nothing changes. On Bedrock the
 * GeyserDisplayEntity extension shows it.
 *
 * The display sits just above the block and is shifted down into it, so it
 * takes its light from the air above instead of rendering dark inside the block.
 */
final class BlockSkin {
	private final NamespacedKey key;

	BlockSkin(JavaPlugin plugin) {
		this.key = new NamespacedKey(plugin, "block_skin");
	}

	private static Location above(Block block) {
		return block.getLocation().add(0.5, 1.2, 0.5);
	}

	private boolean isSkinOf(Entity e, Block block) {
		return e instanceof ItemDisplay
				&& SpecialBlocks.key(block).equals(e.getPersistentDataContainer().get(key, PersistentDataType.STRING));
	}

	/** The block this entity is the skin of, or null if it isn't a skin (or its world isn't loaded). */
	Block blockOf(Entity e) {
		if (!(e instanceof ItemDisplay)) return null;
		String tag = e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
		return tag == null ? null : SpecialBlocks.block(tag);
	}

	boolean has(Block block) {
		for (Entity e : block.getWorld().getNearbyEntities(above(block), 0.6, 0.6, 0.6)) {
			if (isSkinOf(e, block)) return true;
		}
		return false;
	}

	/** Replaces any skin the block had. */
	void add(Block block, ItemStack model) {
		remove(block);
		block.getWorld().spawn(block.getLocation().add(0.5, 1.01, 0.5), ItemDisplay.class, display -> {
			display.setItemStack(model);
			display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
			display.setTransformation(new Transformation(new Vector3f(0f, -0.515f, 0f), new AxisAngle4f(),
					new Vector3f(1.03f, 1.03f, 1.03f), new AxisAngle4f()));
			display.setPersistent(true);
			display.getPersistentDataContainer().set(key, PersistentDataType.STRING, SpecialBlocks.key(block));
		});
	}

	void remove(Block block) {
		for (Entity e : block.getWorld().getNearbyEntities(above(block), 0.6, 0.6, 0.6)) {
			if (isSkinOf(e, block)) e.remove();
		}
	}
}
