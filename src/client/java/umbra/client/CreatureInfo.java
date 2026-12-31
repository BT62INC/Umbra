package umbra.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** What the panel says about the horse or the player being looked at. All of it is sent to the client, on servers too. */
final class CreatureInfo {
	record Line(ItemStack icon, String text, int color) {
	}

	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
	/** Blocks per second for a movement speed of 1. */
	private static final double SPEED_TO_BLOCKS = 42.16;

	private CreatureInfo() {
	}

	static List<Line> read(LivingEntity entity) {
		return entity instanceof AbstractHorse horse ? horse(horse) : equipment(entity);
	}

	/** Coloured from red to green between the worst and the best horse that can be found. */
	private static List<Line> horse(AbstractHorse horse) {
		double speed = horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
		double jump = horse.getAttributeValue(Attributes.JUMP_STRENGTH);
		double health = horse.getMaxHealth();
		return List.of(
				new Line(new ItemStack(Items.SUGAR), Component.translatable("info.umbra.speed", format(speed * SPEED_TO_BLOCKS)).getString(), quality(speed, 0.1125, 0.3375)),
				new Line(new ItemStack(Items.RABBIT_FOOT), Component.translatable("info.umbra.jump", format(jumpHeight(jump, horse.getAttributeValue(Attributes.GRAVITY)))).getString(),
						quality(jump, 0.4, 1.0)),
				new Line(new ItemStack(Items.GOLDEN_APPLE), Component.translatable("info.umbra.hearts", format(health / 2)).getString(), quality(health, 15, 30)));
	}

	private static String format(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	private static int quality(double value, double worst, double best) {
		return 0xFF000000 | Mth.hsvToRgb((float) Mth.clamp((value - worst) / (best - worst), 0, 1) / 3, 0.7F, 1);
	}

	/** Same movement as the game: each tick, gravity then air drag. */
	private static double jumpHeight(double strength, double gravity) {
		double height = 0;

		for (double velocity = strength; velocity > 0 && gravity > 0; velocity = (velocity - gravity) * 0.98) {
			height += velocity;
		}

		return height;
	}

	private static List<Line> equipment(LivingEntity entity) {
		List<Line> lines = new ArrayList<>();

		for (EquipmentSlot slot : SLOTS) {
			ItemStack stack = entity.getItemBySlot(slot);

			if (!stack.isEmpty()) {
				lines.add(new Line(stack.copy(), describe(stack), stack.isEnchanted() ? 0xFFC8A8FF : 0xFFFFFFFF));
			}
		}

		return lines;
	}

	private static String describe(ItemStack stack) {
		StringJoiner enchantments = new StringJoiner(", ");

		for (var enchantment : stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet()) {
			enchantments.add(Enchantment.getFullname(enchantment.getKey(), enchantment.getIntValue()).getString());
		}

		return enchantments.length() == 0 ? stack.getHoverName().getString() : enchantments.toString();
	}
}
