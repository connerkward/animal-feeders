package io.github.connerkward.animalfeeders.feeding;

import io.github.connerkward.animalfeeders.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What a feeder accepts, and how much a baby grows from one item (vanilla hand-feeding amounts). */
public final class Foods {
    private Foods() {}

    /** Edible items plus the {@code tradewind_animal_feeders:animal_feed} tag (seeds, crops, hay, flowers, ...). */
    public static boolean storable(ItemStack stack) {
        return !stack.isEmpty() && (stack.has(DataComponents.FOOD) || stack.is(Registry.ANIMAL_FEED));
    }

    public static boolean feeds(Animal animal, ItemStack stack) {
        return storable(stack) && animal.isFood(stack);
    }

    /** Seconds of growth vanilla gives a baby for this item; 0 = the item doesn't grow it. */
    public static int babyGrowthSeconds(Animal baby, ItemStack food) {
        if (!baby.isBaby() || !feeds(baby, food)) return 0;
        if (baby instanceof Llama) {
            if (food.is(Items.WHEAT)) return 10;
            return food.is(Items.HAY_BLOCK) ? 90 : 0;
        }
        if (baby instanceof Camel) return 10;
        if (baby instanceof AbstractHorse) {
            if (food.is(Items.WHEAT)) return 20;
            if (food.is(Items.SUGAR)) return 30;
            if (food.is(Items.HAY_BLOCK)) return 180;
            if (food.is(Items.APPLE) || food.is(Items.CARROT) || food.is(Items.GOLDEN_CARROT)) return 60;
            if (food.is(Items.GOLDEN_APPLE) || food.is(Items.ENCHANTED_GOLDEN_APPLE)) return 240;
            return 0;
        }
        // Generic animals: hand-feeding takes 10% off the remaining time (age is negative for babies).
        return (int) (-baby.getAge() * 0.1F / 20.0F);
    }
}
