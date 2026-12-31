package umbra.client;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** While active, chunks are rebuilt as if every block but the valuable ones were air. */
public final class XRay {
	private static volatile boolean active;
	private static volatile Set<Block> visible = Set.of();

	private XRay() {
	}

	static void setActive(boolean on) {
		if (visible.isEmpty()) {
			visible = findVisibleBlocks();
		}

		active = on;
		Minecraft.getInstance().levelRenderer.allChanged();
	}

	/** Called from chunk building threads. */
	public static boolean active() {
		return active;
	}

	public static boolean hides(BlockState state) {
		return active && !visible.contains(state.getBlock());
	}

	private static Set<Block> findVisibleBlocks() {
		Set<Block> blocks = Collections.newSetFromMap(new IdentityHashMap<>());
		Collections.addAll(blocks, Blocks.ANCIENT_DEBRIS, Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.RAW_GOLD_BLOCK,
				Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT);

		for (Block block : BuiltInRegistries.BLOCK) {
			// By name, so that ores added by other mods are included.
			if (BuiltInRegistries.BLOCK.getKey(block).getPath().endsWith("_ore") || HighlightTracker.isContainer(block)) {
				blocks.add(block);
			}
		}

		return blocks;
	}
}
