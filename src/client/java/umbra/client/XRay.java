package umbra.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** While active, chunks are rebuilt as if every block but the chosen valuable ones were air. */
public final class XRay {
	/** Blocks chosen together: an ore and its deepslate version, every kind of chest... The first one gives the name and the icon. */
	record Group(String id, List<Block> blocks) {
		boolean shown() {
			return !HIDDEN_GROUPS.contains(id);
		}
	}

	/** Groups the player has switched off. */
	static final Set<String> HIDDEN_GROUPS = new TreeSet<>();

	private static volatile boolean active;
	private static volatile Set<Block> visible = Set.of();
	private static List<Group> groups = List.of();

	private XRay() {
	}

	static void setActive(boolean on) {
		active = on;
		refresh();
	}

	/** Takes the choice of blocks into account. */
	static void refresh() {
		Set<Block> blocks = Collections.newSetFromMap(new IdentityHashMap<>());
		groups().stream().filter(Group::shown).forEach(group -> blocks.addAll(group.blocks()));
		visible = blocks;
		Minecraft client = Minecraft.getInstance();

		if (client.level != null) {
			client.levelRenderer.allChanged();
		}
	}

	/** Called from chunk building threads. */
	public static boolean active() {
		return active;
	}

	public static boolean hides(BlockState state) {
		return active && !visible.contains(state.getBlock());
	}

	static List<Group> groups() {
		if (groups.isEmpty()) {
			Map<String, List<Block>> found = new LinkedHashMap<>();

			for (Block block : BuiltInRegistries.BLOCK) {
				Identifier key = BuiltInRegistries.BLOCK.getKey(block);

				// By name, so that ores added by other mods are included.
				if (key.getPath().endsWith("_ore")) {
					add(found, key.getNamespace() + ":" + key.getPath().replaceFirst("^deepslate_", ""), block);
				}
			}

			for (Block block : new Block[] {Blocks.ANCIENT_DEBRIS, Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.RAW_GOLD_BLOCK,
					Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.BARREL, Blocks.CHEST}) {
				add(found, BuiltInRegistries.BLOCK.getKey(block).toString(), block);
			}

			for (Block block : BuiltInRegistries.BLOCK) {
				if (block instanceof AbstractChestBlock && block != Blocks.CHEST) {
					add(found, BuiltInRegistries.BLOCK.getKey(Blocks.CHEST).toString(), block);
				}
			}

			groups = found.entrySet().stream().map(entry -> new Group(entry.getKey(), List.copyOf(entry.getValue()))).toList();
		}

		return groups;
	}

	private static void add(Map<String, List<Block>> found, String group, Block block) {
		found.computeIfAbsent(group, id -> new ArrayList<>()).add(block);
	}
}
