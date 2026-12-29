package io.github.stannummc.stannum.compat;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import java.util.function.Supplier;

/** A new consumer per invocation keeps nested equipment lookups independent. */
public final class NecklaceResult implements NonNullConsumer<ICuriosItemHandler> {
    public interface Synchronous {}

    public static final boolean VERIFIED = Synchronous.class.isAssignableFrom(LazyOptional.class);
    private final Supplier<Item> necklace;
    public ItemStack stack;

    public NecklaceResult(ItemStack empty, Supplier<Item> necklace) {
        this.stack = empty;
        this.necklace = necklace;
    }

    @Override
    public void accept(ICuriosItemHandler handler) {
        // Registration lookup must occur after LazyOptional's post-resolution validity test.
        var found = handler.findFirstCurio(necklace.get());
        if (found.isPresent()) stack = found.get().stack();
    }
}
