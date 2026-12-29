package io.github.stannummc.stannum.compat;

import net.minecraft.nbt.*;
import net.minecraft.world.entity.player.Player;

/** The model-only access path returns an independent copy; it must never be used for placement or synchronization. */
public final class CarryPreview {
    public interface Manager {}
    public interface Provider {
        Object stannum$preview(Player player);
    }
    public interface Data {
        Object stannum$preview();
    }

    private CarryPreview() {}

    public static CompoundTag copy(CompoundTag root) {
        if (root.getClass() != CompoundTag.class || root.m_128441_("activeScript")
                || !"BLOCK".equals(root.m_128461_("type")) || !compound(root.m_128423_("block"))
                || !compound(root.m_128423_("tile")) || !standard(root, 0)) return root.m_6426_();
        var preview = new CompoundTag();
        for (var key : root.m_128431_()) {
            if (!key.equals("tile")) preview.m_128365_(key, root.m_128423_(key).m_6426_());
        }
        return preview;
    }

    private static boolean compound(Tag tag) {
        return tag != null && tag.getClass() == CompoundTag.class;
    }

    // Unknown tag subclasses, cycles and unusually deep inventories retain every original copy operation.
    private static boolean standard(Tag tag, int depth) {
        if (depth > 12 || tag == null) return false;
        Class<?> type = tag.getClass();
        if (type == CompoundTag.class) {
            var object = (CompoundTag) tag;
            for (String key : object.m_128431_()) {
                if (key == null || !standard(object.m_128423_(key), depth + 1)) return false;
            }
            return true;
        }
        if (type == ListTag.class) {
            var list = (ListTag) tag;
            for (int i = 0; i < list.size(); i++) if (!standard(list.get(i), depth + 1)) return false;
            return true;
        }
        return type == StringTag.class || type == ByteTag.class || type == IntTag.class || type == LongTag.class
                || type == FloatTag.class || type == ShortTag.class || type == DoubleTag.class
                || type == ByteArrayTag.class || type == IntArrayTag.class || type == LongArrayTag.class;
    }
}
