package io.github.stannummc.stannum.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Implemented exclusively by the verified Artifacts Forge helper. */
public interface ArtifactEquipment {
    List<SlotResult> stannum$equipped(LivingEntity entity, Item item);

    final class Types {
        private Types() {}
        private static final ClassValue<Boolean> STANDARD = new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                try {
                    var owner = type.getMethod("findAllEquippedBy", LivingEntity.class).getDeclaringClass();
                    return owner.getName().equals("artifacts.item.wearable.WearableArtifactItem");
                } catch (NoSuchMethodException | SecurityException | LinkageError unavailable) {
                    return false;
                }
            }
        };
    }

    static boolean inherited(Object wearable) {
        return Types.STANDARD.get(wearable.getClass());
    }

    static boolean any(List<SlotResult> slots, Predicate<ItemStack> activated) {
        if (slots == (Object) List.of()) return false;
        if (slots.getClass() != ArrayList.class) return slots.stream().map(SlotResult::stack).anyMatch(activated);
        for (int i = 0, n = slots.size(); i < n; i++) {
            if (activated.test(slots.get(i).stack())) return true;
        }
        return false;
    }
}
