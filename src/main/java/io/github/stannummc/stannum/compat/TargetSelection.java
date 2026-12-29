package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class TargetSelection {
    public interface DropSorter {
        Entity theEntity();
    }

    public interface LocalQuery {}
    public interface Distance {}
    public interface PointDistance {}

    private TargetSelection() {}

    private static final ClassValue<Boolean> STANDARD_POINT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("m_20275_", double.class, double.class, double.class)
                        .getDeclaringClass() == Entity.class
                        && type.getMethod("m_20185_").getDeclaringClass() == Entity.class
                        && type.getMethod("m_20186_").getDeclaringClass() == Entity.class
                        && type.getMethod("m_20189_").getDeclaringClass() == Entity.class;
            } catch (NoSuchMethodException | SecurityException ignored) {
                return false;
            }
        }
    };

    public static <T> Optional<T> nearest(Stream<T> stream, Comparator<? super T> order, List<?> source) {
        if (source.getClass() == ArrayList.class && source.size() >= 8) {
            for (int i = 0; i < source.size(); i++) {
                Object candidate = source.get(i);
                if (!(candidate instanceof PointDistance) || !STANDARD_POINT.get(candidate.getClass())) {
                    return stream.sorted(order).findFirst();
                }
            }
            return stream.min(order);
        }
        return stream.sorted(order).findFirst();
    }

    private static final class ServerQuery {
        static final boolean FRESH = fresh();

        private static boolean fresh() {
            try {
                return ServerLevel.class.getMethod("m_6443_", Class.class, AABB.class, Predicate.class)
                        .getDeclaringClass() == EntityGetter.class
                        && ServerLevel.class.getMethod("m_142425_", EntityTypeTest.class, AABB.class, Predicate.class)
                        .getDeclaringClass() == Level.class
                        && ItemEntity.class.getMethod("m_20182_").getDeclaringClass() == Entity.class;
            } catch (NoSuchMethodException | SecurityException ignored) {
                return false;
            }
        }
    }

    private static final ClassValue<Boolean> VANILLA_DISTANCE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("m_20280_", Entity.class).getDeclaringClass() == Entity.class
                        && type.getMethod("m_20238_", Vec3.class).getDeclaringClass() == Entity.class;
            } catch (NoSuchMethodException | SecurityException ignored) {
                return false;
            }
        }
    };

    public static void firstDrop(List<ItemEntity> items, Comparator<? super ItemEntity> order, Level level) {
        if (items.getClass() == ArrayList.class && items.size() >= 8 && order instanceof DropSorter sorter
                && level instanceof LocalQuery && level.getClass() == ServerLevel.class && ServerQuery.FRESH
                && sorter.theEntity() instanceof Distance mob && VANILLA_DISTANCE.get(mob.getClass())) {
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (item == null || item.getClass() != ItemEntity.class) {
                    Collections.sort(items, order);
                    return;
                }
            }
            // The exact query produced this private, nonempty list. Its only use is get(0).
            Collections.swap(items, 0, minimum(items, order));
        } else {
            Collections.sort(items, order);
        }
    }

    static <T> int minimum(List<T> values, Comparator<? super T> order) {
        int best = 0;
        for (int i = 1; i < values.size(); i++) {
            if (order.compare(values.get(i), values.get(best)) < 0) best = i;
        }
        return best;
    }

    public static <K> Object2DoubleMap.Entry<K> strongest(Object2DoubleOpenHashMap<K> attackers,
                                                         Predicate<Object2DoubleMap.Entry<K>> filter) {
        var pick = new Strongest<>(filter);
        attackers.object2DoubleEntrySet().spliterator().forEachRemaining(pick);
        return pick.best;
    }

    // This fastutil spliterator creates stable entries. Its encounter order differs from iterator().
    private static final class Strongest<K> implements Consumer<Object2DoubleMap.Entry<K>> {
        private final Predicate<Object2DoubleMap.Entry<K>> filter;
        private Object2DoubleMap.Entry<K> best;

        Strongest(Predicate<Object2DoubleMap.Entry<K>> filter) {
            this.filter = filter;
        }

        @Override
        public void accept(Object2DoubleMap.Entry<K> entry) {
            if (filter.test(entry) && (best == null || Double.compare(best.getDoubleValue(), entry.getDoubleValue()) < 0)) {
                best = entry;
            }
        }
    }
}
